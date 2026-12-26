#pragma once

#include <cstdint>
#include <functional>
#include <random>
#include <vector>
#include "board_layout.hpp"
#include "physics_types.hpp"

namespace vzone {

class PhysicsWorld {
public:
    using EventCallback = std::function<void(const CollisionEvent&)>;

    explicit PhysicsWorld(uint64_t seed = 0x565A4F4E45ULL);

    void reset(uint64_t seed = 0x565A4F4E45ULL);

    // Advances the simulation by real elapsed frame seconds using fixed 480 Hz substeps.
    void step(float frameDeltaSeconds);

    // Runs a single deterministic 480 Hz substep (also useful for unit testing).
    void stepFixed(float dt);

    // Handle control: power in [0.0, 1.0], shooting flag turns solenoid on/off.
    void setHandleState(float power, bool shooting);

    // Immediate single-ball launch (respects handlePower or explicit power).
    bool fireBall(float powerOverride = -1.0f);

    // Spawns a ball at an arbitrary position/velocity (for deterministic physics tests & sandbox).
    int spawnBallAt(Vec3 pos, Vec3 vel, bool exitedLauncher = true);

    // Tunable nail adjustment at 0.1 mm precision.
    bool adjustPinOffsetMm(size_t pinIndex, float dxMm, float dyMm);

    void addCredits(int32_t delta);

    void setEventCallback(EventCallback cb) { eventCallback_ = std::move(cb); }

    // Drain collision events recorded since last call (thread-safe snapshot for Kotlin/audio).
    void drainEvents(std::vector<CollisionEvent>& outEvents);

    const BoardLayout& board() const { return board_; }
    const std::vector<Ball>& balls() const { return balls_; }
    TelemetrySnapshot telemetry() const;

    // Writes active ball transforms [x, y, z, qx, qy, qz, qw] (7 floats per ball) into dst.
    // Returns number of active balls written.
    int writeActiveBallTransforms(float* dst, int maxBalls) const;

private:
    void advanceBallWithCcd(Ball& ball, float dt);
    void integrateBallSubstep(Ball& ball, float dt);
    void resolveBoardAndGlass(Ball& ball);
    void resolveRails(Ball& ball);
    void resolvePins(Ball& ball);
    void resolveWindmills(Ball& ball, float dt);
    void resolveOscillatingGate(Ball& ball);
    void resolveBallToBall();
    void checkPockets();

    void applyImpulse(
        Ball& ball,
        const Vec3& normal,
        const Vec3& contactPoint,
        const Vec3& surfaceVel,
        float restitution,
        float friction,
        MaterialPair pair,
        float pitchSeed
    );

    void emitEvent(const CollisionEvent& ev);

    BoardLayout board_;
    std::vector<Ball> balls_;
    std::vector<CollisionEvent> pendingEvents_;
    EventCallback eventCallback_;

    std::mt19937_64 rng_;
    std::normal_distribution<float> speedJitterDist_{0.0f, 0.014f};   // ~1.4% spring variance
    std::normal_distribution<float> cadenceJitterDist_{0.0f, 0.012f}; // ~12ms solenoid variance

    float accumulator_ = 0.0f;
    float launchCooldown_ = 0.0f;
    float handlePower_ = 0.52f;
    bool shooting_ = false;
    uint32_t nextBallId_ = 1;

    int32_t credits_ = 250;
    int32_t ballsFired_ = 0;
    int32_t hesoHits_ = 0;
    int32_t vZoneHits_ = 0;
    int32_t sideHits_ = 0;
    int32_t outCount_ = 0;
    float lastLaunchSpeed_ = 0.0f;
    float vZoneGlow_ = 0.0f;
    float hesoGlow_ = 0.0f;
};

}  // namespace vzone
