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

    void step(float frameDeltaSeconds);
    void stepFixed(float dt);

    void setHandleState(float power, bool shooting);
    void setBoardMode(int32_t mode);
    int32_t boardMode() const { return boardMode_; }
    void setDenchuOpen(bool open);
    bool isDenchuOpen() const { return denchuOpen_; }
    void setAttackerOpen(bool open);
    bool isAttackerOpen() const { return attackerOpen_; }
    float wingOpenAngle() const { return wingOpenAngle_; }
    float rouletteWheelAngle() const { return rouletteWheelAngle_; }
    int32_t wingCyclesRemaining() const { return wingCyclesRemaining_; }
    bool fireBall(float powerOverride = -1.0f);
    int spawnBallAt(Vec3 pos, Vec3 vel, bool exitedLauncher = true);

    // Individual 0.1 mm nail tuning + group-level nail lab adjustments:
    // groupMode: 0 = Inochi gap (+mm widens), 1 = Michi slope (+mm lifts outer),
    //            2 = Yori inward (+mm tightens toward windmills), 3 = RightWarp (+mm opens right entry)
    bool adjustPinOffsetMm(size_t pinIndex, float dxMm, float dyMm);
    void setNailLabOffsetsMm(float inochiDeltaMm, float michiDeltaMm, float yoriDeltaMm, float rightWarpDeltaMm);
    void resetNailOffsets();

    void addCredits(int32_t delta);
    void addCredits64(int64_t delta);
    int64_t credits() const { return credits_; }
    void setAutoRefill(bool enabled);
    bool isAutoRefillEnabled() const { return autoRefill_; }
    void setEventCallback(EventCallback cb) { eventCallback_ = std::move(cb); }

    FrameEventCounts drainFrameCounts();
    void drainEvents(std::vector<CollisionEvent>& outEvents);

    const BoardLayout& board() const { return board_; }
    const std::vector<Ball>& balls() const { return balls_; }
    TelemetrySnapshot telemetry() const;

    int writeActiveBallTransforms(float* dst, int maxBalls) const;

private:
    void advanceBallWithCcd(Ball& ball, float dt);
    void integrateBallSubstep(Ball& ball, float dt);
    void applyCurvedStageAssist(Ball& ball, float dt);
    void updateHanemonoWings(float dt);
    void resolveHanemonoWings(Ball& ball);
    void checkHanemonoKruunEntry(Ball& ball, float dt);
    void checkMiniKruunEntry(Ball& ball, float dt);
    void applyKruunPhysics(Ball& ball, float dt);
    void applyMiniKruunPhysics(Ball& ball, float dt);
    void applyHanemonoKruunPhysics(Ball& ball, float dt);
    void applyHanemonoRoulettePhysics(Ball& ball, float dt);
    void applyTripleKruunTowerPhysics(Ball& ball, float dt);
    void resolveBoardAndGlass(Ball& ball);
    void resolveRails(Ball& ball);
    void resolvePins(Ball& ball);
    void resolveWindmills(Ball& ball);
    void resolveKickBumper(Ball& ball);
    void resolveOscillatingGate(Ball& ball);
    void resolveBallToBall(float dt);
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
    float sampleGaussian(float stddev);

    BoardLayout board_;
    std::vector<Ball> balls_;
    std::vector<CollisionEvent> pendingEvents_;
    FrameEventCounts frameCounts_{};
    EventCallback eventCallback_;

    std::mt19937_64 rng_;

    float accumulator_ = 0.0f;
    float launchCooldown_ = 0.0f;
    float handlePower_ = 0.50f;
    bool shooting_ = false;
    int32_t boardMode_ = kBoardModeDigipachi;  // 0=Digipachi, 1=Hanemono, 2=OceanWide, 3=CyberSlalom, 4=GoldMiniKruun, 5=HanemonoRoulette, 6=PinballChute, 7=TripleKruunTower
    bool denchuOpen_ = false;
    bool attackerOpen_ = false;
    float wingOpenAngle_ = 0.0f;
    float wingOpenTimer_ = 0.0f;
    float wingPauseTimer_ = 0.0f;
    float wingAngularVel_ = 0.0f;
    float wingPulsePhase_ = 0.0f;
    int32_t wingCyclesRemaining_ = 0;
    float rouletteWheelAngle_ = 0.0f;
    uint32_t nextBallId_ = 1;

    int64_t credits_ = 250;
    bool autoRefill_ = true;
    int32_t ballsFired_ = 0;
    int32_t hesoHits_ = 0;
    int32_t vZoneHits_ = 0;
    int32_t sideHits_ = 0;
    int32_t outCount_ = 0;
    int32_t timeoutCount_ = 0;
    int32_t kruunCount_ = 0;
    int32_t throughHits_ = 0;
    int32_t denchuHits_ = 0;
    int32_t attackerHits_ = 0;
    int32_t rightHighwayDrops_ = 0;
    float lastLaunchSpeed_ = 0.0f;
    float vZoneGlow_ = 0.0f;
    float hesoGlow_ = 0.0f;
    float kruunGlow_ = 0.0f;
    float throughGlow_ = 0.0f;
    float denchuGlow_ = 0.0f;
    float attackerGlow_ = 0.0f;
    float bumperGlow_ = 0.0f;
};

}  // namespace vzone
