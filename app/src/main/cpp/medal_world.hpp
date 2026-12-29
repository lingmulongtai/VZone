#pragma once

#include <array>
#include <cstdint>
#include <random>
#include <vector>

#include "physics_types.hpp"

namespace vzone {

namespace medal_constants {

constexpr int kMaxMedals = 360;
constexpr int kMaxAudioEvents = 128;

// Real-world Japanese arcade medal pusher geometry (SI meters, right-handed Y-up, +Z toward player)
constexpr float kGravityY = -9.80665f;
constexpr float kSubstepHz = 180.0f;
constexpr float kSubstepDt = 1.0f / kSubstepHz;
constexpr int kSolverIterations = 8;

// Cabinet playfield dimensions
constexpr float kCabinetHalfWidth = 0.215f;     // 430 mm playfield width
constexpr float kOuterWallHalfWidth = 0.238f;   // outer side-gutter enclosure
constexpr float kRearBackboardZ = -0.236f;      // rear backboard face
constexpr float kFrontGlassZ = 0.215f;          // front cabinet glass clearance

// Lower stationary brushed-stainless playfield deck
constexpr float kLowerDeckY = 0.0f;
constexpr float kLowerDeckHalfWidth = 0.205f;   // |x| > 0.205 drains into side gutters
constexpr float kLowerDeckMinZ = -0.140f;
constexpr float kPayoutLipZ = 0.168f;           // front stainless payout ledge lip
constexpr float kPayoutScoreY = -0.045f;        // drop threshold that awards payout credit
constexpr float kPayoutTrayFloorY = -0.112f;    // visible lower brushed-aluminum payout catch floor (1:1 with MedalMeshes)
constexpr float kPayoutDespawnY = -0.138f;      // hard lower despawn floor below cabinet

// Upper reciprocating brushed-stainless pusher table
constexpr float kUpperDeckY = 0.036f;           // 36 mm step above lower deck
constexpr float kUpperDeckHalfWidth = 0.208f;
constexpr float kUpperDeckMinZ = -0.240f;
constexpr float kPusherPeriodSec = 3.8f;
constexpr float kPusherRetractZ = -0.022f;
constexpr float kPusherHalfStroke = 0.034f;     // 68 mm total stroke: [-0.022, +0.046]

// Dual angled clear acrylic coin entry chutes (Left & Right)
constexpr Vec3 kLeftChuteStart{-0.195f, 0.165f, -0.040f};
constexpr Vec3 kLeftChuteEnd{-0.105f, 0.088f, -0.110f};
constexpr Vec3 kRightChuteStart{+0.195f, 0.165f, -0.040f};
constexpr Vec3 kRightChuteEnd{+0.105f, 0.088f, -0.110f};

// Upper backboard START checker gate & twin stainless hoppers
constexpr float kCheckerHalfWidth = 0.026f;
constexpr float kCheckerMinY = 0.102f;
constexpr float kCheckerMaxY = 0.132f;
constexpr float kCheckerMinZ = -0.220f;
constexpr float kCheckerMaxZ = -0.165f;
constexpr float kHopperX = 0.105f;
constexpr float kHopperY = 0.215f;
constexpr float kHopperZ = -0.155f;

// Rigid-body medal dimensions & masses
constexpr float kSilverRadius = 0.0122f;
constexpr float kSilverHalfThick = 0.00095f;
constexpr float kSilverMass = 0.0056f;

constexpr float kGoldRadius = 0.01245f;
constexpr float kGoldHalfThick = 0.00095f;
constexpr float kGoldMass = 0.0064f;

constexpr float kBlueRollRadius = 0.0132f;
constexpr float kBlueRollHalfLen = 0.0230f;
constexpr float kBlueRollMass = 0.125f;

constexpr float kRedRollRadius = 0.0136f;
constexpr float kRedRollHalfLen = 0.0240f;
constexpr float kRedRollMass = 0.140f;

constexpr int32_t kInitialCredits = 300;
constexpr int32_t kInitialJackpotPool = 300;
constexpr uint64_t kDefaultSeed = 0x565A4D4544414CULL;

}  // namespace medal_constants

enum class MedalKind : uint8_t {
    Silver1 = 0,
    Gold10 = 1,
    CandyRollBlue25 = 2,
    CandyRollRed50 = 3
};

inline constexpr int32_t medalValue(MedalKind kind) {
    switch (kind) {
        case MedalKind::Silver1:
            return 1;
        case MedalKind::Gold10:
            return 10;
        case MedalKind::CandyRollBlue25:
            return 25;
        case MedalKind::CandyRollRed50:
            return 50;
    }
    return 1;
}

inline constexpr bool isCandyRoll(MedalKind kind) {
    return kind == MedalKind::CandyRollBlue25 || kind == MedalKind::CandyRollRed50;
}

struct MedalAudioEvent {
    static constexpr uint8_t kCoinClink = 0;
    static constexpr uint8_t kStainlessClack = 1;
    static constexpr uint8_t kPayoutDrop = 2;
    static constexpr uint8_t kCheckerWin = 3;
    static constexpr uint8_t kJackpotFanfare = 4;

    float impactSpeed = 0.0f;
    float panX = 0.0f;
    uint8_t kind = kCoinClink;
};

struct MedalTelemetry {
    int64_t credits = medal_constants::kInitialCredits;
    int32_t activeBodies = 0;
    int32_t totalDropped = 0;
    int32_t totalPaidOut = 0;
    int32_t framePayoutMedals = 0;
    int32_t framePayoutCount = 0;
    int32_t frameCheckerHits = 0;
    int32_t jackpotPool = medal_constants::kInitialJackpotPool;
    float pusherZ = medal_constants::kPusherRetractZ;
    int32_t slotDigit0 = 7;
    int32_t slotDigit1 = 7;
    int32_t slotDigit2 = 7;
    int32_t slotPhase = 0;  // 0=IDLE, 1=SPINNING, 2=WIN, 3=JACKPOT
    float slotGlow = 0.0f;
    int32_t towerRemainingCount = 0;
};

struct MedalBody {
    Vec3 pos{};
    Vec3 vel{};
    Quat orient{};
    Vec3 angVel{};
    MedalKind kind = MedalKind::Silver1;
    uint8_t visualVariant = 0;  // 0..3 persistent per-coin mint design & circulation patina tier
    bool active = false;
    bool passedChecker = false;
    bool isTowerMember = false;
    bool paidOut = false;
    float age = 0.0f;
    float settleTimer = 0.0f;
    float postPayoutTimer = 0.0f;
    float prevY = 0.0f;
    float audioCooldown = 0.0f;
};

class MedalWorld {
public:
    static constexpr int MAX_MEDALS = medal_constants::kMaxMedals;
    static constexpr int kFloatsPerBody = 8;

    explicit MedalWorld(uint64_t seed = medal_constants::kDefaultSeed);

    void reset();
    void reset(uint64_t seed);

    void step(float dtSeconds);
    bool dropMedal(float aimNorm);
    void spawnTowerBonus();
    void triggerJackpotShower(int count = 55);
    void addCredits(int64_t delta);

    // Packs 8 floats per active body: [x, y, z, qx, qy, qz, qw, kindFloat]
    int readBodies(float* outBuffer, int maxBodies) const;
    int drainAudioEvents(MedalAudioEvent* out, int maxEvents);
    MedalTelemetry telemetry() const;

    // Inspection & deterministic test helpers
    int spawnBody(MedalKind kind, Vec3 pos, Vec3 vel, Quat orient = {0.0f, 0.0f, 0.0f, 1.0f}, bool isTower = false);
    const std::array<MedalBody, MAX_MEDALS>& bodies() const { return bodies_; }
    float pusherFrontZ() const { return pusherFrontZ_; }
    int32_t queuedSpins() const { return queuedSpins_; }
    int32_t pendingHopperCount() const {
        return pendingHopperSilver_ + pendingHopperGold_ + pendingHopperBlueRolls_ + pendingHopperRedRolls_;
    }

private:
    struct BodyProps {
        float radius;
        float halfExtent;  // halfThick for coins (along local +Y), halfLength for candy rolls (along local +X)
        float mass;
        float invMass;
        Vec3 invInertiaLocal;
        bool isRoll;
    };

    struct ContactConstraint {
        int bodyA = -1;
        int bodyB = -1;  // -1 = static or kinematic environment
        Vec3 point{};
        Vec3 normal{};   // points from B -> A (for static B, points out of surface toward A)
        Vec3 t1{};
        Vec3 t2{};
        Vec3 surfaceVel{};
        Vec3 rA{};
        Vec3 rB{};
        Vec3 invIA_rAxN{};
        Vec3 invIA_rAxT1{};
        Vec3 invIA_rAxT2{};
        Vec3 invIB_rBxN{};
        Vec3 invIB_rBxT1{};
        Vec3 invIB_rBxT2{};
        float pen = 0.0f;
        float specGap = 0.0f;  // >0 for speculative contact (blocks closing > specGap/dt without pushing)
        float restitution = 0.15f;
        float friction = 0.25f;
        float effMassN = 0.0f;
        float effMassT1 = 0.0f;
        float effMassT2 = 0.0f;
        float bias = 0.0f;
        float accumN = 0.0f;
        float accumT1 = 0.0f;
        float accumT2 = 0.0f;
        uint8_t audioKind = MedalAudioEvent::kStainlessClack;
        bool audioEligible = false;
    };

    struct BackboardPeg {
        float x;
        float y;
        float radius;
    };

    struct ChuteGeom {
        Vec3 start;
        Vec3 end;
        Vec3 dir;      // unit direction from start to end
        Vec3 side;     // unit lateral axis
        Vec3 normal;   // unit upward normal
        float length;
        float halfWidth;
    };

    static BodyProps bodyProps(MedalKind kind);
    static ChuteGeom buildChute(Vec3 start, Vec3 end, float halfWidth);

    void initStaticGeometry();
    void seedInitialField();
    void stepSubstep(float dt);
    void updatePusher(float dt);
    void updateSlotMachine(float dt);
    void updateHopperDispense(float dt);

    void buildSpatialGrid();
    void generateContacts();
    void generateEnvironmentContacts(int idx, const BodyProps& p);
    void generateChuteContacts(int idx, const BodyProps& p, const ChuteGeom& chute);
    void generateBackboardContacts(int idx, const BodyProps& p);
    void generatePairContacts(int idxA, int idxB);
    void generateCoinCoinContacts(int idxA, const BodyProps& pA, int idxB, const BodyProps& pB);
    void generateCoinRollContacts(int idxCoin, const BodyProps& pCoin, int idxRoll, const BodyProps& pRoll);
    void generateRollRollContacts(int idxA, const BodyProps& pA, int idxB, const BodyProps& pB);

    void addContact(
        int bodyA,
        int bodyB,
        Vec3 point,
        Vec3 normal,
        float pen,
        Vec3 surfaceVel,
        float restitution,
        float friction,
        uint8_t audioKind,
        float specGap = 0.0f
    );
    void solveContacts(float dt);
    void checkZonesAndPayouts(float dt);

    int allocateBodySlot();
    void emitAudio(uint8_t kind, float impactSpeed, float posX);
    float randUniform(float lo, float hi);
    int randInt(int lo, int hi);

    uint64_t initialSeed_ = medal_constants::kDefaultSeed;
    std::mt19937_64 rng_;

    std::array<MedalBody, MAX_MEDALS> bodies_{};
    std::vector<ContactConstraint> contacts_;
    std::vector<MedalAudioEvent> audioEvents_;

    // Intrusive spatial hash grid over playfield (X, Z) — cell size ~41 mm covers Candy Roll pairs in 3x3
    static constexpr int kGridCols = 12;
    static constexpr int kGridRows = 12;
    static constexpr int kGridCells = kGridCols * kGridRows;
    std::array<int, kGridCells> cellHead_{};
    std::array<int, MAX_MEDALS> nextInCell_{};

    ChuteGeom leftChute_{};
    ChuteGeom rightChute_{};
    std::array<BackboardPeg, 12> pegs_{};

    float accumulator_ = 0.0f;
    float pusherPhase_ = 0.0f;
    float pusherFrontZ_ = medal_constants::kPusherRetractZ;
    float pusherVelZ_ = 0.0f;

    // Arcade economy & telemetry
    int64_t credits_ = medal_constants::kInitialCredits;
    int32_t totalDropped_ = 0;
    int32_t totalPaidOut_ = 0;
    int32_t framePayoutMedals_ = 0;
    int32_t framePayoutCount_ = 0;
    int32_t frameCheckerHits_ = 0;
    int32_t jackpotPool_ = medal_constants::kInitialJackpotPool;

    // 3-Reel JACKPOT Slot state
    int32_t queuedSpins_ = 0;
    int32_t slotPhase_ = 0;       // 0=IDLE, 1=SPINNING, 2=WIN, 3=JACKPOT
    int32_t slotDigits_[3] = {7, 7, 7};
    int32_t slotTargetDigits_[3] = {7, 7, 7};
    int32_t slotTargetOutcome_ = 0;  // 0=miss, 1=even win, 2=odd big win, 3=777 jackpot
    float slotSpinTimer_ = 0.0f;
    float slotDisplayTimer_ = 0.0f;
    float slotGlow_ = 0.0f;

    // Twin upper stainless hopper dispense queue
    int32_t pendingHopperSilver_ = 0;
    int32_t pendingHopperGold_ = 0;
    int32_t pendingHopperBlueRolls_ = 0;
    int32_t pendingHopperRedRolls_ = 0;
    float hopperTimer_ = 0.0f;
    bool hopperSideToggle_ = false;
    uint32_t spawnSeq_ = 0;
};

}  // namespace vzone
