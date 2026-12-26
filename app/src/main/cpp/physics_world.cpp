#include "physics_world.hpp"

#include <algorithm>
#include <cmath>

namespace vzone {

namespace {

float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

Vec2 closestPointOnSegment2D(float px, float py, float ax, float ay, float bx, float by) {
    float abx = bx - ax;
    float aby = by - ay;
    float abLenSq = abx * abx + aby * aby;
    float t = 0.0f;
    if (abLenSq > 1e-12f) {
        t = clampf(((px - ax) * abx + (py - ay) * aby) / abLenSq, 0.0f, 1.0f);
    }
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
    frameCounts_ = FrameEventCounts{};
    rng_.seed(seed);
    speedJitterDist_.reset();
    cadenceJitterDist_.reset();
    accumulator_ = 0.0f;
    launchCooldown_ = 0.0f;
    nextBallId_ = 1;
    credits_ = 250;
    ballsFired_ = 0;
    hesoHits_ = 0;
    vZoneHits_ = 0;
    sideHits_ = 0;
    outCount_ = 0;
    timeoutCount_ = 0;
    lastLaunchSpeed_ = 0.0f;
    vZoneGlow_ = 0.0f;
    hesoGlow_ = 0.0f;
}

void PhysicsWorld::setHandleState(float power, bool shooting) {
    handlePower_ = clampf(power, 0.0f, 1.0f);
    bool wasShooting = shooting_;
    shooting_ = shooting;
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
            b.prevPos = pos;
            b.vel = vel;
            b.orient = {0.0f, 0.0f, 0.0f, 1.0f};
            b.exitedLauncher = exitedLauncher;
            b.firstPinGroup = -1;
            return i;
        }
    }
    return -1;
}

bool PhysicsWorld::fireBall(float powerOverride) {
    float p = (powerOverride >= 0.0f) ? clampf(powerOverride, 0.0f, 1.0f) : handlePower_;
    if (p < 0.06f) return false;
    if (credits_ <= 0) {
        credits_ = 250;
    }

    for (const auto& b : balls_) {
        if (!b.active) continue;
        float dx = b.pos.x - board_.launchOrigin.x;
        float dy = b.pos.y - board_.launchOrigin.y;
        if (dx * dx + dy * dy < (constants::kBallDiameter * 1.6f) * (constants::kBallDiameter * 1.6f)) {
            return false;
        }
    }

    // Empirically calibrated launch velocity curve for 17.2 mm smooth steel channel:
    // p=0.25 -> ~2.88 m/s (チョロ打ち: gently clears inner rail into left Bukkomi/left lane)
    // p=0.50 -> ~2.96 m/s (ブッコミ狙い: strikes Bukkomi pin cluster & cascades down left 道釘)
    // p=0.70 -> ~3.07 m/s (天打ち: hits top Ten-kugi crown and drops centrally toward Yakumono)
    // p=0.92 -> ~3.22 m/s (右打ち: hugs dome to right side -> Right Warp -> V-Zone!)
    float nominalSpeed = 2.85f + 0.44f * p * p;
    float jitter = clampf(speedJitterDist_(rng_), -0.042f, 0.042f);
    float launchSpeed = nominalSpeed * (1.0f + jitter);

    float vxJitter = (jitter * 0.22f) * 0.30f;
    float vzJitter = std::abs(jitter) * 0.14f;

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
    frameCounts_.launches += 1;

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
    float clamped = clampf(frameDeltaSeconds, 0.0f, 0.05f);
    accumulator_ += clamped;

    int maxSubsteps = 32;
    while (accumulator_ >= constants::kSubstepDt && maxSubsteps-- > 0) {
        stepFixed(constants::kSubstepDt);
        accumulator_ -= constants::kSubstepDt;
    }
}

void PhysicsWorld::stepFixed(float dt) {
    vZoneGlow_ = std::max(0.0f, vZoneGlow_ - dt * 0.85f);
    hesoGlow_ = std::max(0.0f, hesoGlow_ - dt * 1.45f);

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

    // Advance oscillating V-Gate
    board_.vGate.phase += board_.vGate.angularFreq * dt;
    if (board_.vGate.phase > 2.0f * constants::kPi) {
        board_.vGate.phase -= 2.0f * constants::kPi;
    }
    board_.vGate.currentAngle = std::sin(board_.vGate.phase) * board_.vGate.maxAngle;

    // Advance windmills
    for (auto& wm : board_.windmills) {
        wm.angle += wm.angularVel * dt;
        wm.angularVel *= std::exp(-wm.damping * dt);
    }

    // Snapshot previous positions for swept ball-ball CCD and directional pocket checks
    for (auto& ball : balls_) {
        if (ball.active) {
            ball.prevPos = ball.pos;
        }
    }

    // Advance each ball with CCD micro-substepping
    for (auto& ball : balls_) {
        if (!ball.active) continue;
        advanceBallWithCcd(ball, dt);
    }

    // Swept ball-to-ball 3D collisions + post-resolution board/glass clamping
    resolveBallToBall(dt);

    // Directional pocket entry detection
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

    ball.vel.y += constants::kGravityY * dt;
    ball.vel.z += constants::kGravityZ * dt;

    float drag = 1.0f - 0.025f * dt;
    ball.vel = ball.vel * drag;
    ball.angVel = ball.angVel * (1.0f - 0.12f * dt);

    ball.pos = ball.pos + ball.vel * dt;

    // Mark launcher exit once ball crosses past the inner rail tip (~x > -0.128 or right of flap)
    if (!ball.exitedLauncher && (ball.pos.x > -0.128f && ball.pos.y > 0.440f)) {
        ball.exitedLauncher = true;
    }

    resolveBoardAndGlass(ball);
    resolveRails(ball);
    resolvePins(ball);
    resolveWindmills(ball);
    resolveOscillatingGate(ball);
    // Re-clamp Z after any 3D pin/rail impulse so board/glass bounds are never breached
    resolveBoardAndGlass(ball);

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

    if (ball.pos.z < constants::kBoardFaceZ + R) {
        ball.pos.z = constants::kBoardFaceZ + R;
        if (ball.vel.z < 0.0f) {
            float impact = -ball.vel.z;
            Vec3 normal{0.0f, 0.0f, 1.0f};
            Vec3 contact{ball.pos.x, ball.pos.y, constants::kBoardFaceZ};
            float restitution = (impact > 0.15f) ? 0.26f : 0.0f;
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, restitution, 0.08f, MaterialPair::SteelAcrylic, 0.2f);
        } else {
            float slipX = ball.vel.x - ball.angVel.y * R;
            float slipY = ball.vel.y + ball.angVel.x * R;
            ball.angVel.y += slipX * 0.25f;
            ball.angVel.x -= slipY * 0.25f;
        }
    }

    if (ball.pos.z > constants::kFrontGlassZ - R) {
        ball.pos.z = constants::kFrontGlassZ - R;
        if (ball.vel.z > 0.0f) {
            Vec3 normal{0.0f, 0.0f, -1.0f};
            Vec3 contact{ball.pos.x, ball.pos.y, constants::kFrontGlassZ};
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, 0.56f, 0.05f, MaterialPair::SteelGlass, 0.5f);
        }
    }

    if (ball.pos.x < -0.206f) {
        ball.pos.x = -0.206f;
        if (ball.vel.x < 0.0f) ball.vel.x *= -0.4f;
    } else if (ball.pos.x > 0.206f) {
        ball.pos.x = 0.206f;
        if (ball.vel.x > 0.0f) ball.vel.x *= -0.4f;
    }
    if (ball.pos.y > 0.538f) {
        ball.pos.y = 0.538f;
        if (ball.vel.y > 0.0f) ball.vel.y *= -0.4f;
    }
}

void PhysicsWorld::resolveRails(Ball& ball) {
    constexpr float R = constants::kBallRadius;

    for (const auto& seg : board_.rails) {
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

            // Directional one-way flap: blocks only balls trying to re-enter launch lane from playfield side
            if (seg.kind == RailKind::OneWayFlap) {
                float approach = ball.vel.x * seg.blockNormalX + ball.vel.y * seg.blockNormalY;
                float prevSide = (ball.prevPos.x - seg.ax) * seg.blockNormalX +
                                 (ball.prevPos.y - seg.ay) * seg.blockNormalY;
                if (!ball.exitedLauncher || approach > 0.0f || prevSide < 0.0f) {
                    continue;
                }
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
    constexpr float kHeadZ = 0.0114f;  // Center of domed brass nail head

    for (size_t i = 0; i < board_.pins.size(); ++i) {
        const auto& pin = board_.pins[i];
        float dx = ball.pos.x - pin.x;
        float dy = ball.pos.y - pin.y;
        float maxR = R + pin.headRadius;
        if (std::abs(dx) > maxR || std::abs(dy) > maxR) continue;

        // Unified 3D brass nail geometry:
        // (1) cylindrical shaft from z = 0..kHeadZ with shaftRadius
        // (2) spherical domed head centered at (pin.x, pin.y, kHeadZ) with headRadius
        float xyDistSq = dx * dx + dy * dy;
        float minShaft = R + pin.shaftRadius;
        bool collided = false;
        Vec3 normal{0.0f, 0.0f, 0.0f};
        Vec3 contact{pin.x, pin.y, ball.pos.z};
        float penetration = 0.0f;

        // Check domed brass head sphere first if ball is high in Z
        float dzHead = ball.pos.z - kHeadZ;
        float headDistSq = xyDistSq + dzHead * dzHead;
        float minHead = R + pin.headRadius;
        if (headDistSq < minHead * minHead && headDistSq > 1e-12f && ball.pos.z > kHeadZ - R * 0.4f) {
            float d = std::sqrt(headDistSq);
            normal = {dx / d, dy / d, dzHead / d};
            penetration = minHead - d;
            contact = {pin.x + normal.x * pin.headRadius, pin.y + normal.y * pin.headRadius, kHeadZ + normal.z * pin.headRadius};
            collided = true;
        } else if (xyDistSq < minShaft * minShaft && xyDistSq > 1e-12f) {
            float d = std::sqrt(xyDistSq);
            float nx = dx / d;
            float ny = dy / d;
            // Real nail slight tilt angle rotates cylinder axis slightly in Z
            float nz = std::sin(pin.tiltZ);
            float invLen = 1.0f / std::sqrt(nx * nx + ny * ny + nz * nz);
            normal = {nx * invLen, ny * invLen, nz * invLen};
            penetration = minShaft - d;
            contact = {pin.x + nx * pin.shaftRadius, pin.y + ny * pin.shaftRadius, ball.pos.z};
            collided = true;
        }

        if (collided) {
            // Positional pushout strictly along the SAME unified 3D contact normal
            ball.pos = ball.pos + normal * penetration;
            if (ball.firstPinGroup < 0) {
                ball.firstPinGroup = static_cast<int8_t>(pin.group);
            }
            float seed = static_cast<float>((i * 37) % 100) / 100.0f;
            applyImpulse(ball, normal, contact, {0.0f, 0.0f, 0.0f}, 0.64f, 0.09f, MaterialPair::SteelBrassPin, seed);
        }
    }
}

void PhysicsWorld::resolveWindmills(Ball& ball) {
    constexpr float R = constants::kBallRadius;

    for (size_t wi = 0; wi < board_.windmills.size(); ++wi) {
        auto& wm = board_.windmills[wi];
        float dx = ball.pos.x - wm.x;
        float dy = ball.pos.y - wm.y;
        float bound = wm.radius + R + wm.bladeHalfWidth;
        if (dx * dx + dy * dy > bound * bound) continue;

        // 1. Center hub
        float hubMin = wm.hubRadius + R;
        float distSq = dx * dx + dy * dy;
        if (distSq < hubMin * hubMin && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            Vec3 normal{dx / dist, dy / dist, 0.0f};
            ball.pos = ball.pos + normal * (hubMin - dist);
            applyImpulse(ball, normal, {wm.x + normal.x * wm.hubRadius, wm.y + normal.y * wm.hubRadius, ball.pos.z},
                         {0.0f, 0.0f, 0.0f}, 0.45f, 0.12f, MaterialPair::SteelWindmill, 0.4f);
        }

        // 2. Rotating blades with coupled linear/rotational impulse (energy-consistent, no fake Z kick)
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

                float rx = closest.x - wm.x;
                float ry = closest.y - wm.y;
                Vec3 bladeVel{-wm.angularVel * ry, wm.angularVel * rx, 0.0f};
                Vec3 contact{closest.x + nx * wm.bladeHalfWidth, closest.y + ny * wm.bladeHalfWidth, ball.pos.z};
                Vec3 rBall = contact - ball.pos;
                Vec3 relVel = (ball.vel + cross(ball.angVel, rBall)) - bladeVel;
                float vn = relVel.x * nx + relVel.y * ny;

                if (vn < 0.0f) {
                    float rCrossN = rx * ny - ry * nx;
                    float invMassEff = (1.0f / constants::kBallMass) + (rCrossN * rCrossN) / wm.inertia;
                    float restitution = 0.34f;
                    float j = -(1.0f + restitution) * vn / invMassEff;

                    ball.vel.x += (j / constants::kBallMass) * nx;
                    ball.vel.y += (j / constants::kBallMass) * ny;
                    wm.angularVel = clampf(wm.angularVel - (j * rCrossN) / wm.inertia, -32.0f, 32.0f);

                    // Tangential friction coupling
                    Vec3 normal{nx, ny, 0.0f};
                    Vec3 tangentVel = relVel - normal * vn;
                    float vt = length(tangentVel);
                    if (vt > 1e-5f) {
                        Vec3 tDir = tangentVel * (1.0f / vt);
                        float jt = clampf(-vt * constants::kBallMass * 0.25f, -0.14f * j, 0.14f * j);
                        Vec3 tImp = tDir * jt;
                        ball.vel = ball.vel + tImp * (1.0f / constants::kBallMass);
                        ball.angVel = ball.angVel + cross(rBall, tImp) * (1.0f / constants::kBallInertia);
                    }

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

        float omega = std::cos(gate.phase) * gate.maxAngle * gate.angularFreq;
        float rx = closest.x - gate.pivotX;
        float ry = closest.y - gate.pivotY;
        Vec3 armVel{-omega * ry, omega * rx, 0.0f};

        Vec3 normal{nx, ny, 0.0f};
        applyImpulse(ball, normal, {closest.x, closest.y, ball.pos.z}, armVel, 0.40f, 0.10f, MaterialPair::SteelAcrylic, 0.7f);
    }
}

void PhysicsWorld::resolveBallToBall(float dt) {
    constexpr float minDist = constants::kBallDiameter;
    constexpr float minDistSq = minDist * minDist;
    constexpr float R = constants::kBallRadius;
    const size_t n = balls_.size();

    for (size_t i = 0; i < n; ++i) {
        if (!balls_[i].active) continue;
        for (size_t j = i + 1; j < n; ++j) {
            if (!balls_[j].active) continue;

            // Exact quadratic swept-sphere TOI over [0, 1]:
            // |p0 + dp * t|^2 = minDist^2 -> earliest entry time t in [0, 1]
            Vec3 p0 = balls_[j].prevPos - balls_[i].prevPos;
            Vec3 dp = (balls_[j].pos - balls_[i].pos) - p0;
            float a = lengthSq(dp);
            float b = dot(p0, dp);
            float c = lengthSq(p0) - minDistSq;

            bool hit = false;
            float toi = 1.0f;
            if (c <= 0.0f) {
                hit = true;
                toi = 0.0f;
            } else if (a > 1e-12f && b < 0.0f) {
                float disc = b * b - a * c;
                if (disc >= 0.0f) {
                    float tEntry = (-b - std::sqrt(disc)) / a;
                    if (tEntry >= 0.0f && tEntry <= 1.0f) {
                        hit = true;
                        toi = tEntry;
                    }
                }
            }
            if (!hit) continue;

            Vec3 posI = balls_[i].prevPos + (balls_[i].pos - balls_[i].prevPos) * toi;
            Vec3 posJ = balls_[j].prevPos + (balls_[j].pos - balls_[j].prevPos) * toi;
            Vec3 delta = posJ - posI;
            float distSq = lengthSq(delta);
            if (distSq < 1e-12f) continue;

            float dist = std::sqrt(distSq);
            Vec3 normal = delta * (1.0f / dist);
            float overlap = std::max(0.0f, 0.5f * (minDist - dist));
            balls_[i].pos = posI - normal * overlap;
            balls_[j].pos = posJ + normal * overlap;

            // Re-enforce board face & glass Z bounds immediately after separation
            resolveBoardAndGlass(balls_[i]);
            resolveBoardAndGlass(balls_[j]);

            Vec3 rI = normal * R;
            Vec3 rJ = normal * (-R);
            Vec3 vContactI = balls_[i].vel + cross(balls_[i].angVel, rI);
            Vec3 vContactJ = balls_[j].vel + cross(balls_[j].angVel, rJ);
            Vec3 relVel = vContactJ - vContactI;
            float vn = dot(relVel, normal);

            if (vn < 0.0f) {
                constexpr float e = 0.88f;
                float jNormal = -(1.0f + e) * vn * (0.5f * constants::kBallMass);
                Vec3 impulse = normal * (jNormal / constants::kBallMass);
                balls_[i].vel = balls_[i].vel - impulse;
                balls_[j].vel = balls_[j].vel + impulse;

                // Tangential friction updates BOTH linear velocity AND 3D spin angular velocity
                Vec3 tangentVel = relVel - normal * vn;
                float vtLen = length(tangentVel);
                if (vtLen > 1e-5f) {
                    Vec3 tDir = tangentVel * (1.0f / vtLen);
                    float invMassT = (2.0f / constants::kBallMass) + (2.0f * R * R / constants::kBallInertia);
                    float jt = clampf(-vtLen / invMassT, -0.09f * jNormal, 0.09f * jNormal);
                    Vec3 tImp = tDir * jt;
                    balls_[i].vel = balls_[i].vel - tImp * (1.0f / constants::kBallMass);
                    balls_[j].vel = balls_[j].vel + tImp * (1.0f / constants::kBallMass);
                    balls_[i].angVel = balls_[i].angVel - cross(rI, tImp) * (1.0f / constants::kBallInertia);
                    balls_[j].angVel = balls_[j].angVel + cross(rJ, tImp) * (1.0f / constants::kBallInertia);
                }

                // Advance remainder of substep after TOI impact
                if (toi < 0.999f) {
                    float remDt = dt * (1.0f - toi);
                    balls_[i].pos = balls_[i].pos + balls_[i].vel * remDt;
                    balls_[j].pos = balls_[j].pos + balls_[j].vel * remDt;
                    resolveBoardAndGlass(balls_[i]);
                    resolveBoardAndGlass(balls_[j]);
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

        // Foul ball returning down left launch channel
        if (ball.age > 0.45f && ball.pos.x < -0.178f && ball.pos.y < 0.074f && ball.vel.y <= 0.15f) {
            ball.active = false;
            credits_ += 1;
            continue;
        }

        // Anti-stuck safeguard (only if somehow perfectly balanced)
        float speedSq = lengthSq(ball.vel);
        if (ball.exitedLauncher && speedSq < 0.0005f) {
            ball.restTimer += constants::kSubstepDt;
            if (ball.restTimer > 0.30f) {
                ball.vel.x += ((ball.id & 1u) ? 0.11f : -0.11f);
                ball.vel.y -= 0.04f;
                ball.restTimer = 0.0f;
            }
        } else {
            ball.restTimer = 0.0f;
        }

        if (ball.pos.y < 0.018f || ball.age > 24.0f) {
            ball.active = false;
            outCount_ += 1;
            if (ball.age > 24.0f) timeoutCount_ += 1;
            continue;
        }

        for (const auto& pocket : board_.pockets) {
            // Directional top-entry plane check: ball must be moving downward (not launched upward)
            // and inside the pocket mouth width while crossing or seated inside the pocket cup.
            float dx = std::abs(ball.pos.x - pocket.x);
            bool withinWidth = (dx <= pocket.entryHalfWidth);
            bool crossedTopPlane = (ball.prevPos.y >= pocket.entryPlaneY && ball.pos.y <= pocket.entryPlaneY && ball.vel.y <= 0.05f);
            bool insideCupDescending = (ball.pos.y <= pocket.entryPlaneY && ball.pos.y >= pocket.y - pocket.captureRadius &&
                                        ball.vel.y <= 0.15f &&
                                        (ball.pos.x - pocket.x) * (ball.pos.x - pocket.x) +
                                        (ball.pos.y - pocket.y) * (ball.pos.y - pocket.y) <= pocket.captureRadius * pocket.captureRadius);

            if (withinWidth && (crossedTopPlane || insideCupDescending)) {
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
                        frameCounts_.hesoEntries += 1;
                        ev.pair = MaterialPair::PocketHeso;
                        break;
                    case PocketKind::VZone:
                        vZoneHits_ += 1;
                        vZoneGlow_ = 1.0f;
                        frameCounts_.vZoneEntries += 1;
                        ev.pair = MaterialPair::PocketVZone;
                        break;
                    case PocketKind::SideLeft:
                    case PocketKind::SideRight:
                        sideHits_ += 1;
                        frameCounts_.sideEntries += 1;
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
    if (pair == MaterialPair::SteelBrassPin || pair == MaterialPair::SteelSteelBall) {
        if (impact > frameCounts_.maxPinImpact) {
            frameCounts_.maxPinImpact = impact;
            frameCounts_.maxPinImpactX = contactPoint.x;
            frameCounts_.maxPinImpactY = contactPoint.y;
        }
    }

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

FrameEventCounts PhysicsWorld::drainFrameCounts() {
    FrameEventCounts copy = frameCounts_;
    frameCounts_ = FrameEventCounts{};
    return copy;
}

void PhysicsWorld::drainEvents(std::vector<CollisionEvent>& outEvents) {
    outEvents.assign(pendingEvents_.begin(), pendingEvents_.end());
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
    snap.timeoutCount = timeoutCount_;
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
