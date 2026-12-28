#include "physics_world.hpp"

#include <algorithm>
#include <cmath>
#include <limits>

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
    : board_(BoardLayout::createFlagshipLayout()),
      balls_(constants::kMaxActiveBalls),
      rng_(seed) {
    pendingEvents_.reserve(constants::kMaxCollisionEvents);
}

void PhysicsWorld::reset(uint64_t seed) {
    board_ = BoardLayout::createForMode(boardMode_);
    for (auto& b : balls_) {
        b = Ball{};
    }
    pendingEvents_.clear();
    frameCounts_ = FrameEventCounts{};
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
    timeoutCount_ = 0;
    kruunCount_ = 0;
    throughHits_ = 0;
    denchuHits_ = 0;
    attackerHits_ = 0;
    rightHighwayDrops_ = 0;
    denchuOpen_ = false;
    attackerOpen_ = false;
    wingOpenAngle_ = 0.0f;
    wingOpenTimer_ = 0.0f;
    wingPauseTimer_ = 0.0f;
    wingAngularVel_ = 0.0f;
    wingPulsePhase_ = 0.0f;
    wingCyclesRemaining_ = 0;
    rouletteWheelAngle_ = 0.0f;
    lastLaunchSpeed_ = 0.0f;
    vZoneGlow_ = 0.0f;
    hesoGlow_ = 0.0f;
    kruunGlow_ = 0.0f;
    throughGlow_ = 0.0f;
    denchuGlow_ = 0.0f;
    attackerGlow_ = 0.0f;
    bumperGlow_ = 0.0f;
}

void PhysicsWorld::setBoardMode(int32_t mode) {
    boardMode_ = (mode >= 0 && mode < kBoardModeCount) ? mode : kBoardModeDigipachi;
    board_ = BoardLayout::createForMode(boardMode_);
    for (auto& b : balls_) {
        b = Ball{};
    }
    denchuOpen_ = false;
    attackerOpen_ = false;
    wingOpenAngle_ = 0.0f;
    wingOpenTimer_ = 0.0f;
    wingPauseTimer_ = 0.0f;
    wingAngularVel_ = 0.0f;
    wingPulsePhase_ = 0.0f;
    wingCyclesRemaining_ = 0;
    rouletteWheelAngle_ = 0.0f;
    bumperGlow_ = 0.0f;
}

void PhysicsWorld::setHandleState(float power, bool shooting) {
    handlePower_ = clampf(power, 0.0f, 1.0f);
    bool wasShooting = shooting_;
    shooting_ = shooting;
    if (shooting_ && !wasShooting && launchCooldown_ > 0.05f) {
        launchCooldown_ = 0.02f;
    }
}

void PhysicsWorld::setDenchuOpen(bool open) {
    denchuOpen_ = open;
}

void PhysicsWorld::setAttackerOpen(bool open) {
    attackerOpen_ = open;
}

void PhysicsWorld::addCredits(int32_t delta) {
    addCredits64(static_cast<int64_t>(delta));
}

void PhysicsWorld::addCredits64(int64_t delta) {
    constexpr int64_t kMaxCredits = std::numeric_limits<int64_t>::max();
    if (delta >= 0) {
        if (credits_ > kMaxCredits - delta) {
            credits_ = kMaxCredits;
        } else {
            credits_ += delta;
        }
    } else {
        // Avoid UB negating INT64_MIN by comparing directly via credits_ + delta
        if (credits_ <= 0 || delta < -credits_) {
            credits_ = 0;
        } else {
            credits_ += delta;
        }
    }
}

void PhysicsWorld::setAutoRefill(bool enabled) {
    autoRefill_ = enabled;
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

void PhysicsWorld::setNailLabOffsetsMm(
    float inochiDeltaMm,
    float michiDeltaMm,
    float yoriDeltaMm,
    float rightWarpDeltaMm
) {
    float inochiHalf = clampf(inochiDeltaMm, -1.2f, 1.8f) * 0.0005f;   // +/- total gap split symmetrically
    float michiShift = clampf(michiDeltaMm, -1.5f, 1.5f) * 0.001f;     // + lifts outer Michi steeper toward Heso
    float yoriShift = clampf(yoriDeltaMm, -1.5f, 1.5f) * 0.001f;       // + opens approach toward center
    float rightShift = clampf(rightWarpDeltaMm, -1.5f, 1.5f) * 0.001f; // + widens right warp intake

    for (auto& pin : board_.pins) {
        pin.x = pin.baseX;
        pin.y = pin.baseY;
        float signX = (pin.baseX >= 0.0f) ? 1.0f : -1.0f;

        switch (pin.group) {
            case PinGroup::Inochi:
                pin.x = pin.baseX + signX * inochiHalf;
                break;
            case PinGroup::Michi: {
                // Outer pins shift slightly more in Y to adjust diagonal ramp angle smoothly
                float outerWeight = clampf((std::abs(pin.baseX) - 0.025f) / 0.090f, 0.0f, 1.0f);
                pin.y = pin.baseY + michiShift * outerWeight;
                break;
            }
            case PinGroup::Yori:
                pin.x = pin.baseX + signX * yoriShift * 0.65f;
                pin.y = pin.baseY + yoriShift * 0.35f;
                break;
            case PinGroup::RightRoute:
                if (pin.baseY < 0.415f) {
                    pin.x = pin.baseX + rightShift * 0.6f;
                    pin.y = pin.baseY + rightShift * 0.4f;
                }
                break;
            case PinGroup::Bukkomi:
                if (isHanemonoMode(boardMode_)) {
                    // Hanemono modes have no Digipachi RightRoute; 4th Nail Lab slider tunes symmetric shoulder wing-approach pins!
                    pin.x = pin.baseX + signX * rightShift * 0.60f;
                    pin.y = pin.baseY + rightShift * 0.40f;
                }
                break;
            default:
                break;
        }
    }
}

void PhysicsWorld::resetNailOffsets() {
    for (auto& pin : board_.pins) {
        pin.x = pin.baseX;
        pin.y = pin.baseY;
    }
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

float PhysicsWorld::sampleGaussian(float stddev) {
    // Explicit cross-platform Box-Muller from std::mt19937_64 so libc++ (macOS/Android)
    // and libstdc++ (Linux CI) generate identical trajectories from the same seed.
    constexpr double kInv53 = 1.0 / 9007199254740992.0;  // 2^-53
    double u1 = (static_cast<double>(rng_() >> 11) + 0.5) * kInv53;
    double u2 = static_cast<double>(rng_() >> 11) * kInv53;
    double r = std::sqrt(-2.0 * std::log(u1));
    double z0 = r * std::cos(6.28318530717958647692 * u2);
    return static_cast<float>(z0 * static_cast<double>(stddev));
}

bool PhysicsWorld::fireBall(float powerOverride) {
    float p = (powerOverride >= 0.0f) ? clampf(powerOverride, 0.0f, 1.0f) : handlePower_;
    if (p < 0.06f) return false;
    if (credits_ <= 0) {
        if (autoRefill_) {
            credits_ = 250;
        } else {
            return false;
        }
    }

    for (const auto& b : balls_) {
        if (!b.active) continue;
        float dx = b.pos.x - board_.launchOrigin.x;
        float dy = b.pos.y - board_.launchOrigin.y;
        if (dx * dx + dy * dy < (constants::kBallDiameter * 1.6f) * (constants::kBallDiameter * 1.6f)) {
            return false;
        }
    }

    // Preserve Choro (0.25), Bukkomi (0.50), Ten (0.70), and Hanemono (<= 0.72) ballistics verbatim;
    // smoothly engage full right-shoot solenoid power across p in (0.72, 0.84] so the entire UI
    // right-shoot band p = 0.84..1.00 clears the crown & Ten pins 100% into the upper-right plastic guide.
    float nominalSpeed = 2.875f + 0.48f * p * p * p;
    if (p > 0.72f) {
        float rt = clampf((p - 0.72f) / 0.12f, 0.0f, 1.0f);
        float smooth = rt * rt * (3.0f - 2.0f * rt);
        nominalSpeed += 0.125f * smooth;
    }
    float jitter = clampf(sampleGaussian(0.0085f), -0.020f, 0.020f);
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
    kruunGlow_ = std::max(0.0f, kruunGlow_ - dt * 1.25f);
    throughGlow_ = std::max(0.0f, throughGlow_ - dt * 2.20f);
    denchuGlow_ = std::max(0.0f, denchuGlow_ - dt * 1.65f);
    attackerGlow_ = std::max(0.0f, attackerGlow_ - dt * 1.85f);
    bumperGlow_ = std::max(0.0f, bumperGlow_ - dt * 2.40f);

    if (launchCooldown_ > 0.0f) {
        launchCooldown_ -= dt;
    }
    if (shooting_ && handlePower_ >= 0.08f && launchCooldown_ <= 0.0f) {
        if (fireBall()) {
            // Subtle deterministic solenoid cadence rhythm strictly in [0.582, 0.618] s
            float jitter = clampf(sampleGaussian(0.0085f), -0.018f, 0.018f);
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

    // Hanemono modes (1 & 5): Advance mechanical wing pair solenoid state
    if (isHanemonoMode(boardMode_)) {
        updateHanemonoWings(dt);
    }

    // Mode 5: Advance continuously spinning 6-pocket mechanical Roulette Wheel
    if (boardMode_ == kBoardModeHanemonoRoulette) {
        rouletteWheelAngle_ += 1.55f * dt;
        if (rouletteWheelAngle_ >= 2.0f * constants::kPi) {
            rouletteWheelAngle_ -= 2.0f * constants::kPi;
        }
    }

    // Advance windmills
    for (auto& wm : board_.windmills) {
        wm.angle += wm.angularVel * dt;
        wm.angularVel *= std::exp(-wm.damping * dt);
    }

    for (auto& ball : balls_) {
        if (ball.active) {
            ball.prevPos = ball.pos;
        }
    }

    for (auto& ball : balls_) {
        if (!ball.active) continue;
        advanceBallWithCcd(ball, dt);
    }

    resolveBallToBall(dt);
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
        if (!ball.active) break;
    }
}

void PhysicsWorld::integrateBallSubstep(Ball& ball, float dt) {
    ball.age += dt;
    if (ball.kruunExitCooldown > 0.0f) {
        ball.kruunExitCooldown = std::max(0.0f, ball.kruunExitCooldown - dt);
    }
    if (ball.bumperCooldown > 0.0f) {
        ball.bumperCooldown = std::max(0.0f, ball.bumperCooldown - dt);
    }

    if (!ball.inKruun) {
        // Standard 4.5-degree tilted board gravity
        ball.vel.y += constants::kGravityY * dt;
        ball.vel.z += constants::kGravityZ * dt;

        float drag = 1.0f - 0.025f * dt;
        ball.vel = ball.vel * drag;
        ball.angVel = ball.angVel * (1.0f - 0.12f * dt);
        ball.pos = ball.pos + ball.vel * dt;
    } else {
        if (boardMode_ == kBoardModeHanemono) {
            applyHanemonoKruunPhysics(ball, dt);
        } else if (boardMode_ == kBoardModeHanemonoRoulette) {
            applyHanemonoRoulettePhysics(ball, dt);
        } else if (boardMode_ == kBoardModeTripleKruunTower) {
            applyTripleKruunTowerPhysics(ball, dt);
        } else if (boardMode_ == kBoardModeGoldMiniKruun) {
            applyMiniKruunPhysics(ball, dt);
        } else {
            applyKruunPhysics(ball, dt);
        }
        // P0 audit fix: immediately exit substep if Kruun/Roulette V-hole deactivated this ball!
        if (!ball.active) return;
    }

    if (!ball.exitedLauncher && (ball.pos.x > -0.128f && ball.pos.y > 0.440f)) {
        ball.exitedLauncher = true;
    }

    if (isHanemonoMode(boardMode_)) {
        if (!ball.inKruun) {
            resolveBoardAndGlass(ball);
            resolveRails(ball);
            resolveHanemonoWings(ball);
            if (boardMode_ == kBoardModeHanemonoRoulette || boardMode_ == kBoardModeTripleKruunTower) {
                resolveOscillatingGate(ball);
            }
            resolvePins(ball);
            resolveWindmills(ball);
            resolveBoardAndGlass(ball);
            checkHanemonoKruunEntry(ball, dt);
        }
    } else {
        // Digipachi architectures (0=Flagship, 2=OceanWide, 3=CyberSlalom, 4=GoldMiniKruun, 6=PinballChute):
        // Balls stay physically outside the sealed LCD glass, riding each board's distinct
        // left/center mechanics (Curved/W-Stage wobble on 0/2/6, Slalom + Diverter on 3,
        // Live 56mm Mini-Kruun on 4, Turbo Kick-Bumper on 6) or the Dedicated Right-Shooting Highway.
        if (!ball.inKruun) {
            resolveBoardAndGlass(ball);
            resolveRails(ball);
            if (boardMode_ == kBoardModeDigipachi ||
                boardMode_ == kBoardModeOceanWide ||
                boardMode_ == kBoardModePinballChute) {
                applyCurvedStageAssist(ball, dt);
            }
            resolvePins(ball);
            resolveKickBumper(ball);
            resolveWindmills(ball);
            resolveBoardAndGlass(ball);
            if (boardMode_ == kBoardModeGoldMiniKruun) {
                checkMiniKruunEntry(ball, dt);
            }
        }
    }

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

void PhysicsWorld::updateHanemonoWings(float dt) {
    constexpr float kMaxOpenAngle = 1.12f;  // ~64.2 deg wide mechanical wing scoop opening!
    constexpr float kCycleOpenDuration = 0.65f;
    constexpr float kCyclePauseDuration = 0.14f;
    constexpr float kOpenRate = 12.5f;   // rad/s snappy solenoid open
    constexpr float kCloseRate = 10.0f;  // rad/s classic scoop-in close

    float targetAngle = 0.0f;

    if (attackerOpen_) {
        // 16R round play: keep wings pulsing smoothly wide open so balls pour continuously into yakumono!
        wingPulsePhase_ += dt * 7.5f;
        if (wingPulsePhase_ > 2.0f * constants::kPi) {
            wingPulsePhase_ -= 2.0f * constants::kPi;
        }
        targetAngle = 0.98f + 0.14f * std::sin(wingPulsePhase_);
    } else if (denchuOpen_) {
        // Hanemono RUSH / continuous open-wing mode: rhythmic classic mechanical wing cycles!
        wingPulsePhase_ += dt * 3.8f;
        if (wingPulsePhase_ > 2.0f * constants::kPi) {
            wingPulsePhase_ -= 2.0f * constants::kPi;
        }
        targetAngle = (std::sin(wingPulsePhase_) > -0.25f) ? kMaxOpenAngle : 0.0f;
    } else if (wingOpenTimer_ > 0.0f) {
        wingOpenTimer_ = std::max(0.0f, wingOpenTimer_ - dt);
        targetAngle = kMaxOpenAngle;
        if (wingOpenTimer_ <= 0.0f && wingCyclesRemaining_ > 0) {
            wingPauseTimer_ = kCyclePauseDuration;
        }
    } else if (wingPauseTimer_ > 0.0f) {
        wingPauseTimer_ = std::max(0.0f, wingPauseTimer_ - dt);
        targetAngle = 0.0f;
        if (wingPauseTimer_ <= 0.0f && wingCyclesRemaining_ > 0) {
            wingCyclesRemaining_ -= 1;
            wingOpenTimer_ = kCycleOpenDuration;
            targetAngle = kMaxOpenAngle;
        }
    } else if (wingCyclesRemaining_ > 0) {
        wingCyclesRemaining_ -= 1;
        wingOpenTimer_ = kCycleOpenDuration;
        targetAngle = kMaxOpenAngle;
    } else {
        targetAngle = 0.0f;
    }

    float prevAngle = wingOpenAngle_;
    if (targetAngle > wingOpenAngle_) {
        wingOpenAngle_ = std::min(targetAngle, wingOpenAngle_ + kOpenRate * dt);
    } else if (targetAngle < wingOpenAngle_) {
        wingOpenAngle_ = std::max(targetAngle, wingOpenAngle_ - kCloseRate * dt);
    }
    wingAngularVel_ = (dt > 1e-6f) ? ((wingOpenAngle_ - prevAngle) / dt) : 0.0f;
}

void PhysicsWorld::resolveHanemonoWings(Ball& ball) {
    constexpr float R = constants::kBallRadius;
    const float L = board_.wingBladeLength;
    const float halfT = board_.wingHalfThickness;
    const float sinA = std::sin(wingOpenAngle_);
    const float cosA = std::cos(wingOpenAngle_);

    // Left wing: pivot (-0.068, 0.372), rotates CCW (+wingOpenAngle_) outward-left
    // Right wing: pivot (+0.068, 0.372), rotates CW (-wingOpenAngle_) outward-right
    for (int side = 0; side < 2; ++side) {
        const bool isLeft = (side == 0);
        const Vec2 pivot = isLeft ? board_.leftWingPivot : board_.rightWingPivot;
        const float dirX = isLeft ? -1.0f : 1.0f;
        const float tipX = pivot.x + dirX * L * sinA;
        const float tipY = pivot.y + L * cosA;

        float minX = std::min(pivot.x, tipX) - (R + halfT);
        float maxX = std::max(pivot.x, tipX) + (R + halfT);
        if (ball.pos.x < minX || ball.pos.x > maxX) continue;
        float minY = std::min(pivot.y, tipY) - (R + halfT);
        float maxY = std::max(pivot.y, tipY) + (R + halfT);
        if (ball.pos.y < minY || ball.pos.y > maxY) continue;

        Vec2 closest = closestPointOnSegment2D(ball.pos.x, ball.pos.y, pivot.x, pivot.y, tipX, tipY);
        float dx = ball.pos.x - closest.x;
        float dy = ball.pos.y - closest.y;
        float distSq = dx * dx + dy * dy;
        float minDist = R + halfT;

        if (distSq < minDist * minDist && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            float nx = dx / dist;
            float ny = dy / dist;
            ball.pos.x += nx * (minDist - dist);
            ball.pos.y += ny * (minDist - dist);

            // Angular velocity around +Z: left wing opens CCW (+), right wing opens CW (-)
            float omegaZ = isLeft ? wingAngularVel_ : -wingAngularVel_;
            float rx = closest.x - pivot.x;
            float ry = closest.y - pivot.y;
            Vec3 bladeVel{-omegaZ * ry, omegaZ * rx, 0.0f};
            Vec3 normal{nx, ny, 0.0f};
            Vec3 contact{closest.x + nx * halfT, closest.y + ny * halfT, ball.pos.z};

            // Low-bounce metallic wing scoops balls cleanly inward when open,
            // and deflects balls cleanly outward when closed/upright!
            applyImpulse(ball, normal, contact, bladeVel, 0.24f, 0.10f, MaterialPair::SteelRail, isLeft ? 0.30f : 0.70f);
        }
    }
}

void PhysicsWorld::applyCurvedStageAssist(Ball& ball, float dt) {
    if (!ball.exitedLauncher || ball.inKruun) return;

    const bool isOcean = (boardMode_ == kBoardModeOceanWide);
    const bool isWStage = (boardMode_ == kBoardModePinballChute);
    const float maxAbsX = isOcean ? 0.080f : (isWStage ? 0.078f : 0.072f);
    const float minY = isOcean ? 0.190f : (isWStage ? 0.188f : 0.186f);
    const float maxY = isOcean ? 0.226f : (isWStage ? 0.224f : 0.222f);

    if (std::abs(ball.pos.x) >= maxAbsX || ball.pos.y < minY || ball.pos.y > maxY) return;
    if (std::abs(ball.vel.y) > 0.48f || std::abs(ball.vel.x) > 0.85f) return;

    // Authentic curved-stage & W-stage damped wobble: subtle concave trough cradle + center-groove
    // lateral viscous damping so warp balls rock left <-> right, hesitate near x = 0,
    // and drop cleanly through the central slot between the Inochi nails straight onto Heso!
    float cradleGain = isOcean ? 3.8f : 4.6f;
    if (isWStage) {
        // Gentle W-valley lift ensures balls climb cleanly over the subtle 0.5 mm twin W-ridges
        // with playful left <-> right oscillation and ZERO valley stalls!
        cradleGain = (std::abs(ball.pos.x) > 0.018f) ? 11.5f : 5.2f;
    }
    float cradleAccel = -ball.pos.x * cradleGain;
    ball.vel.x += cradleAccel * dt;
    float dampRate = isWStage
        ? ((std::abs(ball.pos.x) < 0.018f) ? 3.90f : 1.45f)
        : ((std::abs(ball.pos.x) < 0.018f) ? 3.80f : 1.75f);
    ball.vel.x *= std::exp(-dampRate * dt);
}

void PhysicsWorld::checkHanemonoKruunEntry(Ball& ball, float dt) {
    if (ball.inKruun || ball.kruunExitCooldown > 0.0f) return;

    const bool isRoulette = (boardMode_ == kBoardModeHanemonoRoulette);
    const bool isTower = (boardMode_ == kBoardModeTripleKruunTower && board_.hasUpperKruun);
    const auto& k = isTower ? board_.upperKruun : board_.kruun;

    // 1. Inside upper brass Yakumono funnel between the wing pivots:
    //    On Mode 1 guide smoothly all the way to Kruun rim; on Mode 5 & Mode 7 keep gentle guidance
    //    above the oscillating V-gate pivot so the active blade freely kicks balls left or right
    //    before they drop into the spinning Roulette Wheel / Upper Tier Kruun!
    float funnelMinY = isTower ? 0.348f : (isRoulette ? 0.342f : 0.302f);
    if (std::abs(ball.pos.x) < 0.068f && ball.pos.y >= funnelMinY && ball.pos.y <= 0.378f) {
        ball.vel.x -= ball.pos.x * ((isRoulette || isTower) ? 9.5f : 16.0f) * dt;
        if (ball.vel.y > 0.10f) {
            ball.vel.y *= std::exp(-8.0f * dt);
        }
    }

    // 2. Entry into physical 3-Hole Kruun (Mode 1), 6-Pocket Roulette Wheel (Mode 5),
    //    or Mode 7 Upper Tier 3-Hole Kruun (kruunTier = 1).
    //    Capture strictly at physical outer saucer rim (R + 2 mm, zero teleport from outside!)
    float mouthHalfX = k.dishRadius + 0.002f;
    float mouthTopY = k.centerY + k.dishRadius + 0.004f;
    float mouthBotY = k.centerY - k.dishRadius;
    bool inChuteMouth = (std::abs(ball.pos.x) < mouthHalfX && ball.pos.y <= mouthTopY && ball.pos.y >= mouthBotY);
    if (!inChuteMouth) return;

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    if (r > k.dishRadius + 0.002f) return;

    ball.inKruun = true;
    ball.kruunTier = isTower ? 1 : 0;
    ball.kruunTime = 0.0f;

    // Seat cleanly inside outer dish rim preserving entry azimuth
    float entryR = std::min(r, k.dishRadius - constants::kBallRadius * 0.90f);
    float rx = 0.0f;
    float ry = 1.0f;
    if (r > 1e-4f) {
        rx = dx / r;
        ry = dy / r;
    } else {
        rx = (ball.vel.x >= 0.0f) ? 0.28f : -0.28f;
        ry = 0.960f;
    }
    ball.pos.x = k.centerX + rx * entryR;
    ball.pos.y = k.centerY + ry * entryR;
    ball.pos.z = 0.0038f + constants::kBallRadius;

    // Smooth tangential orbital velocity derived purely from real kinetic energy & entry azimuth (zero ball.id bias!)
    float swirlDir = (dx < -0.002f) ? 1.0f : ((dx > 0.002f) ? -1.0f : ((ball.vel.x >= 0.0f) ? 1.0f : -1.0f));
    float tx = -swirlDir * ry;
    float ty = swirlDir * rx;

    float incomingSpeed = clampf(std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y), 0.20f, 2.20f);
    float entryAzimuth = std::atan2(ry, rx);
    float phaseMix = std::fmod(std::abs(dx) * 43.0f + incomingSpeed * 0.61f + std::abs(entryAzimuth) * 0.37f, 1.0f);
    float orbitalSpeed = isTower ? (0.44f + 0.28f * phaseMix) : (0.46f + 0.32f * phaseMix);

    ball.vel = {tx * orbitalSpeed, ty * orbitalSpeed, 0.0f};
    ball.angVel = {-ball.vel.y / constants::kBallRadius, ball.vel.x / constants::kBallRadius, 0.0f};

    kruunCount_ += 1;
    kruunGlow_ = 1.0f;
    frameCounts_.kruunEntries += 1;
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, orbitalSpeed);

    CollisionEvent ev;
    ev.pair = MaterialPair::KruunEnter;
    ev.impactSpeed = std::max(0.9f, incomingSpeed);
    ev.x = ball.pos.x;
    ev.y = ball.pos.y;
    ev.z = ball.pos.z;
    ev.pitchSeed = phaseMix;
    emitEvent(ev);
}

void PhysicsWorld::checkMiniKruunEntry(Ball& ball, float /*dt*/) {
    if (ball.inKruun || ball.kruunExitCooldown > 0.0f || !ball.exitedLauncher) return;

    const auto& k = board_.kruun;
    // Only capture balls arriving into the 56mm Mini-Kruun dish rim from the golden warp chute / upper rim
    if (ball.pos.y < k.centerY - 0.004f || ball.pos.y > k.centerY + k.dishRadius + 0.006f) return;
    if (std::abs(ball.pos.x - k.centerX) > k.dishRadius + 0.004f) return;

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    if (r > k.dishRadius + 0.003f) return;

    ball.inKruun = true;
    ball.kruunTime = 0.0f;

    float entryR = std::min(r, k.dishRadius - constants::kBallRadius * 0.85f);
    float rx = (r > 1e-4f) ? (dx / r) : -0.92f;
    float ry = (r > 1e-4f) ? (dy / r) : 0.39f;
    ball.pos.x = k.centerX + rx * entryR;
    ball.pos.y = k.centerY + ry * entryR;
    ball.pos.z = 0.0032f + constants::kBallRadius;

    // Tangential orbital swirl inside the 56mm golden saucer (0.65..1.5 s suspense!)
    float incomingSpeed = clampf(std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y), 0.18f, 1.80f);
    float entryAzimuth = std::atan2(ry, rx);
    float phaseMix = std::fmod(std::abs(dx) * 57.0f + incomingSpeed * 0.73f + std::abs(entryAzimuth) * 0.41f + static_cast<float>(ball.id % 13) * 0.077f, 1.0f);
    float swirlDir = ((ball.id & 1u) == 0u) ? 1.0f : -1.0f;
    float tx = -swirlDir * ry;
    float ty = swirlDir * rx;
    float orbitalSpeed = 0.36f + 0.22f * phaseMix;

    ball.vel = {tx * orbitalSpeed, ty * orbitalSpeed, 0.0f};
    ball.angVel = {-ball.vel.y / constants::kBallRadius, ball.vel.x / constants::kBallRadius, 0.0f};

    kruunCount_ += 1;
    kruunGlow_ = 1.0f;
    frameCounts_.kruunEntries += 1;
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, orbitalSpeed);

    CollisionEvent ev;
    ev.pair = MaterialPair::KruunEnter;
    ev.impactSpeed = std::max(0.85f, incomingSpeed);
    ev.x = ball.pos.x;
    ev.y = ball.pos.y;
    ev.z = ball.pos.z;
    ev.pitchSeed = phaseMix;
    emitEvent(ev);
}

void PhysicsWorld::applyMiniKruunPhysics(Ball& ball, float dt) {
    const auto& k = board_.kruun;
    ball.kruunTime += dt;
    kruunGlow_ = std::max(kruunGlow_, 0.65f);

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    float invR = (r > 1e-5f) ? (1.0f / r) : 0.0f;
    float rx = dx * invR;
    float ry = dy * invR;

    // Axisymmetric horizontal 56mm parabolic golden saucer: keeps orbital speed balanced across
    // all 3 holes (front-center Heso drop + flanking outer exits) for authentic 0.65..1.5 s swirl!
    float dishSlopeAccel = 5.4f * clampf(r / k.dishRadius, 0.25f, 1.15f);
    ball.vel.x += (-rx * dishSlopeAccel) * dt;
    ball.vel.y += (-ry * dishSlopeAccel) * dt;

    float rollDecay = std::exp(-0.78f * dt);
    ball.vel.x *= rollDecay;
    ball.vel.y *= rollDecay;

    ball.pos.x += ball.vel.x * dt;
    ball.pos.y += ball.vel.y * dt;

    dx = ball.pos.x - k.centerX;
    dy = ball.pos.y - k.centerY;
    r = std::sqrt(dx * dx + dy * dy);

    float maxBallR = k.dishRadius - constants::kBallRadius * 0.85f;
    if (r > maxBallR && r > 1e-5f) {
        float nx = -dx / r;
        float ny = -dy / r;
        ball.pos.x = k.centerX + (dx / r) * maxBallR;
        ball.pos.y = k.centerY + (dy / r) * maxBallR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.06f * vn * nx;
            ball.vel.y -= 1.06f * vn * ny;
        }
    }

    float minBossR = k.centerBossRadius + constants::kBallRadius;
    if (r < minBossR && r > 1e-5f) {
        float nx = dx / r;
        float ny = dy / r;
        ball.pos.x = k.centerX + nx * minBossR;
        ball.pos.y = k.centerY + ny * minBossR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.26f * vn * nx;
            ball.vel.y -= 1.26f * vn * ny;
        }
    }

    float rNorm = clampf(r / k.dishRadius, 0.0f, 1.0f);
    ball.pos.z = (0.0008f + 0.0032f * rNorm * rNorm) + constants::kBallRadius;
    ball.vel.z = 0.0f;
    ball.angVel.x = -ball.vel.y / constants::kBallRadius;
    ball.angVel.y = ball.vel.x / constants::kBallRadius;
    ball.angVel.z *= std::exp(-2.0f * dt);

    float speedXY = std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y);
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, speedXY);

    auto dropCenterToHeso = [&]() {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.4f;
        // Drop dead-center straight onto Inochi / Heso!
        ball.pos = {0.0f, 0.164f, constants::kBallRadius + 0.0004f};
        ball.prevPos = ball.pos;
        ball.vel = {0.0f, -0.22f, 0.0f};
        kruunGlow_ = 1.0f;
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.35f;
        ev.x = 0.0f;
        ev.y = 0.164f;
        ev.z = ball.pos.z;
        ev.pitchSeed = 0.50f;
        emitEvent(ev);
    };

    auto dropFlankHole = [&](bool isLeft) {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.4f;
        const Vec2& exitPos = isLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0004f};
        ball.prevPos = ball.pos;
        ball.vel = {isLeft ? -0.06f : 0.06f, -0.22f, 0.02f};
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.05f;
        ev.x = exitPos.x;
        ev.y = exitPos.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = isLeft ? 0.30f : 0.70f;
        emitEvent(ev);
    };

    if (ball.kruunTime >= 0.65f) {
        auto checkHole = [&](const Vec2& h, float holeR, bool isFrontCenter) -> bool {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            float hDistSq = hx * hx + hy * hy;
            float rimInfluence = holeR * 1.70f;
            if (hDistSq < rimInfluence * rimInfluence && hDistSq > 1e-8f) {
                float hd = std::sqrt(hDistSq);
                float pull = (isFrontCenter ? 4.8f : 3.4f) * (1.0f - hd / rimInfluence);
                ball.vel.x -= (hx / hd) * pull * dt;
                ball.vel.y -= (hy / hd) * pull * dt;
            }
            float speedLimit = (isFrontCenter ? 0.42f : 0.35f) + (ball.kruunTime - 0.65f) * 0.28f;
            return (hDistSq <= holeR * holeR && speedXY <= speedLimit);
        };

        if (checkHole(k.vHole, k.vHoleRadius, true)) {
            dropCenterToHeso();
            return;
        }
        if (checkHole(k.leftDrainHole, k.drainHoleRadius, false)) {
            dropFlankHole(true);
            return;
        }
        if (checkHole(k.rightDrainHole, k.drainHoleRadius, false)) {
            dropFlankHole(false);
            return;
        }
    }

    // Hard safety cap (> 1.85 s): resolve cleanly via nearest of the 3 holes (zero stalls!)
    if (ball.kruunTime > 1.85f) {
        auto distSqTo = [&](const Vec2& h) {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            return hx * hx + hy * hy;
        };
        float dV = distSqTo(k.vHole);
        float dL = distSqTo(k.leftDrainHole);
        float dR = distSqTo(k.rightDrainHole);
        if (dV <= dL && dV <= dR) {
            dropCenterToHeso();
        } else {
            dropFlankHole(dL <= dR);
        }
    }
}

void PhysicsWorld::applyHanemonoRoulettePhysics(Ball& ball, float dt) {
    const auto& k = board_.kruun;
    constexpr float kRouletteOmega = 1.55f;
    constexpr float kPocketRingR = 0.024f;
    ball.kruunTime += dt;
    kruunGlow_ = std::max(kruunGlow_, 0.65f);

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    float invR = (r > 1e-5f) ? (1.0f / r) : 0.0f;
    float rx = dx * invR;
    float ry = dy * invR;

    // Parabolic roulette dish inward slope + subtle rotating-turret surface drag
    float dishSlopeAccel = 4.4f * clampf(r / k.dishRadius, 0.25f, 1.15f);
    float wheelVx = -kRouletteOmega * dy;
    float wheelVy =  kRouletteOmega * dx;

    ball.vel.x += (-rx * dishSlopeAccel + (wheelVx - ball.vel.x) * 0.62f) * dt;
    ball.vel.y += (-ry * dishSlopeAccel + (wheelVy - ball.vel.y) * 0.62f) * dt;

    ball.pos.x += ball.vel.x * dt;
    ball.pos.y += ball.vel.y * dt;

    dx = ball.pos.x - k.centerX;
    dy = ball.pos.y - k.centerY;
    r = std::sqrt(dx * dx + dy * dy);

    float maxBallR = k.dishRadius - constants::kBallRadius * 0.85f;
    if (r > maxBallR && r > 1e-5f) {
        float nx = -dx / r;
        float ny = -dy / r;
        ball.pos.x = k.centerX + (dx / r) * maxBallR;
        ball.pos.y = k.centerY + (dy / r) * maxBallR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.04f * vn * nx;
            ball.vel.y -= 1.04f * vn * ny;
        }
    }

    float minBossR = k.centerBossRadius + constants::kBallRadius;
    if (r < minBossR && r > 1e-5f) {
        float nx = dx / r;
        float ny = dy / r;
        ball.pos.x = k.centerX + nx * minBossR;
        ball.pos.y = k.centerY + ny * minBossR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.28f * vn * nx;
            ball.vel.y -= 1.28f * vn * ny;
        }
    }

    float rNorm = clampf(r / k.dishRadius, 0.0f, 1.0f);
    ball.pos.z = (0.0008f + 0.0038f * rNorm * rNorm) + constants::kBallRadius;
    ball.vel.z = 0.0f;
    ball.angVel.x = -ball.vel.y / constants::kBallRadius;
    ball.angVel.y = ball.vel.x / constants::kBallRadius;
    ball.angVel.z *= std::exp(-2.0f * dt);

    float speedXY = std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y);
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, speedXY);

    auto triggerRouletteVZone = [&](float px, float py) {
        ball.active = false;
        ball.inKruun = false;
        addCredits64(15);
        vZoneHits_ += 1;
        vZoneGlow_ = 1.0f;
        kruunGlow_ = 1.0f;
        frameCounts_.vZoneEntries += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::PocketVZone;
        ev.impactSpeed = 2.4f;
        ev.x = px;
        ev.y = py;
        ev.z = ball.pos.z;
        ev.pitchSeed = 0.5f;
        emitEvent(ev);
    };

    auto triggerRouletteOutHole = [&](bool isLeft) {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.6f;
        const Vec2& exitPos = isLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0005f};
        ball.prevPos = ball.pos;
        ball.vel = {isLeft ? 0.05f : -0.05f, -0.38f, 0.02f};
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.05f;
        ev.x = exitPos.x;
        ev.y = exitPos.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = isLeft ? 0.35f : 0.65f;
        emitEvent(ev);
    };

    // Check all 6 continuously rotating pockets on the r = 0.024 m ring (60 deg spacing)
    if (ball.kruunTime > 0.65f) {
        for (int p = 0; p < 6; ++p) {
            float theta = rouletteWheelAngle_ + static_cast<float>(p) * (constants::kPi / 3.0f);
            float px = k.centerX + kPocketRingR * std::cos(theta);
            float py = k.centerY + kPocketRingR * std::sin(theta);
            float pVx = -kRouletteOmega * (py - k.centerY);
            float pVy =  kRouletteOmega * (px - k.centerX);

            float hx = ball.pos.x - px;
            float hy = ball.pos.y - py;
            float hDistSq = hx * hx + hy * hy;

            const bool isV = (p == 0);
            const float holeR = isV ? k.vHoleRadius : k.drainHoleRadius;
            float rimInfluence = holeR * 1.65f;
            if (hDistSq < rimInfluence * rimInfluence && hDistSq > 1e-8f) {
                float hd = std::sqrt(hDistSq);
                float pull = (isV ? 5.2f : 3.8f) * (1.0f - hd / rimInfluence);
                ball.vel.x -= (hx / hd) * pull * dt;
                ball.vel.y -= (hy / hd) * pull * dt;
            }

            float rVx = ball.vel.x - pVx;
            float rVy = ball.vel.y - pVy;
            float relSpeed = std::sqrt(rVx * rVx + rVy * rVy);
            float speedLimit = (isV ? 0.44f : 0.38f) + (ball.kruunTime - 0.65f) * 0.24f;
            if (hDistSq <= holeR * holeR && relSpeed <= speedLimit) {
                if (isV) {
                    triggerRouletteVZone(px, py);
                } else {
                    triggerRouletteOutHole(px < k.centerX);
                }
                return;
            }
        }
    }

    // Hard safety cap (> 3.8 s): ALWAYS drain cleanly via Out-drain hole (NEVER fabricate V-Zone from timeout!)
    if (ball.kruunTime > 3.8f) {
        triggerRouletteOutHole(ball.pos.x <= k.centerX);
    }
}

void PhysicsWorld::applyTripleKruunTowerPhysics(Ball& ball, float dt) {
    const bool isUpper = (ball.kruunTier == 1 && board_.hasUpperKruun);
    const auto& k = isUpper ? board_.upperKruun : board_.kruun;

    ball.kruunTime += dt;
    kruunGlow_ = std::max(kruunGlow_, 0.65f);

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    float invR = (r > 1e-5f) ? (1.0f / r) : 0.0f;
    float rx = dx * invR;
    float ry = dy * invR;

    // Axisymmetric parabolic saucer physics scaled cleanly to 64mm Upper / 72mm Lower Tower Kruuns
    const float slopeGain = isUpper ? 5.4f : 5.0f;
    float dishSlopeAccel = slopeGain * clampf(r / k.dishRadius, 0.25f, 1.15f);
    ball.vel.x += (-rx * dishSlopeAccel) * dt;
    ball.vel.y += (-ry * dishSlopeAccel) * dt;

    float rollDecay = std::exp((isUpper ? -0.68f : -0.64f) * dt);
    ball.vel.x *= rollDecay;
    ball.vel.y *= rollDecay;

    ball.pos.x += ball.vel.x * dt;
    ball.pos.y += ball.vel.y * dt;

    dx = ball.pos.x - k.centerX;
    dy = ball.pos.y - k.centerY;
    r = std::sqrt(dx * dx + dy * dy);

    float maxBallR = k.dishRadius - constants::kBallRadius * 0.85f;
    if (r > maxBallR && r > 1e-5f) {
        float nx = -dx / r;
        float ny = -dy / r;
        ball.pos.x = k.centerX + (dx / r) * maxBallR;
        ball.pos.y = k.centerY + (dy / r) * maxBallR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.04f * vn * nx;
            ball.vel.y -= 1.04f * vn * ny;
        }
    }

    float minBossR = k.centerBossRadius + constants::kBallRadius;
    if (r < minBossR && r > 1e-5f) {
        float nx = dx / r;
        float ny = dy / r;
        ball.pos.x = k.centerX + nx * minBossR;
        ball.pos.y = k.centerY + ny * minBossR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.30f * vn * nx;
            ball.vel.y -= 1.30f * vn * ny;
        }
    }

    float rNorm = clampf(r / k.dishRadius, 0.0f, 1.0f);
    ball.pos.z = (0.0008f + 0.0036f * rNorm * rNorm) + constants::kBallRadius;
    ball.vel.z = 0.0f;
    ball.angVel.x = -ball.vel.y / constants::kBallRadius;
    ball.angVel.y = ball.vel.x / constants::kBallRadius;
    ball.angVel.z *= std::exp(-2.0f * dt);

    float speedXY = std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y);
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, speedXY);

    auto ejectUpperDrain = [&](bool isLeft) {
        ball.inKruun = false;
        ball.kruunTier = 0;
        ball.kruunExitCooldown = 0.35f;
        const Vec2& exitPos = isLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0005f};
        ball.prevPos = ball.pos;
        ball.vel = {isLeft ? -0.04f : 0.04f, -0.35f, 0.02f};
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.05f;
        ev.x = exitPos.x;
        ev.y = exitPos.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = isLeft ? 0.35f : 0.65f;
        emitEvent(ev);
    };

    auto transitionToLowerKruun = [&]() {
        frameCounts_.upperKruunDrops += 1;
        kruunGlow_ = 1.0f;

        CollisionEvent ev;
        ev.pair = MaterialPair::BumperKick;
        ev.impactSpeed = 1.85f;
        ev.x = k.vHole.x;
        ev.y = k.vHole.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = 0.72f;
        emitEvent(ev);

        const auto& lower = board_.kruun;
        const float lowerEntryR = lower.dishRadius - constants::kBallRadius * 0.85f;
        const float holeOffsetX = ball.pos.x - k.vHole.x;
        const float holeOffsetY = ball.pos.y - k.vHole.y;
        const float phaseMix = std::fmod(
            std::abs(holeOffsetX) * 317.0f + std::abs(holeOffsetY) * 241.0f +
            std::abs(ball.vel.x) * 19.3f + std::abs(ball.vel.y) * 13.7f + ball.age * 2.17f,
            1.0f
        );
        const float azMix = std::fmod(
            std::abs(ball.vel.x) * 11.7f + std::abs(holeOffsetX) * 523.0f + ball.age * 3.71f,
            1.0f
        );
        const float arrivalAzimuth = 0.5f * constants::kPi + (azMix - 0.5f) * 2.2f;
        const float rxLower = std::cos(arrivalAzimuth);
        const float ryLower = std::sin(arrivalAzimuth);
        const float swirlDir = (ball.vel.x >= 0.0f) ? -1.0f : 1.0f;
        const float txLower = -swirlDir * ryLower;
        const float tyLower = swirlDir * rxLower;
        const float lowerOrbitalSpeed = 0.46f + 0.26f * phaseMix;  // ~0.59 m/s mean lively orbital entry spanning >360 deg spiral phase

        ball.kruunTier = 0;
        ball.kruunTime = 0.0f;
        ball.pos.x = lower.centerX + rxLower * lowerEntryR;
        ball.pos.y = lower.centerY + ryLower * lowerEntryR;
        ball.pos.z = 0.0038f + constants::kBallRadius;
        ball.prevPos = ball.pos;
        ball.vel = {txLower * lowerOrbitalSpeed, tyLower * lowerOrbitalSpeed, 0.0f};
        ball.angVel = {-ball.vel.y / constants::kBallRadius, ball.vel.x / constants::kBallRadius, 0.0f};
        frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, lowerOrbitalSpeed);
    };

    auto triggerLowerVZone = [&]() {
        ball.active = false;
        ball.inKruun = false;
        addCredits64(15);
        vZoneHits_ += 1;
        vZoneGlow_ = 1.0f;
        kruunGlow_ = 1.0f;
        frameCounts_.vZoneEntries += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::PocketVZone;
        ev.impactSpeed = 2.4f;
        ev.x = k.vHole.x;
        ev.y = k.vHole.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = 0.5f;
        emitEvent(ev);
    };

    auto ejectLowerDrain = [&](bool isLeft) {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.6f;
        const Vec2& exitPos = isLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0005f};
        ball.prevPos = ball.pos;
        ball.vel = {isLeft ? 0.05f : -0.05f, -0.38f, 0.02f};
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.05f;
        ev.x = exitPos.x;
        ev.y = exitPos.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = isLeft ? 0.35f : 0.65f;
        emitEvent(ev);
    };

    const float minSwirlTime = isUpper ? 0.55f : 0.65f;
    if (ball.kruunTime > minSwirlTime) {
        auto checkHole = [&](const Vec2& h, float holeR, bool isFrontHole) -> bool {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            float hDistSq = hx * hx + hy * hy;
            float rimInfluence = holeR * 1.65f;
            if (hDistSq < rimInfluence * rimInfluence && hDistSq > 1e-8f) {
                float hd = std::sqrt(hDistSq);
                float pull = (isFrontHole ? 5.2f : 3.6f) * (1.0f - hd / rimInfluence);
                ball.vel.x -= (hx / hd) * pull * dt;
                ball.vel.y -= (hy / hd) * pull * dt;
            }
            float speedLimit = (isFrontHole ? 0.45f : 0.37f) + (ball.kruunTime - minSwirlTime) * 0.26f;
            return (hDistSq <= holeR * holeR && speedXY <= speedLimit);
        };

        if (checkHole(k.vHole, k.vHoleRadius, true)) {
            if (isUpper) {
                transitionToLowerKruun();
            } else {
                triggerLowerVZone();
            }
            return;
        }
        if (checkHole(k.leftDrainHole, k.drainHoleRadius, false)) {
            if (isUpper) ejectUpperDrain(true);
            else ejectLowerDrain(true);
            return;
        }
        if (checkHole(k.rightDrainHole, k.drainHoleRadius, false)) {
            if (isUpper) ejectUpperDrain(false);
            else ejectLowerDrain(false);
            return;
        }
    }

    // Hard safety cap: ALWAYS drain cleanly via nearest non-V drain hole (NEVER fabricate drops/V-Zone from timeout!)
    const float maxSwirlTime = isUpper ? 3.2f : 3.8f;
    if (ball.kruunTime > maxSwirlTime) {
        auto distSqTo = [&](const Vec2& h) {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            return hx * hx + hy * hy;
        };
        const bool goLeft = distSqTo(k.leftDrainHole) <= distSqTo(k.rightDrainHole);
        if (isUpper) ejectUpperDrain(goLeft);
        else ejectLowerDrain(goLeft);
    }
}

void PhysicsWorld::applyHanemonoKruunPhysics(Ball& ball, float dt) {
    const auto& k = board_.kruun;
    ball.kruunTime += dt;
    kruunGlow_ = std::max(kruunGlow_, 0.65f);

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    float invR = (r > 1e-5f) ? (1.0f / r) : 0.0f;
    float rx = dx * invR;
    float ry = dy * invR;

    // 1. Axisymmetric level 3D parabolic Kruun saucer (mounted horizontal inside Yakumono!):
    //    Keeps ball orbiting outer dish rim for ~1.5 laps, then spirals smoothly across the r = 0.024 m 3-hole ring!
    float dishSlopeAccel = 4.6f * clampf(r / k.dishRadius, 0.25f, 1.15f);

    ball.vel.x += (-rx * dishSlopeAccel) * dt;
    ball.vel.y += (-ry * dishSlopeAccel) * dt;

    // Gentle rolling friction decays orbital speed over 1.1-2.5 s (authentic 1.5-3.0 lap swirl!)
    float rollDecay = std::exp(-0.58f * dt);
    ball.vel.x *= rollDecay;
    ball.vel.y *= rollDecay;

    ball.pos.x += ball.vel.x * dt;
    ball.pos.y += ball.vel.y * dt;

    // Enforce outer Kruun saucer rim & center conical boss
    dx = ball.pos.x - k.centerX;
    dy = ball.pos.y - k.centerY;
    r = std::sqrt(dx * dx + dy * dy);

    float maxBallR = k.dishRadius - constants::kBallRadius * 0.85f;
    if (r > maxBallR && r > 1e-5f) {
        float nx = -dx / r;
        float ny = -dy / r;
        ball.pos.x = k.centerX + (dx / r) * maxBallR;
        ball.pos.y = k.centerY + (dy / r) * maxBallR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            // Smooth rim glide (low radial bounce so orbit stays circular & axisymmetric)
            ball.vel.x -= 1.04f * vn * nx;
            ball.vel.y -= 1.04f * vn * ny;
        }
    }

    float minBossR = k.centerBossRadius + constants::kBallRadius;
    if (r < minBossR && r > 1e-5f) {
        float nx = dx / r;
        float ny = dy / r;
        ball.pos.x = k.centerX + nx * minBossR;
        ball.pos.y = k.centerY + ny * minBossR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.32f * vn * nx;
            ball.vel.y -= 1.32f * vn * ny;
        }
    }

    // Track 3D parabolic saucer floor height z(r)
    float rNorm = clampf(r / k.dishRadius, 0.0f, 1.0f);
    float dishSurfaceZ = 0.0008f + 0.0038f * rNorm * rNorm;
    ball.pos.z = dishSurfaceZ + constants::kBallRadius;
    ball.vel.z = 0.0f;

    // Realistic rolling spin coupled to saucer orbital velocity
    ball.angVel.x = -ball.vel.y / constants::kBallRadius;
    ball.angVel.y = ball.vel.x / constants::kBallRadius;
    ball.angVel.z *= std::exp(-2.0f * dt);

    float speedXY = std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y);
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, speedXY);

    // 2. Check the 3 physical Kruun holes on the r = 0.024 m ring once ball has swirled >= 0.70 s (~1.5+ laps)
    auto triggerVHole = [&]() {
        ball.active = false;
        ball.inKruun = false;
        addCredits64(15);
        vZoneHits_ += 1;
        vZoneGlow_ = 1.0f;
        kruunGlow_ = 1.0f;
        frameCounts_.vZoneEntries += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::PocketVZone;
        ev.impactSpeed = 2.4f;
        ev.x = k.vHole.x;
        ev.y = k.vHole.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = 0.5f;
        emitEvent(ev);
    };

    auto triggerOutHole = [&](bool isLeft) {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.6f;
        const Vec2& exitPos = isLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0005f};
        ball.prevPos = ball.pos;
        ball.vel = {isLeft ? 0.05f : -0.05f, -0.38f, 0.02f};
        frameCounts_.kruunStageDrops += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::KruunStageDrop;
        ev.impactSpeed = 1.05f;
        ev.x = exitPos.x;
        ev.y = exitPos.y;
        ev.z = ball.pos.z;
        ev.pitchSeed = isLeft ? 0.35f : 0.65f;
        emitEvent(ev);
    };

    if (ball.kruunTime > 0.70f) {
        auto checkHole = [&](const Vec2& h, float holeR, bool isVHole) -> bool {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            float hDistSq = hx * hx + hy * hy;
            float rimInfluence = holeR * 1.65f;
            if (hDistSq < rimInfluence * rimInfluence && hDistSq > 1e-8f) {
                float hd = std::sqrt(hDistSq);
                float pull = (isVHole ? 5.2f : 3.6f) * (1.0f - hd / rimInfluence);
                ball.vel.x -= (hx / hd) * pull * dt;
                ball.vel.y -= (hy / hd) * pull * dt;
            }
            float speedLimit = (isVHole ? 0.46f : 0.38f) + (ball.kruunTime - 0.70f) * 0.24f;
            return (hDistSq <= holeR * holeR && speedXY <= speedLimit);
        };

        // Front-Center V-HOLE at (0.0, 0.234) [6 o'clock] -> Physical V-Zone Jackpot (+15)!
        if (checkHole(k.vHole, k.vHoleRadius, true)) {
            triggerVHole();
            return;
        }
        // Upper-Left Out Hole at (-0.021, 0.270) [10 o'clock] -> drops underneath to bottom out chute!
        if (checkHole(k.leftDrainHole, k.drainHoleRadius, false)) {
            triggerOutHole(true);
            return;
        }
        // Upper-Right Out Hole at (+0.021, 0.270) [2 o'clock] -> drops underneath to bottom out chute!
        if (checkHole(k.rightDrainHole, k.drainHoleRadius, false)) {
            triggerOutHole(false);
            return;
        }
    }

    // Hard safety cap (> 4.0 s): ALWAYS drain cleanly via nearest non-V out hole — NEVER fabricate a V-Zone jackpot from timeout!
    if (ball.kruunTime > 4.0f) {
        auto distSqTo = [&](const Vec2& h) {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            return hx * hx + hy * hy;
        };
        float dL = distSqTo(k.leftDrainHole);
        float dR = distSqTo(k.rightDrainHole);
        triggerOutHole(dL <= dR);
    }
}

void PhysicsWorld::applyKruunPhysics(Ball& ball, float dt) {
    const auto& k = board_.kruun;
    ball.kruunTime += dt;
    kruunGlow_ = std::max(kruunGlow_, 0.65f);

    float dx = ball.pos.x - k.centerX;
    float dy = ball.pos.y - k.centerY;
    float r = std::sqrt(dx * dx + dy * dy);
    float invR = (r > 1e-5f) ? (1.0f / r) : 0.0f;
    float rx = dx * invR;
    float ry = dy * invR;

    // 1. Parabolic saucer inward restoring acceleration (~3.8 m/s^2 = real ~22-deg Kruun dish slope!)
    //    Ball at v=0.45 m/s hugs outer rim (v^2/r > 3.8), then gradually spirals inward across the 3-hole ring!
    float dishSlopeAccel = 3.8f * clampf(r / k.dishRadius, 0.25f, 1.15f);
    float settleGravityY = -0.68f - clampf(ball.kruunTime * 0.32f, 0.0f, 0.95f);

    ball.vel.x += (-rx * dishSlopeAccel) * dt;
    ball.vel.y += (-ry * dishSlopeAccel + settleGravityY) * dt;

    // Gentle rolling decay creates authentic 1.0-1.8s Kruun swirl suspense (玉の粘り!)
    float rollDecay = std::exp(-0.52f * dt);
    ball.vel.x *= rollDecay;
    ball.vel.y *= rollDecay;

    // Update position
    ball.pos.x += ball.vel.x * dt;
    ball.pos.y += ball.vel.y * dt;

    // Recompute radial distance to enforce outer dish wall & center decorative cone boss
    dx = ball.pos.x - k.centerX;
    dy = ball.pos.y - k.centerY;
    r = std::sqrt(dx * dx + dy * dy);

    float maxBallR = k.dishRadius - constants::kBallRadius * 0.85f;
    if (r > maxBallR && r > 1e-5f) {
        float nx = -dx / r;
        float ny = -dy / r;
        ball.pos.x = k.centerX + (dx / r) * maxBallR;
        ball.pos.y = k.centerY + (dy / r) * maxBallR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.28f * vn * nx;
            ball.vel.y -= 1.28f * vn * ny;
        }
    }

    float minBossR = k.centerBossRadius + constants::kBallRadius;
    if (r < minBossR && r > 1e-5f) {
        float nx = dx / r;
        float ny = dy / r;
        ball.pos.x = k.centerX + nx * minBossR;
        ball.pos.y = k.centerY + ny * minBossR;
        float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.35f * vn * nx;
            ball.vel.y -= 1.35f * vn * ny;
        }
    }

    // Track parabolic dish floor height z(r) smoothly for photoreal 3D depth!
    float rNorm = clampf(r / k.dishRadius, 0.0f, 1.0f);
    float dishSurfaceZ = 0.0008f + 0.0036f * rNorm * rNorm;
    ball.pos.z = dishSurfaceZ + constants::kBallRadius;
    ball.vel.z = 0.0f;

    // Couple realistic 3D rolling spin to saucer orbital motion
    ball.angVel.x = -ball.vel.y / constants::kBallRadius;
    ball.angVel.y = ball.vel.x / constants::kBallRadius;
    ball.angVel.z *= std::exp(-2.0f * dt);

    float speedXY = std::sqrt(ball.vel.x * ball.vel.x + ball.vel.y * ball.vel.y);
    frameCounts_.maxKruunOrbitalSpeed = std::max(frameCounts_.maxKruunOrbitalSpeed, speedXY);

    // 2. Check the 3 sculpted Kruun holes once the ball has swirled visibly (>=0.65s)
    if (ball.kruunTime > 0.65f) {
        auto checkHole = [&](const Vec2& h, float holeR, bool isVHole) -> bool {
            float hx = ball.pos.x - h.x;
            float hy = ball.pos.y - h.y;
            float hDistSq = hx * hx + hy * hy;
            float rimInfluence = holeR * 1.80f;
            if (hDistSq < rimInfluence * rimInfluence && hDistSq > 1e-8f) {
                float hd = std::sqrt(hDistSq);
                float pull = (isVHole ? 4.8f : 3.2f) * (1.0f - hd / rimInfluence);
                ball.vel.x -= (hx / hd) * pull * dt;
                ball.vel.y -= (hy / hd) * pull * dt;
            }
            float speedLimit = (isVHole ? 0.44f : 0.34f) + (ball.kruunTime - 0.65f) * 0.24f;
            return (hDistSq <= holeR * holeR && speedXY <= speedLimit);
        };

        // Center-bottom V-ZONE hole!
        if (checkHole(k.vHole, k.vHoleRadius, true)) {
            ball.active = false;
            ball.inKruun = false;
            addCredits64(100);
            vZoneHits_ += 1;
            vZoneGlow_ = 1.0f;
            kruunGlow_ = 1.0f;
            frameCounts_.vZoneEntries += 1;

            CollisionEvent ev;
            ev.pair = MaterialPair::PocketVZone;
            ev.impactSpeed = 2.4f;
            ev.x = k.vHole.x;
            ev.y = k.vHole.y;
            ev.z = ball.pos.z;
            ev.pitchSeed = 0.5f;
            emitEvent(ev);
            return;
        }

        // Left Stage Drain -> ejects onto Lower Stage aimed straight toward 命釘 / ヘソ!
        if (checkHole(k.leftDrainHole, k.drainHoleRadius, false)) {
            ball.inKruun = false;
            ball.kruunExitCooldown = 1.2f;
            ball.pos = {k.leftStageExit.x, k.leftStageExit.y, constants::kBallRadius + 0.0005f};
            ball.prevPos = ball.pos;
            ball.vel = {0.16f + (ball.id % 5) * 0.018f, -0.18f, 0.06f};
            frameCounts_.kruunStageDrops += 1;

            CollisionEvent ev;
            ev.pair = MaterialPair::KruunStageDrop;
            ev.impactSpeed = 1.1f;
            ev.x = k.leftStageExit.x;
            ev.y = k.leftStageExit.y;
            ev.z = ball.pos.z;
            ev.pitchSeed = 0.35f;
            emitEvent(ev);
            return;
        }

        // Right Stage Drain -> ejects onto Lower Stage aimed straight toward 命釘 / ヘソ!
        if (checkHole(k.rightDrainHole, k.drainHoleRadius, false)) {
            ball.inKruun = false;
            ball.kruunExitCooldown = 1.2f;
            ball.pos = {k.rightStageExit.x, k.rightStageExit.y, constants::kBallRadius + 0.0005f};
            ball.prevPos = ball.pos;
            ball.vel = {-0.16f - (ball.id % 5) * 0.018f, -0.18f, 0.06f};
            frameCounts_.kruunStageDrops += 1;

            CollisionEvent ev;
            ev.pair = MaterialPair::KruunStageDrop;
            ev.impactSpeed = 1.1f;
            ev.x = k.rightStageExit.x;
            ev.y = k.rightStageExit.y;
            ev.z = ball.pos.z;
            ev.pitchSeed = 0.65f;
            emitEvent(ev);
            return;
        }
    }

    // Hard safety cap: if ball swirls > 3.6s without dropping, drop into nearest lower hole cleanly
    if (ball.kruunTime > 3.6f) {
        ball.inKruun = false;
        ball.kruunExitCooldown = 1.2f;
        bool goLeft = (ball.pos.x < 0.0f);
        const Vec2& exitPos = goLeft ? k.leftStageExit : k.rightStageExit;
        ball.pos = {exitPos.x, exitPos.y, constants::kBallRadius + 0.0005f};
        ball.prevPos = ball.pos;
        ball.vel = {goLeft ? 0.18f : -0.18f, -0.20f, 0.04f};
        frameCounts_.kruunStageDrops += 1;
    }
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
        } else if (!ball.inKruun) {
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
    constexpr float kPinHeight = constants::kPinHeight;  // 13.20 mm total lathe height
    constexpr float kShaftTopZ = 0.00915f;               // 9.15 mm top of cylindrical brass shaft

    const float bz = ball.pos.z;

    for (size_t i = 0; i < board_.pins.size(); ++i) {
        const auto& pin = board_.pins[i];
        const float shaftR = pin.shaftRadius;
        const float headR = pin.headRadius;
        const float maxReach = R + headR;

        const float dx = ball.pos.x - pin.x;
        const float dy = ball.pos.y - pin.y;
        if (std::abs(dx) > maxReach || std::abs(dy) > maxReach) continue;

        const float rhoSq = dx * dx + dy * dy;
        if (rhoSq >= maxReach * maxReach) continue;

        // Fast exact reject for flat-rolling balls where the cylindrical shaft strictly dominates:
        // at bz <= 6.0 mm and headR <= 2.2 mm, max head reach is <= 6.23 mm < shaftR + R (6.45 mm).
        const float shaftReach = R + shaftR;
        if (bz <= 0.0060f && headR <= 0.0022f && rhoSq >= shaftReach * shaftReach) continue;

        const float rho = std::sqrt(rhoSq);

        // Exact axisymmetric outer radial lathe profile matching ProceduralMeshes.buildBrassPinRaw
        // scaled to (pin.shaftRadius, pin.headRadius, constants::kPinHeight = 0.0132 m).
        struct LatheVertex {
            float r;
            float z;
        };
        constexpr int kProfileVertices = 9;
        const LatheVertex profile[kProfileVertices] = {
            {shaftR,        0.00000f},
            {shaftR,        kShaftTopZ},   // 9.15 mm shaft top
            {0.64f * headR, 0.00975f},     // flared lower shoulder
            {0.84f * headR, 0.01012f},     // upper shoulder
            {0.98f * headR, 0.01050f},     // underside bevel lip
            {headR,         0.01062f},     // head rim girdle bottom
            {headR,         0.01128f},     // head rim girdle top
            {0.80f * headR, 0.01212f},     // top bevel crown
            {0.00f,         kPinHeight}    // 13.20 mm dome apex
        };

        // Check whether (rho, bz) lies inside the solid pin cross-section {(r, z) : 0 <= r <= profileR(z)}
        bool insideSolid = false;
        if (bz >= 0.0f && bz <= kPinHeight) {
            for (int k = 0; k < kProfileVertices - 1; ++k) {
                if (bz >= profile[k].z && bz <= profile[k + 1].z) {
                    const float segDz = profile[k + 1].z - profile[k].z;
                    const float t = (segDz > 1e-9f) ? ((bz - profile[k].z) / segDz) : 0.0f;
                    const float profileR = profile[k].r + (profile[k + 1].r - profile[k].r) * t;
                    insideSolid = (rho < profileR);
                    break;
                }
            }
        }

        // Exact closest point (closestRho, closestZ) on the piecewise-linear outer lathe silhouette
        float bestDistSq = 1e9f;
        float closestRho = shaftR;
        float closestZ = clampf(bz, 0.0f, kShaftTopZ);
        int bestSeg = 0;

        for (int k = 0; k < kProfileVertices - 1; ++k) {
            const Vec2 c = closestPointOnSegment2D(
                rho, bz,
                profile[k].r, profile[k].z,
                profile[k + 1].r, profile[k + 1].z
            );
            const float dr = rho - c.x;
            const float dz = bz - c.y;
            const float dSq = dr * dr + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                closestRho = c.x;
                closestZ = c.y;
                bestSeg = k;
            }
        }

        // Contact occurs strictly iff the ball center is inside the solid or within R of the silhouette
        if (!insideSolid && bestDistSq >= R * R) continue;

        float ux = 1.0f;
        float uy = 0.0f;
        if (rho > 1e-6f) {
            ux = dx / rho;
            uy = dy / rho;
        }

        float nr = 1.0f;
        float nz = 0.0f;
        float penetration = 0.0f;

        if (!insideSolid && bestDistSq > 1e-12f) {
            const float dist = std::sqrt(bestDistSq);
            nr = (rho - closestRho) / dist;
            nz = (bz - closestZ) / dist;
            penetration = R - dist;
        } else {
            // Inside-solid or exact-surface fallback: use outward segment normal (+dz, -dr)
            const float segDr = profile[bestSeg + 1].r - profile[bestSeg].r;
            const float segDz = profile[bestSeg + 1].z - profile[bestSeg].z;
            const float segLen = std::sqrt(segDr * segDr + segDz * segDz);
            if (segLen > 1e-9f) {
                nr = segDz / segLen;
                nz = -segDr / segLen;
            }
            penetration = insideSolid ? (R + std::sqrt(bestDistSq)) : R;
        }

        // Subtle physical shaft tilt (pin.tiltZ) applies ONLY when hitting the vertical shaft region
        if (!insideSolid && bestSeg == 0 && closestZ < kShaftTopZ - 1e-6f) {
            const float nzTilt = std::sin(pin.tiltZ);
            const float invLen = 1.0f / std::sqrt(nr * nr + nzTilt * nzTilt);
            nr *= invLen;
            nz = nzTilt * invLen;
        }

        const Vec3 normal{ux * nr, uy * nr, nz};
        const Vec3 contact{pin.x + ux * closestRho, pin.y + uy * closestRho, closestZ};

        // Resolve position strictly along exact 3D lathe normal (preserves |contact - pos| <= R)
        ball.pos = ball.pos + normal * penetration;
        if (ball.firstPinGroup < 0) {
            ball.firstPinGroup = static_cast<int8_t>(pin.group);
        }

        // Authentic SUJ2 hardened steel vs C3604 plywood-mounted brass pin physics:
        // velocity-dependent elastic-plastic restitution (0.38 low/mid -> 0.49 high speed)
        // + realistic sticky spin friction (0.145) + subtle 3D Z-axis pin-head micro-flutter!
        const float ballSpeed = length(ball.vel);
        const float pinRestitution = clampf(0.38f + ballSpeed * 0.06f, 0.38f, 0.49f);

        Vec3 impulseNormal = normal;
        if (!insideSolid && (ballSpeed > 0.55f || bestSeg >= 1)) {
            const uint32_t h = (ball.id * 2654435761u) ^ (static_cast<uint32_t>(i) * 40503u);
            const float sign = (h & 1u) ? 1.0f : -1.0f;
            const float frac = static_cast<float>((h >> 1) & 0xFFu) / 255.0f;
            const float speedScale = clampf((ballSpeed - 0.55f) / 1.80f, 0.0f, 1.0f);
            // Deterministic ±0.018..0.045 rad Z-normal micro-flutter perturbation
            const float flutterRad = sign * (0.018f + 0.027f * (0.5f * frac + 0.5f * speedScale));
            const float c = std::cos(flutterRad);
            const float s = std::sin(flutterRad);
            const float nrPert = nr * c - nz * s;
            const float nzPert = nr * s + nz * c;
            impulseNormal = {ux * nrPert, uy * nrPert, nzPert};
        }

        const float vApproach = -(ball.vel.x * normal.x + ball.vel.y * normal.y + ball.vel.z * normal.z);
        const float ny = normal.y;

        const float seed = static_cast<float>((i * 37) % 100) / 100.0f;
        applyImpulse(ball, impulseNormal, contact, {0.0f, 0.0f, 0.0f}, pinRestitution, 0.145f, MaterialPair::SteelBrassPin, seed);

        // Clamp angular velocity to realistic physical rolling ceiling (prevents multi-body pinch spin runaway)
        ball.angVel.x = clampf(ball.angVel.x, -650.0f, 650.0f);
        ball.angVel.y = clampf(ball.angVel.y, -650.0f, 650.0f);
        ball.angVel.z = clampf(ball.angVel.z, -650.0f, 650.0f);

        // Energy-conserving Magnus / spin deflection and top-crown nail-hang apply on playfield brass nails only
        // (never destabilize balls guided inside the dedicated RightRoute highway chute!)
        if (pin.group != PinGroup::RightRoute) {
            if (std::abs(ball.angVel.z) > 2.0f && vApproach > 0.10f) {
                const float preVx = ball.vel.x;
                const float preVy = ball.vel.y;
                const float preSpeedXY = std::sqrt(preVx * preVx + preVy * preVy);
                if (preSpeedXY > 0.12f && preSpeedXY < 2.60f) {
                    const float glancing = 1.0f - clampf(std::abs(normal.x * preVx + normal.y * preVy) / preSpeedXY, 0.0f, 1.0f);
                    const float spinAngle = clampf(ball.angVel.z * R, -0.40f, 0.40f) * (0.045f + 0.055f * glancing);
                    const float ca = std::cos(spinAngle);
                    const float sa = std::sin(spinAngle);
                    // Pure XY velocity rotation strictly conserves kinetic energy (zero runaway acceleration!)
                    ball.vel.x = preVx * ca - preVy * sa;
                    ball.vel.y = preVx * sa + preVy * ca;
                    ball.angVel.z *= 0.94f;
                }
            }

            // Authentic brass pin top-crown "nail-hang hesitation": slow ball momentarily hesitates
            // near top crown before tipping left or right, while enforcing >= 0.045 m/s escape so it NEVER balances!
            if (ny > 0.84f && vApproach > 0.0f && vApproach < 0.42f) {
                ball.vel.x *= 0.84f;
                if (ball.vel.y > 0.0f) {
                    ball.vel.y *= 0.85f;
                }
                constexpr float kMinEscapeVx = 0.045f;
                if (std::abs(ball.vel.x) < kMinEscapeVx) {
                    float escapeSign = 0.0f;
                    if (std::abs(dx) > 1e-5f) {
                        escapeSign = (dx >= 0.0f) ? 1.0f : -1.0f;
                    } else if (std::abs(ball.vel.x) > 1e-5f) {
                        escapeSign = (ball.vel.x >= 0.0f) ? 1.0f : -1.0f;
                    } else {
                        escapeSign = (((ball.id + static_cast<uint32_t>(i)) & 1u) == 0u) ? 1.0f : -1.0f;
                    }
                    ball.vel.x = escapeSign * kMinEscapeVx;
                }
            }
        }
    }
}

void PhysicsWorld::resolveKickBumper(Ball& ball) {
    if (!board_.kickBumper.enabled) return;
    constexpr float R = constants::kBallRadius;
    const auto& bmp = board_.kickBumper;

    const float dx = ball.pos.x - bmp.x;
    const float dy = ball.pos.y - bmp.y;
    const float minDist = R + bmp.radius;
    if (std::abs(dx) > minDist || std::abs(dy) > minDist) return;

    const float distSq = dx * dx + dy * dy;
    if (distSq >= minDist * minDist) return;

    float nx = 0.7071f;
    float ny = 0.7071f;
    if (distSq > 1e-12f) {
        const float dist = std::sqrt(distSq);
        nx = dx / dist;
        ny = dy / dist;
    }

    // Push ball cleanly out of bumper radius
    ball.pos.x = bmp.x + nx * minDist;
    ball.pos.y = bmp.y + ny * minDist;

    if (ball.bumperCooldown <= 0.0f) {
        // Energetic electromagnetic solenoid kick biased slightly right/upward toward Left Warp lane
        float dirX = nx + 0.32f;
        float dirY = ny + 0.22f;
        if (dirX * nx + dirY * ny < 0.25f) {
            dirX = nx;
            dirY = ny;
        }
        const float dirLen = std::sqrt(dirX * dirX + dirY * dirY);
        if (dirLen > 1e-6f) {
            dirX /= dirLen;
            dirY /= dirLen;
        } else {
            dirX = nx;
            dirY = ny;
        }

        const float kickSpeed = bmp.kickSpeed;
        ball.vel.x = dirX * kickSpeed;
        ball.vel.y = dirY * kickSpeed;
        ball.vel.z = clampf(ball.vel.z + 0.08f, -0.25f, 0.35f);
        ball.angVel.z = clampf(ball.angVel.z + (nx * dirY - ny * dirX) * 40.0f, -120.0f, 120.0f);

        ball.bumperCooldown = 0.14f;
        bumperGlow_ = 1.0f;
        frameCounts_.bumperHits += 1;

        CollisionEvent ev;
        ev.pair = MaterialPair::BumperKick;
        ev.impactSpeed = kickSpeed;
        ev.x = bmp.x + nx * bmp.radius;
        ev.y = bmp.y + ny * bmp.radius;
        ev.z = ball.pos.z;
        ev.pitchSeed = clampf(0.5f + 0.35f * ny, 0.0f, 1.0f);
        emitEvent(ev);
    } else {
        // Cooldown passive rim deflection (prevents double-fire spam)
        const float vn = ball.vel.x * nx + ball.vel.y * ny;
        if (vn < 0.0f) {
            ball.vel.x -= 1.35f * vn * nx;
            ball.vel.y -= 1.35f * vn * ny;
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

        float hubMin = wm.hubRadius + R;
        float distSq = dx * dx + dy * dy;
        if (distSq < hubMin * hubMin && distSq > 1e-12f) {
            float dist = std::sqrt(distSq);
            Vec3 normal{dx / dist, dy / dist, 0.0f};
            ball.pos = ball.pos + normal * (hubMin - dist);
            applyImpulse(ball, normal, {wm.x + normal.x * wm.hubRadius, wm.y + normal.y * wm.hubRadius, ball.pos.z},
                         {0.0f, 0.0f, 0.0f}, 0.45f, 0.12f, MaterialPair::SteelWindmill, 0.4f);
        }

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

            Vec3 p0 = balls_[j].prevPos - balls_[i].prevPos;
            Vec3 dp = (balls_[j].pos - balls_[i].pos) - p0;
            float a = lengthSq(dp);
            float b = dot(p0, dp);
            float c = lengthSq(p0) - minDistSq;

            bool hit = false;
            float toi = 1.0f;
            if (c <= 0.0f) {
                // Already overlapping at substep start: resolve cleanly at current integrated positions
                // (NEVER rewind to prevPos with toi=0, which would freeze co-moving balls while gravity accumulates!)
                hit = true;
                toi = 1.0f;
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

            Vec3 posI = (toi >= 1.0f) ? balls_[i].pos : (balls_[i].prevPos + (balls_[i].pos - balls_[i].prevPos) * toi);
            Vec3 posJ = (toi >= 1.0f) ? balls_[j].pos : (balls_[j].prevPos + (balls_[j].pos - balls_[j].prevPos) * toi);
            Vec3 delta = posJ - posI;
            float distSq = lengthSq(delta);
            if (distSq < 1e-12f || (toi >= 1.0f && distSq >= minDistSq)) continue;

            float dist = std::sqrt(distSq);
            Vec3 normal = delta * (1.0f / dist);
            float overlap = std::max(0.0f, 0.5f * (minDist - dist));
            balls_[i].pos = posI - normal * overlap;
            balls_[j].pos = posJ + normal * overlap;

            resolveBoardAndGlass(balls_[i]);
            resolveBoardAndGlass(balls_[j]);
            if (!balls_[i].inKruun) resolveRails(balls_[i]);
            if (!balls_[j].inKruun) resolveRails(balls_[j]);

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

                if (toi < 0.999f) {
                    float remDt = dt * (1.0f - toi);
                    balls_[i].pos = balls_[i].pos + balls_[i].vel * remDt;
                    balls_[j].pos = balls_[j].pos + balls_[j].vel * remDt;
                    resolveBoardAndGlass(balls_[i]);
                    resolveBoardAndGlass(balls_[j]);
                    if (!balls_[i].inKruun) resolveRails(balls_[i]);
                    if (!balls_[j].inKruun) resolveRails(balls_[j]);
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
        if (ball.inKruun) continue;  // Kruun holes handled directly inside applyKruunPhysics()

        if (ball.age > 0.45f && ball.pos.x < -0.178f && ball.pos.y < 0.074f && ball.vel.y <= 0.15f) {
            ball.active = false;
            addCredits64(1);
            continue;
        }

        // Track normal-play Right-Shooting Highway descents on Digipachi modes (0, 2, 3, 4)
        // strictly inside the walled right corridor (above y = 0.154 inner wing bottom) so left-shot
        // Heso ricochets near the collector gutter never false-trigger left-shoot warnings.
        if (isDigipachiMode(boardMode_) && !ball.enteredRightHighway && ball.exitedLauncher &&
            ball.pos.x > 0.095f && ball.pos.y < 0.36f && ball.pos.y > 0.16f) {
            ball.enteredRightHighway = true;
            rightHighwayDrops_ += 1;
            frameCounts_.rightHighwayDrops += 1;
        }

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

        if (ball.pos.y < 0.028f || ball.age > 24.0f) {
            ball.active = false;
            outCount_ += 1;
            if (ball.age > 24.0f) timeoutCount_ += 1;
            continue;
        }

        for (const auto& pocket : board_.pockets) {
            if (pocket.kind == PocketKind::VZone) continue;

            // Station 1: Non-capturing Through-Gate sensor on Right-Shooting Highway
            // Triggers reliably on every descending ball even when Denchu is closed.
            if (pocket.kind == PocketKind::ThroughGate) {
                if (!ball.passedThroughGate && ball.vel.y <= 0.12f) {
                    float dx = std::abs(ball.pos.x - pocket.x);
                    bool crossed = (ball.prevPos.y >= pocket.entryPlaneY && ball.pos.y <= pocket.entryPlaneY);
                    bool insideSensor = (std::abs(ball.pos.y - pocket.y) <= pocket.captureRadius);
                    if (dx <= pocket.entryHalfWidth && (crossed || insideSensor)) {
                        ball.passedThroughGate = true;
                        throughHits_ += 1;
                        throughGlow_ = 1.0f;
                        frameCounts_.throughEntries += 1;

                        CollisionEvent ev;
                        ev.pair = MaterialPair::ThroughGateZip;
                        ev.impactSpeed = std::max(1.0f, length(ball.vel));
                        ev.x = pocket.x;
                        ev.y = pocket.y;
                        ev.z = ball.pos.z;
                        ev.pitchSeed = 0.78f;
                        emitEvent(ev);
                    }
                }
                continue;
            }

            if (pocket.kind == PocketKind::RightDenchu && !denchuOpen_) continue;
            if (pocket.kind == PocketKind::RightAttacker && !attackerOpen_) continue;

            float dx = std::abs(ball.pos.x - pocket.x);
            bool withinWidth = (dx <= pocket.entryHalfWidth);
            bool crossedTopPlane = (ball.prevPos.y >= pocket.entryPlaneY && ball.pos.y <= pocket.entryPlaneY && ball.vel.y <= 0.05f);
            bool insideCupDescending = (ball.pos.y <= pocket.entryPlaneY && ball.pos.y >= pocket.y - pocket.captureRadius &&
                                        ball.vel.y <= 0.15f &&
                                        (ball.pos.x - pocket.x) * (ball.pos.x - pocket.x) +
                                        (ball.pos.y - pocket.y) * (ball.pos.y - pocket.y) <= pocket.captureRadius * pocket.captureRadius);

            // For the Giant 58 mm Right Attacker flap, also catch balls sliding down-left along
            // the lower-right collector ramp directly across the open flap mouth
            bool insideWideAttackerMouth = (pocket.kind == PocketKind::RightAttacker &&
                                            withinWidth &&
                                            ball.pos.y <= pocket.entryPlaneY &&
                                            ball.pos.y >= pocket.y - 0.028f &&
                                            ball.vel.y <= 0.08f);

            if (withinWidth && (crossedTopPlane || insideCupDescending || insideWideAttackerMouth)) {
                ball.active = false;
                addCredits64(pocket.payoutBalls);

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
                        if (isHanemonoMode(boardMode_)) {
                            // 1-Chucker queues +1 mechanical wing open cycle (0.65 s)
                            wingCyclesRemaining_ = std::min(wingCyclesRemaining_ + 1, 18);
                        }
                        break;
                    case PocketKind::LeftSide:
                    case PocketKind::RightSide:
                        sideHits_ += 1;
                        frameCounts_.sideEntries += 1;
                        ev.pair = MaterialPair::PocketSide;
                        if (isHanemonoMode(boardMode_)) {
                            // 2-Chucker queues +2 mechanical wing open cycles (0.65 s each)
                            wingCyclesRemaining_ = std::min(wingCyclesRemaining_ + 2, 18);
                        }
                        break;
                    case PocketKind::RightDenchu:
                        denchuHits_ += 1;
                        denchuGlow_ = 1.0f;
                        frameCounts_.denchuEntries += 1;
                        ev.pair = MaterialPair::PocketHeso;
                        ev.pitchSeed = 0.85f;
                        break;
                    case PocketKind::RightAttacker:
                        attackerHits_ += 1;
                        attackerGlow_ = 1.0f;
                        frameCounts_.attackerEntries += 1;
                        ev.pair = MaterialPair::AttackerPayout;
                        ev.pitchSeed = -1.0f;  // Auto-climb pentatonic combo ladder in AudioEngine
                        break;
                    case PocketKind::Out:
                    case PocketKind::VZone:
                    case PocketKind::ThroughGate:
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

    // For a rigid sphere, the true normal passes through the sphere center (r x n == 0),
    // so normal approach speed MUST use ball.vel - surfaceVel (preventing flutter-perturbed
    // normals from converting spin into unbounded linear kinetic energy!).
    float vn = dot(ball.vel - surfaceVel, normal);
    if (vn >= 0.0f) return;

    float effectiveRestitution = (-vn > 0.12f) ? restitution : 0.0f;
    float jNormal = -(1.0f + effectiveRestitution) * vn * constants::kBallMass;
    ball.vel = ball.vel + normal * (jNormal / constants::kBallMass);

    Vec3 tangentVel = relVel - normal * dot(relVel, normal);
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
    int32_t inKruun = 0;
    for (const auto& b : balls_) {
        if (b.active) {
            ++active;
            if (b.inKruun) ++inKruun;
        }
    }
    snap.activeBalls = active;
    snap.kruunActiveBalls = inKruun;
    snap.hesoHits = hesoHits_;
    snap.vZoneHits = vZoneHits_;
    snap.sideHits = sideHits_;
    snap.outCount = outCount_;
    snap.timeoutCount = timeoutCount_;
    snap.kruunCount = kruunCount_;
    snap.throughHits = throughHits_;
    snap.denchuHits = denchuHits_;
    snap.attackerHits = attackerHits_;
    snap.rightHighwayDrops = rightHighwayDrops_;
    snap.handlePower = handlePower_;
    snap.lastLaunchSpeed = lastLaunchSpeed_;
    snap.gateAngle = board_.vGate.currentAngle;
    snap.leftWindmillAngle = board_.windmills.size() > 0 ? board_.windmills[0].angle : 0.0f;
    snap.rightWindmillAngle = board_.windmills.size() > 1 ? board_.windmills[1].angle : 0.0f;
    snap.thirdWindmillAngle = board_.windmills.size() > 2 ? board_.windmills[2].angle : 0.0f;
    snap.rouletteWheelAngle = rouletteWheelAngle_;
    snap.vZoneGlow = vZoneGlow_;
    snap.hesoGlow = hesoGlow_;
    snap.kruunGlow = kruunGlow_;
    snap.throughGlow = throughGlow_;
    snap.denchuGlow = denchuGlow_;
    snap.attackerGlow = attackerGlow_;
    snap.bumperGlow = bumperGlow_;
    snap.wingOpenAngle = wingOpenAngle_;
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
