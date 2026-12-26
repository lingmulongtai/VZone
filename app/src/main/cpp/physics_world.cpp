#include "physics_world.hpp"

#include <algorithm>
#include <cmath>

namespace vzone {

namespace {

float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

// Closest point on 2D segment AB to point P
Vec2 closestPointOnSegment2D(float px, float py, float ax, float ay, float bx, float by, float* outT = nullptr) {
    float abx = bx - ax;
    float aby = by - ay;
    float abLenSq = abx * abx + aby * aby;
    float t = 0.0f;
    if (abLenSq > 1e-12f) {
        t = clampf(((px - ax) * abx + (py - ay) * aby) / abLenSq, 0.0f, 1.0f);
    }
    if (outT) *outT = t;
    return {ax + abx * t, ay + aby * t};
}

}  // namespace

PhysicsWorld::PhysicsWorld(uint64_t seed)
    : board_(createStandardVZoneBoard()),
      balls_(constants::kMaxActiveBalls),
      rng_(seed) {
    pendingEvents_.reserve(constants::kMaxCollisionEvents);
}

void PhysicsWorld::reset(uint64_t seed) {
    board_ = createStandardVZoneBoard();
    for (auto& b : balls_) {
        b = Ball{};
    }
    pendingEvents_.clear();
    rng_.seed(seed);
    accumulator_ = 0.0f;
    launchCooldown_ = 0.0f;
    nextBallId_ = 1;
    credits_ = 250;
    ballsFired_ = 0;
    hesoHits_ = 0;
    vZoneHits_ = 0;
    sideHits_ = 0;
    outCount_ = 0;
    lastLaunchSpeed_ = 0.0f;
    vZoneGlow_ = 0.0f;
    hesoGlow_ = 0.0f;
}

void PhysicsWorld::setHandleState(float power, bool shooting) {
    handlePower_ = clampf(power, 0.0f, 1.0f);
    bool wasShooting = shooting_;
    shooting_ = shooting;
    // Allow immediate first shot when pulling the handle
    if (shooting_ && !wasShooting && launchCooldown_ > 0.05f) {
        launchCooldown_ = 0.02f;
    }
}

void PhysicsWorld::addCredits(int32_t delta) {
    credits_ = std::max(0, credits_ + delta);
}

bool PhysicsWorld::adjustPinOffsetMm(size_t pinIndex, float dxMm, float dyMm) {
    if (pinIndex >= board_.pins.size()) return false;
    auto& pin = board_.pins[pinIndex];
    // Clamp adjustment to realistic +/- 2.0 mm range
    float dx = clampf(dxMm * 0.001f, -0.0020f, 0.0020f);
    float dy = clampf(dyMm * 0.001f, -0.0020f, 0.0020f);
    pin.x = pin.baseX + dx;
    pin.y = pin.baseY + dy;
    return true;
}

int PhysicsWorld::spawnBallAt(Vec3 pos, Vec3 vel, bool exitedLauncher) {
    for (int i = 0; i < static_cast<int>(balls_.size()); ++i) {
        if (!balls_[i].active) {
            Ball& b = balls_[i];
            b = Ball{};
            b.active = true;
            b.id = nextBallId_++;
            b.pos = pos;
            b.vel = vel;
            b.orient = {0.0f, 0.0f, 0.0f, 1.0f};
            b.exitedLauncher = exitedLauncher;
            return i;
        }
    }
    return -1;
}

bool PhysicsWorld::fireBall(float powerOverride) {
    float p = (powerOverride >= 0.0f) ? clampf(powerOverride, 0.0f, 1.0f) : handlePower_;
    if (p < 0.06f) return false;
    if (credits_ <= 0) {
        // Prototype convenience: auto-refill tray when empty so user isn't stuck
        credits_ = 250;
    }

    // Ensure launcher lane is clear right around the origin
    for (const auto& b : balls_) {
        if (!b.active) continue;
        float dx = b.pos.x - board_.launchOrigin.x;
        float dy = b.pos.y - board_.launchOrigin.y;
        if (dx * dx + dy * dy < (constants::kBallDiameter * 1.6f) * (constants::kBallDiameter * 1.6f)) {
            return false;
        }
    }

    // Real pachinko launch velocity range:
    // p=0.10 -> ~2.45 m/s (weak choro), p=0.50 -> ~3.48 m/s (bukkomi),
    // p=0.72 -> ~4.05 m/s (ten-uchi),   p=0.95 -> ~4.65 m/s (right-uchi)
    float nominalSpeed = 2.20f + p * 2.55f;
    float jitter = clampf(speedJitterDist_(rng_), -0.045f, 0.045f);
    float launchSpeed = nominalSpeed * (1.0f + jitter);

    // Slight initial lateral/Z imperfection from real spring hammer strike
    float vxJitter = (jitter * 0.25f) * 0.35f;
    float vzJitter = std::abs(jitter) * 0.18f;

    Vec3 startPos{
        board_.launchOrigin.x,
        board_.launchOrigin.y,
        constants::kBallRadius + 0.0002f
    };
    Vec3 startVel{vxJitter, launchSpeed, vzJitter};

    int idx = spawnBallAt(startPos, startVel, false);
    if (idx < 0) return false;

    credits_ -= 1;
    ballsFired_ += 1;
    lastLaunchSpeed_ = launchSpeed;

    CollisionEvent ev;
    ev.pair = MaterialPair::SolenoidLaunch;
    ev.impactSpeed = launchSpeed;
    ev.x = startPos.x;
    ev.y = startPos.y;
    ev.z = startPos.z;
    ev.pitchSeed = p;
    emitEvent(ev);
    return true;
}

void PhysicsWorld::step(float frameDeltaSeconds) {
    // Clamp frame delta to prevent spiral of death on pause/resume
    float clamped = clampf(frameDeltaSeconds, 0.0f, 0.05f);
    accumulator_ += clamped;

    int maxSubsteps = 32;
    while (accumulator_ >= constants::kSubstepDt && maxSubsteps-- > 0) {
        stepFixed(constants::kSubstepDt);
        accumulator_ -= constants::kSubstepDt;
    }
}

void PhysicsWorld::stepFixed(float dt) {
    // 1. Decay LED glow feedback
    vZoneGlow_ = std::max(0.0f, vZoneGlow_ - dt * 0.85f);
    hesoGlow_ = std::max(0.0f, hesoGlow_ - dt * 1.45f);

    // 2. Solenoid launcher cadence (~100 balls/min = 0.60s interval + slight mechanical jitter)
    if (launchCooldown_ > 0.0f) {
        launchCooldown_ -= dt;
    }
    if (shooting_ && handlePower_ >= 0.08f && launchCooldown_ <= 0.0f) {
        if (fireBall()) {
            float jitter = clampf(cadenceJitterDist_(rng_), -0.03f, 0.03f);
            launchCooldown_ = constants::kNominalLaunchInterval + jitter;
        } else {
            launchCooldown_ = 0.08f;
        }
    }

    // 3. Advance oscillating V-Gate
    board_.vGate.phase += board_.vGate.angularFreq * dt;
    if (board_.vGate.phase > 2.0f * constants::kPi) {
        board_.vGate.phase -= 2.0f * constants::kPi;
    }
    board_.vGate.currentAngle = std::sin(board_.vGate.phase) * board_.vGate.maxAngle;

    // 4. Advance windmills (rotational inertia + viscous friction)
    for (auto& wm : board_.windmills) {
        wm.angle += wm.angularVel * dt;
        wm.angularVel *= std::exp(-wm.damping * dt);
    }

    // 5. Advance each active ball with CCD micro-substepping
    for (auto& ball : balls_) {
        if (!ball.active) continue;
        advanceBallWithCcd(ball, dt);
    }

    // 6. Ball-to-ball 3D elastic steel collisions
    resolveBallToBall();

    // 7. Pocket detection & cleanup
    checkPockets();
}

void PhysicsWorld::advanceBallWithCcd(Ball& ball, float dt) {
    float speed = length(ball.vel);
    float dist = speed * dt;
    int microSteps = 1;
    if (dist > constants::kMaxCcdStepDist) {
        microSteps = std::min(12, static_cast<int>(std::ceil(dist / constants::kMaxCcdStepDist)));
    }
    float subDt = dt / static_cast<float>(microSteps);
    for (int i = 0; i < microSteps; ++i) {
        integrateBallSubstep(ball, subDt);
    }
}

void PhysicsWorld::integrateBallSubstep(Ball& ball, float dt) {
    ball.age += dt;

    // Gravity projected onto 4.5-degree backward tilted board frame
    ball.vel.y += constants::kGravityY * dt;
    ball.vel.z += constants::kGravityZ * dt;

    // Subtle aerodynamic drag (negligible at low speeds, realistic at 4-5 m/s)
    float drag = 1.0f - 0.035f * dt;
    ball.vel = ball.vel * drag;
    ball.angVel = ball.angVel * (1.0f - 0.12f * dt);

    // Semi-implicit Euler position update
    ball.pos = ball.pos + ball.vel * dt;

    // Track when ball exits the left launch lane into the playfield
    if (!ball.exitedLauncher && (ball.pos.x > -0.170f || ball.pos.y > 0.455f)) {
        ball.exitedLauncher = true;
    }

    // Resolve static and kinematic collisions
    resolveBoardAndGlass(ball);
    resolveRails(ball);
    resolvePins(ball);
    resolveWindmills(ball, dt);
    resolveOscillatingGate(ball);

    // Integrate 3D orientation quaternion from angular velocity: dq/dt = 0.5 * w * q
    Quat q = ball.orient;
    float wx = ball.angVel.x;
    float wy = ball.angVel.y;
    float wz = ball.angVel.z;
    Quat dq{
        0.5f * (wx * q.w + wy * q.z - wz * q.y),
        0.5f * (wy * q.w + wz * q.x - wx * q.z),
        0.5f * (wz * q.w + wx * q.y - wy * q.x),
        0.5f * (-wx * q.x - wy * q.y - wz * q.z)
    };
    ball.orient = normalize({
        q.x + dq.x * dt,
        q.y + dq.y * dt,
        q.z + dq.z * dt,
        q.w + dq.w * dt
    });
}

void PhysicsWorld::resolveBoardAndGlass(Ball& ball) {
    constexpr float R = constants::kBallRadius;

    // Board face at z = 0
    if (ball.pos.z < constants::kBoardFaceZ + R) {
        ball.pos.z = constants::kBoardFaceZ + R;
        if (ball.vel.z < 0.0f) {
            float impact = -ball.vel.z;
            Vec3 normal{0.0f, 0.0f, 1.0f};
            Vec3 contact{ball.pos.x, ball.pos.y, constants::kBoardFaceZ};
            // Low restitution on acrylic board face, realistic rolling friction
            float restitution = (impact > 0.15f) ? 0.28f : 0.0f;
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, restitution, 0.09f, MaterialPair::SteelAcrylic, 0.2f);
        } else {
            // Rolling coupling while resting on board face
            float slipX = ball.vel.x - ball.angVel.y * R;
            float slipY = ball.vel.y + ball.angVel.x * R;
            ball.angVel.y += slipX * 0.25f;
            ball.angVel.x -= slipY * 0.25f;
        }
    }

    // Front glass at z = kFrontGlassZ (14.4 mm)
    if (ball.pos.z > constants::kFrontGlassZ - R) {
        ball.pos.z = constants::kFrontGlassZ - R;
        if (ball.vel.z > 0.0f) {
            Vec3 normal{0.0f, 0.0f, -1.0f};
            Vec3 contact{ball.pos.x, ball.pos.y, constants::kFrontGlassZ};
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, 0.56f, 0.06f, MaterialPair::SteelGlass, 0.5f);
        }
    }

    // Outer safety bounds
    if (ball.pos.x < -0.205f) {
        ball.pos.x = -0.205f;
        if (ball.vel.x < 0.0f) ball.vel.x *= -0.4f;
    } else if (ball.pos.x > 0.205f) {
        ball.pos.x = 0.205f;
        if (ball.vel.x > 0.0f) ball.vel.x *= -0.4f;
    }
    if (ball.pos.y > 0.535f) {
        ball.pos.y = 0.535f;
        if (ball.vel.y > 0.0f) ball.vel.y *= -0.4f;
    }
}

void PhysicsWorld::resolveRails(Ball& ball) {
    constexpr float R = constants::kBallRadius;

    for (const auto& seg : board_.rails) {
        // Quick AABB rejection
        float minX = std::min(seg.ax, seg.bx) - (R + seg.halfThickness);
        float maxX = std::max(seg.ax, seg.bx) + (R + seg.halfThickness);
        if (ball.pos.x < minX || ball.pos.x > maxX) continue;
        float minY = std::min(seg.ay, seg.by) - (R + seg.halfThickness);
        float maxY = std::max(seg.ay, seg.by) + (R + seg.halfThickness);
        if (ball.pos.y < minY || ball.pos.y > maxY) continue;

        Vec2 closest = closestPointOnSegment2D(ball.pos.x, ball.pos.y, seg.ax, seg.ay, seg.bx, seg.by);
        float dx = ball.pos.x - closest.x;
        float dy = ball.pos.y - closest.y;
        float distSq = dx * dx + dy * dy;
        float minDist = R + seg.halfThickness;

        if (distSq < minDist * minDist && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            float nx = dx / dist;
            float ny = dy / dist;

            // One-way return-prevention flap lets freshly launched balls pass upward/rightward
            if (seg.kind == RailKind::OneWayFlap) {
                if (!ball.exitedLauncher) continue;
                float side = nx * seg.blockNormalX + ny * seg.blockNormalY;
                if (side < 0.0f) continue;
            }

            float penetration = minDist - dist;
            ball.pos.x += nx * penetration;
            ball.pos.y += ny * penetration;

            Vec3 normal{nx, ny, 0.0f};
            Vec3 contact{closest.x + nx * seg.halfThickness, closest.y + ny * seg.halfThickness, ball.pos.z};
            MaterialPair mat = (seg.kind == RailKind::YakumonoAcrylic)
                ? MaterialPair::SteelAcrylic
                : MaterialPair::SteelRail;
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, seg.restitution, seg.friction, mat, 0.35f);
        }
    }
}

void PhysicsWorld::resolvePins(Ball& ball) {
    constexpr float R = constants::kBallRadius;

    for (size_t i = 0; i < board_.pins.size(); ++i) {
        const auto& pin = board_.pins[i];
        float dx = ball.pos.x - pin.x;
        float dy = ball.pos.y - pin.y;
        float maxR = R + pin.headRadius;
        if (std::abs(dx) > maxR || std::abs(dy) > maxR) continue;

        // Effective collision radius slightly wider near the domed brass pin head (z > 9mm)
        float effPinRadius = (ball.pos.z > 0.0088f) ? pin.headRadius : pin.shaftRadius;
        float minDist = R + effPinRadius;
        float distSq = dx * dx + dy * dy;

        if (distSq < minDist * minDist && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            float nx = dx / dist;
            float ny = dy / dist;

            // Subtle 3D normal component from real pin head bevel & slight nail tilt
            // Causes authentic lively Z-chatter against the front glass on crisp pin strikes!
            float nz = pin.tiltZ + (ball.pos.z > 0.0085f ? 0.09f : 0.035f);
            float invLen = 1.0f / std::sqrt(nx * nx + ny * ny + nz * nz);
            Vec3 normal{nx * invLen, ny * invLen, nz * invLen};

            float penetration = minDist - dist;
            ball.pos.x += nx * penetration;
            ball.pos.y += ny * penetration;

            Vec3 contact{pin.x + nx * effPinRadius, pin.y + ny * effPinRadius, ball.pos.z};
            float seed = static_cast<float>((i * 37) % 100) / 100.0f;
            // Hardened steel on brass nail: lively ~0.64 restitution, crisp low friction
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, 0.64f, 0.09f, MaterialPair::SteelBrassPin, seed);
        }
    }
}

void PhysicsWorld::resolveWindmills(Ball& ball, float /*dt*/) {
    constexpr float R = constants::kBallRadius;

    for (size_t wi = 0; wi < board_.windmills.size(); ++wi) {
        auto& wm = board_.windmills[wi];
        float dx = ball.pos.x - wm.x;
        float dy = ball.pos.y - wm.y;
        float bound = wm.radius + R + wm.bladeHalfWidth;
        if (dx * dx + dy * dy > bound * bound) continue;

        // 1. Center hub collision
        float hubMin = wm.hubRadius + R;
        float distSq = dx * dx + dy * dy;
        if (distSq < hubMin * hubMin && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            Vec3 normal{dx / dist, dy / dist, 0.02f};
            normal = normal * (1.0f / length(normal));
            ball.pos.x += (dx / dist) * (hubMin - dist);
            ball.pos.y += (dy / dist) * (hubMin - dist);
            applyImpulse(ball, normal, {wm.x, wm.y, ball.pos.z}, {0.0f, 0.0f, 0.0f}, 0.45f, 0.12f, MaterialPair::SteelWindmill, 0.4f);
        }

        // 2. Rotating blade segments
        for (int b = 0; b < wm.bladeCount; ++b) {
            float theta = wm.angle + (2.0f * constants::kPi * static_cast<float>(b)) / static_cast<float>(wm.bladeCount);
            float cosT = std::cos(theta);
            float sinT = std::sin(theta);
            float ax = wm.x + wm.hubRadius * cosT;
            float ay = wm.y + wm.hubRadius * sinT;
            float bx = wm.x + wm.radius * cosT;
            float by = wm.y + wm.radius * sinT;

            Vec2 closest = closestPointOnSegment2D(ball.pos.x, ball.pos.y, ax, ay, bx, by);
            float cdx = ball.pos.x - closest.x;
            float cdy = ball.pos.y - closest.y;
            float cDistSq = cdx * cdx + cdy * cdy;
            float minDist = R + wm.bladeHalfWidth;

            if (cDistSq < minDist * minDist && cDistSq > 1e-12f) {
                float cDist = std::sqrt(cDistSq);
                float nx = cdx / cDist;
                float ny = cdy / cDist;

                ball.pos.x += nx * (minDist - cDist);
                ball.pos.y += ny * (minDist - cDist);

                // Blade surface velocity at contact point: v = omega x r
                float rx = closest.x - wm.x;
                float ry = closest.y - wm.y;
                Vec3 bladeVel{-wm.angularVel * ry, wm.angularVel * rx, 0.0f};
                Vec3 relVel = ball.vel - bladeVel;
                float vn = relVel.x * nx + relVel.y * ny;

                if (vn < 0.0f) {
                    // Coupled rotational impulse between steel ball and windmill rotor
                    float rCrossN = rx * ny - ry * nx;
                    float invMassEff = (1.0f / constants::kBallMass) + (rCrossN * rCrossN) / wm.inertia;
                    float restitution = 0.34f;
                    float j = -(1.0f + restitution) * vn / invMassEff;

                    ball.vel.x += (j / constants::kBallMass) * nx;
                    ball.vel.y += (j / constants::kBallMass) * ny;
                    ball.vel.z += std::min(0.18f, std::abs(vn) * 0.08f);

                    // Opposite impulse spins the windmill!
                    wm.angularVel -= (j * rCrossN) / wm.inertia;
                    wm.angularVel = clampf(wm.angularVel, -32.0f, 32.0f);

                    if (-vn > 0.12f) {
                        CollisionEvent ev;
                        ev.pair = MaterialPair::SteelWindmill;
                        ev.impactSpeed = -vn;
                        ev.x = closest.x;
                        ev.y = closest.y;
                        ev.z = ball.pos.z;
                        ev.pitchSeed = static_cast<float>(wi) * 0.5f + 0.2f;
                        emitEvent(ev);
                    }
                }
            }
        }
    }
}

void PhysicsWorld::resolveOscillatingGate(Ball& ball) {
    constexpr float R = constants::kBallRadius;
    const auto& gate = board_.vGate;

    // Gate arm hangs downward from pivot, swinging left/right by currentAngle
    float tipX = gate.pivotX + gate.armLength * std::sin(gate.currentAngle);
    float tipY = gate.pivotY - gate.armLength * std::cos(gate.currentAngle);

    Vec2 closest = closestPointOnSegment2D(ball.pos.x, ball.pos.y, gate.pivotX, gate.pivotY, tipX, tipY);
    float dx = ball.pos.x - closest.x;
    float dy = ball.pos.y - closest.y;
    float distSq = dx * dx + dy * dy;
    float minDist = R + gate.halfThickness;

    if (distSq < minDist * minDist && distSq > 1e-12f) {
        float dist = std::sqrt(distSq);
        float nx = dx / dist;
        float ny = dy / dist;
        ball.pos.x += nx * (minDist - dist);
        ball.pos.y += ny * (minDist - dist);

        // Instantaneous angular velocity of oscillating arm
        float omega = std::cos(gate.phase) * gate.maxAngle * gate.angularFreq;
        float rx = closest.x - gate.pivotX;
        float ry = closest.y - gate.pivotY;
        Vec3 armVel{-omega * ry, omega * rx, 0.0f};

        Vec3 normal{nx, ny, 0.03f};
        normal = normal * (1.0f / length(normal));
        applyImpulse(ball, normal, {closest.x, closest.y, ball.pos.z}, armVel, 0.42f, 0.10f, MaterialPair::SteelAcrylic, 0.7f);
    }
}

void PhysicsWorld::resolveBallToBall() {
    constexpr float minDist = constants::kBallDiameter;
    constexpr float minDistSq = minDist * minDist;

    const size_t n = balls_.size();
    for (size_t i = 0; i < n; ++i) {
        if (!balls_[i].active) continue;
        for (size_t j = i + 1; j < n; ++j) {
            if (!balls_[j].active) continue;

            Vec3 delta = balls_[j].pos - balls_[i].pos;
            float distSq = lengthSq(delta);
            if (distSq >= minDistSq || distSq < 1e-12f) continue;

            float dist = std::sqrt(distSq);
            Vec3 normal = delta * (1.0f / dist);
            float overlap = 0.5f * (minDist - dist);
            balls_[i].pos = balls_[i].pos - normal * overlap;
            balls_[j].pos = balls_[j].pos + normal * overlap;

            Vec3 relVel = balls_[j].vel - balls_[i].vel;
            float vn = dot(relVel, normal);
            if (vn < 0.0f) {
                // Steel-on-steel chrome spheres: crisp ~0.88 elastic restitution!
                constexpr float e = 0.88f;
                float jNormal = -(1.0f + e) * vn * (0.5f * constants::kBallMass);
                Vec3 impulse = normal * (jNormal / constants::kBallMass);
                balls_[i].vel = balls_[i].vel - impulse;
                balls_[j].vel = balls_[j].vel + impulse;

                // Tangential friction spin transfer
                Vec3 tangentVel = relVel - normal * vn;
                float vtLen = length(tangentVel);
                if (vtLen > 1e-5f) {
                    Vec3 tDir = tangentVel * (1.0f / vtLen);
                    float jt = std::min(0.08f * jNormal, 0.25f * vtLen * constants::kBallMass);
                    Vec3 tImp = tDir * (jt / constants::kBallMass);
                    balls_[i].vel = balls_[i].vel + tImp;
                    balls_[j].vel = balls_[j].vel - tImp;
                }

                if (-vn > 0.14f) {
                    Vec3 mid = (balls_[i].pos + balls_[j].pos) * 0.5f;
                    CollisionEvent ev;
                    ev.pair = MaterialPair::SteelSteelBall;
                    ev.impactSpeed = -vn;
                    ev.x = mid.x;
                    ev.y = mid.y;
                    ev.z = mid.z;
                    ev.pitchSeed = static_cast<float>((balls_[i].id + balls_[j].id) % 16) / 16.0f;
                    emitEvent(ev);
                }
            }
        }
    }
}

void PhysicsWorld::checkPockets() {
    for (auto& ball : balls_) {
        if (!ball.active) continue;

        // Check foul ball returning down the launch lane after a weak shot
        if (ball.age > 0.45f && ball.pos.x < -0.180f && ball.pos.y < 0.072f && ball.vel.y <= 0.15f) {
            ball.active = false;
            credits_ += 1;  // Foul ball returned to tray!
            continue;
        }

        // Anti-stuck watchdog (if ball somehow balances motionless on a pin head > 2.2s, nudge slightly)
        float speedSq = lengthSq(ball.vel);
        if (ball.exitedLauncher && speedSq < 0.0004f) {
            ball.restTimer += constants::kSubstepDt;
            if (ball.restTimer > 0.35f) {
                ball.vel.x += ((ball.id & 1u) ? 0.09f : -0.09f);
                ball.vel.z += 0.04f;
                ball.restTimer = 0.0f;
            }
        } else {
            ball.restTimer = 0.0f;
        }

        // Expire runaway/out-of-bounds balls
        if (ball.pos.y < 0.020f || ball.age > 24.0f) {
            ball.active = false;
            outCount_ += 1;
            continue;
        }

        for (const auto& pocket : board_.pockets) {
            float dx = ball.pos.x - pocket.x;
            float dy = ball.pos.y - pocket.y;
            if (dx * dx + dy * dy <= pocket.captureRadius * pocket.captureRadius) {
                ball.active = false;
                credits_ += pocket.payoutBalls;

                CollisionEvent ev;
                ev.impactSpeed = std::max(0.8f, length(ball.vel));
                ev.x = pocket.x;
                ev.y = pocket.y;
                ev.z = ball.pos.z;
                ev.pitchSeed = 0.5f;

                switch (pocket.kind) {
                    case PocketKind::Heso:
                        hesoHits_ += 1;
                        hesoGlow_ = 1.0f;
                        ev.pair = MaterialPair::PocketHeso;
                        break;
                    case PocketKind::VZone:
                        vZoneHits_ += 1;
                        vZoneGlow_ = 1.0f;
                        ev.pair = MaterialPair::PocketVZone;
                        break;
                    case PocketKind::SideLeft:
                    case PocketKind::SideRight:
                        sideHits_ += 1;
                        ev.pair = MaterialPair::PocketSide;
                        break;
                    case PocketKind::Out:
                    case PocketKind::ReturnLane:
                        outCount_ += 1;
                        ev.pair = MaterialPair::PocketOut;
                        break;
                }
                emitEvent(ev);
                break;
            }
        }
    }
}

void PhysicsWorld::applyImpulse(
    Ball& ball,
    const Vec3& normal,
    const Vec3& contactPoint,
    const Vec3& surfaceVel,
    float restitution,
    float friction,
    MaterialPair pair,
    float pitchSeed
) {
    Vec3 r = contactPoint - ball.pos;
    Vec3 contactVel = ball.vel + cross(ball.angVel, r);
    Vec3 relVel = contactVel - surfaceVel;

    float vn = dot(relVel, normal);
    if (vn >= 0.0f) return;

    float effectiveRestitution = (-vn > 0.12f) ? restitution : 0.0f;
    float jNormal = -(1.0f + effectiveRestitution) * vn * constants::kBallMass;
    ball.vel = ball.vel + normal * (jNormal / constants::kBallMass);

    // Coulomb friction + spin torque coupling
    Vec3 tangentVel = relVel - normal * vn;
    float vt = length(tangentVel);
    if (vt > 1e-5f) {
        Vec3 tDir = tangentVel * (1.0f / vt);
        Vec3 rCrossT = cross(r, tDir);
        float invMassT = (1.0f / constants::kBallMass) + lengthSq(rCrossT) / constants::kBallInertia;
        float jtNoSlip = -vt / invMassT;
        float jtLimit = friction * jNormal;
        float jt = clampf(jtNoSlip, -jtLimit, jtLimit);

        Vec3 tImpulse = tDir * jt;
        ball.vel = ball.vel + tImpulse * (1.0f / constants::kBallMass);
        ball.angVel = ball.angVel + cross(r, tImpulse) * (1.0f / constants::kBallInertia);
    }

    float impact = -vn;
    float minThreshold = (pair == MaterialPair::SteelBrassPin) ? 0.14f
        : (pair == MaterialPair::SteelGlass) ? 0.10f
        : 0.24f;
    if (impact > minThreshold) {
        CollisionEvent ev;
        ev.pair = pair;
        ev.impactSpeed = impact;
        ev.x = contactPoint.x;
        ev.y = contactPoint.y;
        ev.z = contactPoint.z;
        ev.pitchSeed = pitchSeed;
        emitEvent(ev);
    }
}

void PhysicsWorld::emitEvent(const CollisionEvent& ev) {
    if (eventCallback_) {
        eventCallback_(ev);
    }
    if (static_cast<int>(pendingEvents_.size()) < constants::kMaxCollisionEvents) {
        pendingEvents_.push_back(ev);
    }
}

void PhysicsWorld::drainEvents(std::vector<CollisionEvent>& outEvents) {
    outEvents.swap(pendingEvents_);
    pendingEvents_.clear();
}

TelemetrySnapshot PhysicsWorld::telemetry() const {
    TelemetrySnapshot snap;
    snap.credits = credits_;
    snap.ballsFired = ballsFired_;
    int32_t active = 0;
    for (const auto& b : balls_) {
        if (b.active) ++active;
    }
    snap.activeBalls = active;
    snap.hesoHits = hesoHits_;
    snap.vZoneHits = vZoneHits_;
    snap.sideHits = sideHits_;
    snap.outCount = outCount_;
    snap.handlePower = handlePower_;
    snap.lastLaunchSpeed = lastLaunchSpeed_;
    snap.gateAngle = board_.vGate.currentAngle;
    snap.leftWindmillAngle = board_.windmills.size() > 0 ? board_.windmills[0].angle : 0.0f;
    snap.rightWindmillAngle = board_.windmills.size() > 1 ? board_.windmills[1].angle : 0.0f;
    snap.vZoneGlow = vZoneGlow_;
    snap.hesoGlow = hesoGlow_;
    return snap;
}

int PhysicsWorld::writeActiveBallTransforms(float* dst, int maxBalls) const {
    int count = 0;
    for (const auto& b : balls_) {
        if (!b.active) continue;
        if (count >= maxBalls) break;
        int base = count * 7;
        dst[base + 0] = b.pos.x;
        dst[base + 1] = b.pos.y;
        dst[base + 2] = b.pos.z;
        dst[base + 3] = b.orient.x;
        dst[base + 4] = b.orient.y;
        dst[base + 5] = b.orient.z;
        dst[base + 6] = b.orient.w;
        ++count;
    }
    return count;
}

}  // namespace vzone
