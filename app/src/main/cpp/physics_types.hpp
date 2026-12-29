#pragma once

#include <cmath>
#include <cstdint>

namespace vzone {

struct Vec2 {
    float x = 0.0f;
    float y = 0.0f;
};

struct Vec3 {
    float x = 0.0f;
    float y = 0.0f;
    float z = 0.0f;
};

struct Quat {
    float x = 0.0f;
    float y = 0.0f;
    float z = 0.0f;
    float w = 1.0f;
};

inline Vec3 operator+(const Vec3& a, const Vec3& b) { return {a.x + b.x, a.y + b.y, a.z + b.z}; }
inline Vec3 operator-(const Vec3& a, const Vec3& b) { return {a.x - b.x, a.y - b.y, a.z - b.z}; }
inline Vec3 operator*(const Vec3& a, float s) { return {a.x * s, a.y * s, a.z * s}; }
inline Vec3 operator*(float s, const Vec3& a) { return {a.x * s, a.y * s, a.z * s}; }
inline float dot(const Vec3& a, const Vec3& b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
inline Vec3 cross(const Vec3& a, const Vec3& b) {
    return {
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    };
}
inline float lengthSq(const Vec3& a) { return dot(a, a); }
inline float length(const Vec3& a) { return std::sqrt(lengthSq(a)); }

inline Quat normalize(const Quat& q) {
    float len = std::sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w);
    if (len < 1e-8f) return {0.0f, 0.0f, 0.0f, 1.0f};
    float inv = 1.0f / len;
    return {q.x * inv, q.y * inv, q.z * inv, q.w * inv};
}

// Physical constants (SI units: meters, kilograms, seconds)
namespace constants {
constexpr float kPi = 3.14159265358979323846f;
constexpr float kBallDiameter = 0.0110f;          // 11.0 mm real steel pachinko ball
constexpr float kBallRadius = 0.0055f;            // 5.5 mm
constexpr float kBallMass = 0.0055f;              // 5.5 g
constexpr float kBallInertia = 0.4f * kBallMass * kBallRadius * kBallRadius;

constexpr float kBoardTiltDeg = 4.5f;             // 4.5 deg backward tilt from vertical
constexpr float kBoardTiltRad = kBoardTiltDeg * kPi / 180.0f;
constexpr float kGravity = 9.80665f;
constexpr float kGravityY = -9.77644f;            // -g * cos(4.5 deg)
constexpr float kGravityZ = -0.76944f;            // -g * sin(4.5 deg)

constexpr float kBoardWidth = 0.420f;             // 420 mm
constexpr float kBoardHeight = 0.540f;            // 540 mm
constexpr float kBoardFaceZ = 0.0f;
constexpr float kFrontGlassZ = 0.0144f;           // 14.4 mm clearance from board face

constexpr float kPinShaftRadius = 0.00095f;       // 1.90 mm shaft diameter
constexpr float kPinHeadRadius = 0.00180f;        // 3.60 mm head diameter (1:1 with ProceduralMeshes.buildBrassPinMesh)
constexpr float kPinHeight = 0.0132f;             // 13.2 mm tall brass nail

constexpr float kSubstepHz = 480.0f;
constexpr float kSubstepDt = 1.0f / kSubstepHz;
constexpr float kMaxCcdStepDist = 0.0018f;        // ~0.33 * R -> prevents pin/rail tunneling

constexpr float kNominalLaunchInterval = 0.60f;   // ~100 balls/min
constexpr int kMaxActiveBalls = 64;
constexpr int kMaxCollisionEvents = 256;
}  // namespace constants

constexpr int32_t kBoardModeDigipachi = 0;         // Flagship Asymmetric Stage + Left Warp + 2 Windmills + Right Highway
constexpr int32_t kBoardModeHanemono = 1;          // Classic Hanemono 64 deg Wings + 88mm 3-Hole Kruun Physical V-Zone
constexpr int32_t kBoardModeOceanWide = 2;         // Wide Open Long Michi + Large Twin Windmills + High Warp + 2 Left Side Pockets
constexpr int32_t kBoardModeCyberSlalom = 3;       // Angled Cyber Slalom Bumper Bars + Central Diverter Spinner + Diamond Lattice
constexpr int32_t kBoardModeGoldMiniKruun = 4;     // Permanent 56mm Mini 3-Hole Kruun Saucer + Vertical Cascading Nail Towers
constexpr int32_t kBoardModeHanemonoRoulette = 5;  // Mechanical Wings + Oscillating V-Diverter Blade + Spinning 6-Pocket Roulette V-Wheel
constexpr int32_t kBoardModePinballChute = 6;      // Dual-Warp + Electromagnetic Turbo Pinball Bumper + Twin-Ramp W-Stage
constexpr int32_t kBoardModeTripleKruunTower = 7;  // Mechanical Tower Ippatsudai: Oscillating Gate Bridge + Upper & Lower 2-Tier 3-Hole Kruuns
constexpr int32_t kBoardModeCount = 8;

inline constexpr bool isDigipachiMode(int32_t mode) {
    return mode == kBoardModeDigipachi ||
           mode == kBoardModeOceanWide ||
           mode == kBoardModeCyberSlalom ||
           mode == kBoardModeGoldMiniKruun ||
           mode == kBoardModePinballChute;
}

inline constexpr bool isHanemonoMode(int32_t mode) {
    return mode == kBoardModeHanemono ||
           mode == kBoardModeHanemonoRoulette ||
           mode == kBoardModeTripleKruunTower;
}

enum class PinGroup : uint8_t {
    Bukkomi = 0,
    Michi = 1,
    Yori = 2,
    Inochi = 3,
    Ten = 4,
    RightRoute = 5,
    YakumonoGuard = 6,
    Scatter = 7
};

struct BrassPin {
    float x = 0.0f;
    float y = 0.0f;
    float baseX = 0.0f;
    float baseY = 0.0f;
    float shaftRadius = constants::kPinShaftRadius;
    float headRadius = constants::kPinHeadRadius;
    float tiltZ = 0.0f;
    PinGroup group = PinGroup::Scatter;
};

enum class RailKind : uint8_t {
    OuterSteel = 0,
    InnerSteel = 1,
    YakumonoAcrylic = 2,
    GutterWall = 3,
    OneWayFlap = 4
};

struct RailSegment {
    float ax = 0.0f;
    float ay = 0.0f;
    float bx = 0.0f;
    float by = 0.0f;
    float halfThickness = 0.0016f;
    float restitution = 0.45f;
    float friction = 0.14f;
    RailKind kind = RailKind::OuterSteel;
    float blockNormalX = 0.0f;
    float blockNormalY = 0.0f;
};

struct Windmill {
    float x = 0.0f;
    float y = 0.0f;
    float radius = 0.0145f;       // 29 mm diameter
    float hubRadius = 0.0032f;
    float bladeHalfWidth = 0.0014f;
    int bladeCount = 6;
    float angle = 0.0f;
    float angularVel = 0.0f;
    float inertia = 1.6e-6f;
    float damping = 3.8f;
};

struct OscillatingGate {
    float pivotX = 0.0f;
    float pivotY = 0.0f;
    float armLength = 0.022f;
    float halfThickness = 0.0020f;
    float phase = 0.0f;
    float angularFreq = 2.2f;
    float maxAngle = 0.72f;
    float currentAngle = 0.0f;
};

struct KickBumper {
    float x = 0.0f;
    float y = 0.0f;
    float radius = 0.0125f;
    float kickSpeed = 1.48f;
    bool enabled = false;
};

// 3-Hole Parabolic Kruun Saucer (クルーン) inside central Yakumono
struct KruunDish {
    float centerX = 0.0f;
    float centerY = 0.304f;
    float dishRadius = 0.044f;    // 88 mm outer saucer radius
    float centerBossRadius = 0.0055f;

    // 3 drop holes on the same ~31.5-32.0 mm orbital ring -> true 1-in-3 Kruun roulette!
    Vec2 vHole{0.0f, 0.270f};
    float vHoleRadius = 0.0086f;

    Vec2 leftDrainHole{-0.025f, 0.285f};
    Vec2 rightDrainHole{+0.025f, 0.285f};
    float drainHoleRadius = 0.0078f;

    // Stage ejection targets directly above the 命釘 / ヘソ!
    Vec2 leftStageExit{-0.022f, 0.220f};
    Vec2 rightStageExit{+0.022f, 0.220f};
};

enum class PocketKind : uint8_t {
    Heso = 0,
    VZone = 1,
    LeftSide = 2,
    RightSide = 3,
    Out = 4,
    RightAttacker = 5,
    ThroughGate = 6,
    RightDenchu = 7
};

struct Pocket {
    float x = 0.0f;
    float y = 0.0f;
    float captureRadius = 0.0085f;
    float entryHalfWidth = 0.0095f;
    float entryPlaneY = 0.0f;
    int payoutBalls = 0;
    PocketKind kind = PocketKind::Out;
};

struct Ball {
    bool active = false;
    uint32_t id = 0;
    Vec3 pos{};
    Vec3 prevPos{};
    Vec3 vel{};
    Vec3 angVel{};
    Quat orient{};
    float age = 0.0f;
    float restTimer = 0.0f;
    bool exitedLauncher = false;
    bool passedThroughGate = false;
    bool enteredRightHighway = false;
    bool inKruun = false;
    int8_t kruunTier = 0;         // 0 = primary/lower Kruun, 1 = Mode 7 Upper Tier Kruun
    float kruunTime = 0.0f;
    float kruunExitCooldown = 0.0f;
    float bumperCooldown = 0.0f;
    int8_t firstPinGroup = -1;
};

enum class MaterialPair : uint8_t {
    SteelBrassPin = 0,
    SteelSteelBall = 1,
    SteelGlass = 2,
    SteelRail = 3,
    SteelAcrylic = 4,
    SteelWindmill = 5,
    SolenoidLaunch = 6,
    PocketHeso = 7,
    PocketVZone = 8,
    PocketSide = 9,
    PocketOut = 10,
    SakiBareAlert = 11,
    FeverFanfare = 12,
    KruunEnter = 13,
    KruunStageDrop = 14,
    ReachTick = 15,
    NailHammerTap = 16,
    GimmickCrash = 17,
    GlassShatter = 18,
    PushSlam = 19,
    AttackerPayout = 20,
    BlackoutPuchun = 21,
    RainbowUpgrade = 22,
    ShutterSlam = 23,
    PushMashTick = 24,
    ThroughGateZip = 25,
    LeftShootWarning = 26,
    BillAcceptWhir = 27,
    IcCardSlide = 28,
    BallTrayDispense = 29,
    StaffCallChime = 30,
    ReserveUpgrade = 31,
    ZenkaitenFanfare = 32,
    StepUpChime = 33,
    BumperKick = 34,
    TelemetryNodePing = 35,
    TelemetryDoublingPulse = 36,
    TelemetryStaticBurst = 37,
    TelemetryConduitWhoosh = 38,
    TelemetryRushSlam = 39,
    TelemetryBridgeSync = 40
};

inline bool isSignatureFxPair(MaterialPair pair) {
    return pair == MaterialPair::PocketVZone ||
           pair == MaterialPair::SakiBareAlert ||
           pair == MaterialPair::FeverFanfare ||
           pair == MaterialPair::GimmickCrash ||
           pair == MaterialPair::GlassShatter ||
           pair == MaterialPair::PushSlam ||
           pair == MaterialPair::BlackoutPuchun ||
           pair == MaterialPair::RainbowUpgrade ||
           pair == MaterialPair::ShutterSlam ||
           pair == MaterialPair::LeftShootWarning ||
           pair == MaterialPair::ReserveUpgrade ||
           pair == MaterialPair::ZenkaitenFanfare ||
           pair == MaterialPair::TelemetryDoublingPulse ||
           pair == MaterialPair::TelemetryStaticBurst ||
           pair == MaterialPair::TelemetryConduitWhoosh ||
           pair == MaterialPair::TelemetryRushSlam;
}

inline bool isPriorityAudioPair(MaterialPair pair) {
    return isSignatureFxPair(pair) ||
           pair == MaterialPair::SolenoidLaunch ||
           pair == MaterialPair::PocketHeso ||
           pair == MaterialPair::PocketSide ||
           pair == MaterialPair::KruunEnter ||
           pair == MaterialPair::KruunStageDrop ||
           pair == MaterialPair::ReachTick ||
           pair == MaterialPair::NailHammerTap ||
           pair == MaterialPair::AttackerPayout ||
           pair == MaterialPair::PushMashTick ||
           pair == MaterialPair::ThroughGateZip ||
           pair == MaterialPair::BillAcceptWhir ||
           pair == MaterialPair::IcCardSlide ||
           pair == MaterialPair::BallTrayDispense ||
           pair == MaterialPair::StaffCallChime ||
           pair == MaterialPair::StepUpChime ||
           pair == MaterialPair::BumperKick ||
           pair == MaterialPair::TelemetryNodePing ||
           pair == MaterialPair::TelemetryBridgeSync;
}

struct CollisionEvent {
    MaterialPair pair = MaterialPair::SteelBrassPin;
    float impactSpeed = 0.0f;
    float x = 0.0f;
    float y = 0.0f;
    float z = 0.0f;
    float pitchSeed = 0.0f;
};

struct FrameEventCounts {
    int32_t launches = 0;
    int32_t hesoEntries = 0;
    int32_t vZoneEntries = 0;
    int32_t sideEntries = 0;
    int32_t kruunEntries = 0;
    int32_t kruunStageDrops = 0;
    int32_t upperKruunDrops = 0;
    int32_t bumperHits = 0;
    int32_t throughEntries = 0;
    int32_t denchuEntries = 0;
    int32_t attackerEntries = 0;
    int32_t rightHighwayDrops = 0;
    float maxPinImpact = 0.0f;
    float maxPinImpactX = 0.0f;
    float maxPinImpactY = 0.0f;
    float maxKruunOrbitalSpeed = 0.0f;
};

struct TelemetrySnapshot {
    int64_t credits = 250;
    int32_t ballsFired = 0;
    int32_t activeBalls = 0;
    int32_t hesoHits = 0;
    int32_t vZoneHits = 0;
    int32_t sideHits = 0;
    int32_t outCount = 0;
    int32_t timeoutCount = 0;
    int32_t kruunCount = 0;
    int32_t kruunActiveBalls = 0;
    int32_t throughHits = 0;
    int32_t denchuHits = 0;
    int32_t attackerHits = 0;
    int32_t rightHighwayDrops = 0;
    float handlePower = 0.0f;
    float lastLaunchSpeed = 0.0f;
    float gateAngle = 0.0f;
    float leftWindmillAngle = 0.0f;
    float rightWindmillAngle = 0.0f;
    float vZoneGlow = 0.0f;
    float hesoGlow = 0.0f;
    float kruunGlow = 0.0f;
    float throughGlow = 0.0f;
    float denchuGlow = 0.0f;
    float attackerGlow = 0.0f;
    float wingOpenAngle = 0.0f;
    float thirdWindmillAngle = 0.0f;
    float rouletteWheelAngle = 0.0f;
    float bumperGlow = 0.0f;
};

}  // namespace vzone
