#include "medal_world.hpp"

#include <algorithm>
#include <cmath>
#include <limits>

namespace vzone {

namespace {

using namespace medal_constants;

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline Vec3 safeNormalize(const Vec3& v, const Vec3& fallback) {
    float lenSq = lengthSq(v);
    if (lenSq < 1e-12f) return fallback;
    float invLen = 1.0f / std::sqrt(lenSq);
    return v * invLen;
}

inline Vec3 rotateVec(const Quat& q, const Vec3& v) {
    Vec3 u{q.x, q.y, q.z};
    Vec3 t = cross(u, v) * 2.0f;
    return v + t * q.w + cross(u, t);
}

inline Quat quatMul(const Quat& a, const Quat& b) {
    return {
        a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
        a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
        a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
        a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z
    };
}

inline Quat quatFromAxisAngle(const Vec3& axis, float rad) {
    Vec3 n = safeNormalize(axis, {0.0f, 1.0f, 0.0f});
    float half = 0.5f * rad;
    float s = std::sin(half);
    return normalize({n.x * s, n.y * s, n.z * s, std::cos(half)});
}

inline Quat quatFromTwoVectors(const Vec3& from, const Vec3& to) {
    Vec3 a = safeNormalize(from, {0.0f, 1.0f, 0.0f});
    Vec3 b = safeNormalize(to, {0.0f, 1.0f, 0.0f});
    float c = dot(a, b);
    if (c < -0.9999f) {
        Vec3 ortho = std::abs(a.x) < 0.8f ? Vec3{1.0f, 0.0f, 0.0f} : Vec3{0.0f, 0.0f, 1.0f};
        Vec3 axis = safeNormalize(cross(a, ortho), {1.0f, 0.0f, 0.0f});
        return {axis.x, axis.y, axis.z, 0.0f};
    }
    Vec3 cr = cross(a, b);
    return normalize({cr.x, cr.y, cr.z, 1.0f + c});
}

inline void buildOrthonormalBasis(const Vec3& n, Vec3& t1, Vec3& t2) {
    Vec3 ref = (std::abs(n.y) < 0.9f) ? Vec3{0.0f, 1.0f, 0.0f} : Vec3{1.0f, 0.0f, 0.0f};
    t1 = safeNormalize(cross(n, ref), {1.0f, 0.0f, 0.0f});
    t2 = cross(n, t1);
}

// Analytic closest points between two line segments [p1, q1] and [p2, q2]
inline void closestPointsSegments(
    const Vec3& p1, const Vec3& q1,
    const Vec3& p2, const Vec3& q2,
    Vec3& outC1, Vec3& outC2
) {
    Vec3 d1 = q1 - p1;
    Vec3 d2 = q2 - p2;
    Vec3 r = p1 - p2;
    float a = dot(d1, d1);
    float e = dot(d2, d2);
    float f = dot(d2, r);
    float s = 0.0f;
    float t = 0.0f;

    if (a <= 1e-10f && e <= 1e-10f) {
        outC1 = p1;
        outC2 = p2;
        return;
    }
    if (a <= 1e-10f) {
        s = 0.0f;
        t = clampf(f / e, 0.0f, 1.0f);
    } else {
        float c = dot(d1, r);
        if (e <= 1e-10f) {
            t = 0.0f;
            s = clampf(-c / a, 0.0f, 1.0f);
        } else {
            float b = dot(d1, d2);
            float denom = a * e - b * b;
            if (denom > 1e-10f) {
                s = clampf((b * f - c * e) / denom, 0.0f, 1.0f);
            } else {
                s = 0.0f;
            }
            t = (b * s + f) / e;
            if (t < 0.0f) {
                t = 0.0f;
                s = clampf(-c / a, 0.0f, 1.0f);
            } else if (t > 1.0f) {
                t = 1.0f;
                s = clampf((b - c) / a, 0.0f, 1.0f);
            }
        }
    }
    outC1 = p1 + d1 * s;
    outC2 = p2 + d2 * t;
}

inline Vec3 closestPointOnSegment(const Vec3& a, const Vec3& b, const Vec3& p) {
    Vec3 ab = b - a;
    float lenSq = dot(ab, ab);
    if (lenSq <= 1e-10f) return a;
    float t = clampf(dot(p - a, ab) / lenSq, 0.0f, 1.0f);
    return a + ab * t;
}

// Compute 4 perimeter rim sample points + optional down-face direction for a flat coin
inline int buildCoinDeckSamples(
    const MedalBody& body,
    float radius,
    float halfThick,
    Vec3 outPts[6]
) {
    Vec3 n = rotateVec(body.orient, {0.0f, 1.0f, 0.0f});
    float absNy = std::abs(n.y);
    Vec3 downFace = (n.y >= 0.0f) ? (n * -1.0f) : n;

    // Align primary tangent u1 with steepest descent when tilted, or world +Z when flat
    Vec3 downProj = Vec3{0.0f, -1.0f, 0.0f} - n * (-n.y);
    Vec3 u1;
    if (lengthSq(downProj) > 1e-4f) {
        u1 = safeNormalize(downProj, {0.0f, 0.0f, 1.0f});
    } else {
        Vec3 zProj = Vec3{0.0f, 0.0f, 1.0f} - n * n.z;
        u1 = safeNormalize(zProj, {0.0f, 0.0f, 1.0f});
    }
    Vec3 u2 = safeNormalize(cross(n, u1), {1.0f, 0.0f, 0.0f});

    if (absNy < 0.25f) {
        // Standing / rolling near vertical: sample both bevel edges at the bottom rim + side points
        Vec3 bottomCenter = body.pos + u1 * radius;
        outPts[0] = bottomCenter + n * halfThick;
        outPts[1] = bottomCenter - n * halfThick;
        outPts[2] = body.pos + u2 * radius + downFace * halfThick;
        outPts[3] = body.pos - u2 * radius + downFace * halfThick;
        return 4;
    }

    // Flat or tilted coin: 4 perimeter points on the bottom face
    Vec3 faceOffset = downFace * halfThick;
    outPts[0] = body.pos + u1 * radius + faceOffset;
    outPts[1] = body.pos - u1 * radius + faceOffset;
    outPts[2] = body.pos + u2 * radius + faceOffset;
    outPts[3] = body.pos - u2 * radius + faceOffset;
    return 4;
}

// Compute lip-edge support point on a flat coin's bottom face when straddling a straight lip line
inline bool computeCoinLipPointZ(
    const MedalBody& body,
    float radius,
    float halfThick,
    float lipZ,
    Vec3& outPt
) {
    Vec3 n = rotateVec(body.orient, {0.0f, 1.0f, 0.0f});
    if (std::abs(n.y) < 0.35f) return false;
    float dz = lipZ - body.pos.z;
    if (std::abs(dz) >= radius * 0.98f) return false;

    Vec3 downFace = (n.y >= 0.0f) ? (n * -1.0f) : n;
    // Point on bottom face with z = lipZ, x = body.pos.x
    // Solve dot(p - (pos + downFace * halfThick), n) = 0 for p.y
    Vec3 faceCenter = body.pos + downFace * halfThick;
    float nySafe = (n.y >= 0.0f) ? std::max(n.y, 0.35f) : std::min(n.y, -0.35f);
    float dy = -(n.z * (lipZ - faceCenter.z)) / nySafe;
    outPt = {faceCenter.x, faceCenter.y + dy, lipZ};
    return true;
}

inline bool computeCoinLipPointX(
    const MedalBody& body,
    float radius,
    float halfThick,
    float lipX,
    Vec3& outPt
) {
    Vec3 n = rotateVec(body.orient, {0.0f, 1.0f, 0.0f});
    if (std::abs(n.y) < 0.35f) return false;
    float dx = lipX - body.pos.x;
    if (std::abs(dx) >= radius * 0.98f) return false;

    Vec3 downFace = (n.y >= 0.0f) ? (n * -1.0f) : n;
    Vec3 faceCenter = body.pos + downFace * halfThick;
    float nySafe = (n.y >= 0.0f) ? std::max(n.y, 0.35f) : std::min(n.y, -0.35f);
    float dy = -(n.x * (lipX - faceCenter.x)) / nySafe;
    outPt = {lipX, faceCenter.y + dy, faceCenter.z};
    return true;
}

}  // namespace

MedalWorld::BodyProps MedalWorld::bodyProps(MedalKind kind) {
    BodyProps p{};
    switch (kind) {
        case MedalKind::Silver1: {
            p.radius = kSilverRadius;
            p.halfExtent = kSilverHalfThick;
            p.mass = kSilverMass;
            p.isRoll = false;
            break;
        }
        case MedalKind::Gold10: {
            p.radius = kGoldRadius;
            p.halfExtent = kGoldHalfThick;
            p.mass = kGoldMass;
            p.isRoll = false;
            break;
        }
        case MedalKind::CandyRollBlue25: {
            p.radius = kBlueRollRadius;
            p.halfExtent = kBlueRollHalfLen;
            p.mass = kBlueRollMass;
            p.isRoll = true;
            break;
        }
        case MedalKind::CandyRollRed50: {
            p.radius = kRedRollRadius;
            p.halfExtent = kRedRollHalfLen;
            p.mass = kRedRollMass;
            p.isRoll = true;
            break;
        }
    }
    p.invMass = 1.0f / p.mass;
    float r2 = p.radius * p.radius;
    float len = 2.0f * p.halfExtent;
    float l2 = len * len;
    if (!p.isRoll) {
        // Flat cylinder along local +Y
        float iAxis = 0.5f * p.mass * r2;
        float iTilt = p.mass * (0.25f * r2 + l2 / 12.0f);
        p.invInertiaLocal = {1.0f / iTilt, 1.0f / iAxis, 1.0f / iTilt};
    } else {
        // Horizontal cylinder along local +X
        float iAxis = 0.5f * p.mass * r2;
        float iTilt = p.mass * (0.25f * r2 + l2 / 12.0f);
        p.invInertiaLocal = {1.0f / iAxis, 1.0f / iTilt, 1.0f / iTilt};
    }
    return p;
}

MedalWorld::ChuteGeom MedalWorld::buildChute(Vec3 start, Vec3 end, float halfWidth) {
    ChuteGeom g{};
    g.start = start;
    g.end = end;
    Vec3 diff = end - start;
    g.length = length(diff);
    g.dir = safeNormalize(diff, {0.0f, -1.0f, 0.0f});
    g.side = safeNormalize(cross(g.dir, {0.0f, 1.0f, 0.0f}), {0.0f, 0.0f, 1.0f});
    g.normal = safeNormalize(cross(g.side, g.dir), {0.0f, 1.0f, 0.0f});
    if (g.normal.y < 0.0f) {
        g.normal = g.normal * -1.0f;
        g.side = g.side * -1.0f;
    }
    g.halfWidth = halfWidth;
    return g;
}

MedalWorld::MedalWorld(uint64_t seed)
    : initialSeed_(seed), rng_(seed) {
    contacts_.reserve(4096);
    audioEvents_.reserve(kMaxAudioEvents);
    initStaticGeometry();
    reset();
}

void MedalWorld::initStaticGeometry() {
    leftChute_ = buildChute(kLeftChuteStart, kLeftChuteEnd, 0.017f);
    rightChute_ = buildChute(kRightChuteStart, kRightChuteEnd, 0.017f);

    // Symmetric brass guide pegs flanking the upper backboard and START checker gate
    pegs_ = {{
        {-0.095f, 0.194f, 0.0032f},
        {-0.048f, 0.190f, 0.0032f},
        {+0.048f, 0.190f, 0.0032f},
        {+0.095f, 0.194f, 0.0032f},

        {-0.072f, 0.160f, 0.0032f},
        {-0.034f, 0.156f, 0.0032f},
        {+0.034f, 0.156f, 0.0032f},
        {+0.072f, 0.160f, 0.0032f},

        {-0.096f, 0.124f, 0.0032f},
        {-0.056f, 0.122f, 0.0032f},
        {+0.056f, 0.122f, 0.0032f},
        {+0.096f, 0.124f, 0.0032f},
    }};
}

void MedalWorld::reset() {
    rng_.seed(initialSeed_);
    for (auto& b : bodies_) {
        b = MedalBody{};
    }
    contacts_.clear();
    audioEvents_.clear();

    accumulator_ = 0.0f;
    // Start retracted so idle tower sits untouched while upper carpet rides forward smoothly
    pusherPhase_ = -0.5f * constants::kPi;
    pusherFrontZ_ = kPusherRetractZ + kPusherHalfStroke * (1.0f + std::sin(pusherPhase_));
    pusherVelZ_ = 0.0f;

    credits_ = kInitialCredits;
    totalDropped_ = 0;
    totalPaidOut_ = 0;
    framePayoutMedals_ = 0;
    framePayoutCount_ = 0;
    frameCheckerHits_ = 0;
    jackpotPool_ = kInitialJackpotPool;

    queuedSpins_ = 0;
    slotPhase_ = 0;
    slotDigits_[0] = 7;
    slotDigits_[1] = 7;
    slotDigits_[2] = 7;
    slotTargetDigits_[0] = 7;
    slotTargetDigits_[1] = 7;
    slotTargetDigits_[2] = 7;
    slotTargetOutcome_ = 0;
    slotSpinTimer_ = 0.0f;
    slotDisplayTimer_ = 0.0f;
    slotGlow_ = 0.0f;

    pendingHopperSilver_ = 0;
    pendingHopperGold_ = 0;
    pendingHopperBlueRolls_ = 0;
    pendingHopperRedRolls_ = 0;
    hopperTimer_ = 0.0f;
    hopperSideToggle_ = false;
    spawnSeq_ = 0;

    seedInitialField();
}

void MedalWorld::reset(uint64_t seed) {
    initialSeed_ = seed;
    reset();
}

void MedalWorld::seedInitialField() {
    const float sH = kSilverHalfThick;
    const float gH = kGoldHalfThick;

    // 50/50 obverse/reverse coin orientation so both stamped faces (star wreath & V-crest) appear naturally!
    auto flatCoinOrient = [this](float maxTiltRad = 0.0f) -> Quat {
        Quat yaw = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, randUniform(0.0f, 2.0f * constants::kPi));
        Quat q = yaw;
        if (randInt(0, 1) == 1) {
            Quat flip = quatFromAxisAngle({1.0f, 0.0f, 0.0f}, constants::kPi);
            q = normalize(quatMul(q, flip));
        }
        if (maxTiltRad > 0.0f) {
            Quat tilt = quatFromAxisAngle({randUniform(-1.0f, 1.0f), 0.0f, randUniform(-1.0f, 1.0f)},
                                          randUniform(-maxTiltRad, maxTiltRad));
            q = normalize(quatMul(tilt, q));
        }
        return q;
    };

    // -------------------------------------------------------------------------
    // 1. Upper Pusher Deck (~90 Silver1 + 4 Gold10 = 94 dense organic shingled medals!)
    //    Dense staggered 2-layer carpet resting cleanly behind retracted pusher nose (-0.022)
    //    with natural irregular jitter & overlapping rims (eliminates synthetic polka-dot rows!)
    // -------------------------------------------------------------------------
    const int upperRows = 5;
    const float upperZStart = -0.136f;
    const float upperZStep = 0.0262f;
    int upperCount = 0;
    for (int row = 0; row < upperRows; ++row) {
        float z = upperZStart + static_cast<float>(row) * upperZStep;
        int cols = (row % 2 == 0) ? 15 : 14;
        float xStep = 0.0256f;
        float xSpan = static_cast<float>(cols - 1) * xStep;
        for (int col = 0; col < cols; ++col) {
            if (upperCount >= 72) break;
            float x = -0.5f * xSpan + static_cast<float>(col) * xStep + randUniform(-0.0020f, 0.0020f);
            float zJit = clampf(z + randUniform(-0.0018f, 0.0018f), -0.144f, -0.029f);
            x = clampf(x, -0.190f, +0.190f);
            spawnBody(MedalKind::Silver1, {x, kUpperDeckY + sH + 0.0001f, zJit}, {}, flatCoinOrient(0.0f), false);
            ++upperCount;
        }
    }
    // 22 organic overlapping layer-2 shingled coins (18 Silver1 + 4 Gold10) covering seams on upper deck
    struct ShingleSpot {
        float x;
        float z;
        MedalKind kind;
    };
    const ShingleSpot upperTopSpots[22] = {
        {-0.162f, -0.102f, MedalKind::Silver1},
        {-0.124f, -0.098f, MedalKind::Silver1},
        {-0.086f, -0.102f, MedalKind::Silver1},
        {-0.046f, -0.096f, MedalKind::Silver1},
        {-0.004f, -0.100f, MedalKind::Gold10},
        {+0.042f, -0.098f, MedalKind::Silver1},
        {+0.082f, -0.102f, MedalKind::Silver1},
        {+0.124f, -0.096f, MedalKind::Silver1},
        {+0.162f, -0.100f, MedalKind::Silver1},
        {-0.148f, -0.068f, MedalKind::Silver1},
        {-0.104f, -0.072f, MedalKind::Silver1},
        {-0.066f, -0.068f, MedalKind::Gold10},
        {-0.024f, -0.070f, MedalKind::Silver1},
        {+0.022f, -0.068f, MedalKind::Silver1},
        {+0.066f, -0.068f, MedalKind::Gold10},
        {+0.108f, -0.072f, MedalKind::Silver1},
        {+0.150f, -0.066f, MedalKind::Silver1},
        {-0.118f, -0.038f, MedalKind::Silver1},
        {-0.052f, -0.036f, MedalKind::Silver1},
        {+0.002f, -0.036f, MedalKind::Silver1},
        {+0.056f, -0.038f, MedalKind::Gold10},
        {+0.120f, -0.036f, MedalKind::Silver1},
    };
    for (const auto& sp : upperTopSpots) {
        float h = (sp.kind == MedalKind::Gold10) ? gH : sH;
        float jx = sp.x + randUniform(-0.0045f, 0.0045f);
        float jz = sp.z + randUniform(-0.0040f, 0.0040f);
        spawnBody(sp.kind, {jx, kUpperDeckY + 2.0f * sH + h + 0.0003f, jz}, {}, flatCoinOrient(0.06f), false);
    }

    // -------------------------------------------------------------------------
    // 2. Center-Front Iconic Brick-Bonded (互い違い) Hollow 6-Column Circular Medal Tower
    //    (14 interlocked layers × 6 = 84 medals, 26.6 mm tall, mixed Obverse/Reverse faces!)
    // -------------------------------------------------------------------------
    const float towerCenterX = 0.0f;
    const float towerCenterZ = 0.124f;
    const float ringRadius = 0.0252f;
    const int towerLayers = 14;
    for (int layer = 0; layer < towerLayers; ++layer) {
        const float angleOffset = (layer % 2 == 0) ? (constants::kPi / 6.0f) : 0.0f;
        const float y = kLowerDeckY + (2.0f * static_cast<float>(layer) + 1.0f) * sH;
        for (int c = 0; c < 6; ++c) {
            float ang = static_cast<float>(c) * (constants::kPi / 3.0f) + angleOffset;
            float cx = towerCenterX + ringRadius * std::cos(ang);
            float cz = towerCenterZ + ringRadius * std::sin(ang);
            bool isGold = (layer == 5 && c == 2);
            MedalKind kind = isGold ? MedalKind::Gold10 : MedalKind::Silver1;
            spawnBody(kind, {cx, y, cz}, {}, flatCoinOrient(0.0f), true);
        }
    }

    // -------------------------------------------------------------------------
    // 3. Lower Stationary Stainless Deck Carpet (~104 dense shingled Silver1 + Gold10)
    //    Fills organically around the brick-bonded tower base right up to the front gold lip
    // -------------------------------------------------------------------------
    const float towerClearRadius = ringRadius + kSilverRadius + kSilverRadius + 0.0040f;
    int lowerBaseCount = 0;
    const int lowerRows = 5;
    const float lowerZStart = 0.054f;
    const float lowerZStep = 0.0258f;
    for (int row = 0; row < lowerRows; ++row) {
        float z = lowerZStart + static_cast<float>(row) * lowerZStep;
        int cols = (row % 2 == 0) ? 14 : 13;
        float xStep = 0.0254f;
        float xSpan = static_cast<float>(cols - 1) * xStep;
        for (int col = 0; col < cols; ++col) {
            float x = -0.5f * xSpan + static_cast<float>(col) * xStep + randUniform(-0.0020f, 0.0020f);
            float zJit = z + randUniform(-0.0018f, 0.0018f);
            float dx = x - towerCenterX;
            float dz = zJit - towerCenterZ;
            if (dx * dx + dz * dz < towerClearRadius * towerClearRadius) {
                continue;
            }
            if (std::abs(x) > 0.186f || zJit > 0.164f) continue;
            spawnBody(MedalKind::Silver1, {x, kLowerDeckY + sH + 0.0001f, zJit}, {}, flatCoinOrient(0.0f), false);
            ++lowerBaseCount;
        }
    }

    // Extra front-edge & mid-field shingled layer-2/layer-3 medals (including 4 Gold10 medals)
    const ShingleSpot lowerTopSpots[48] = {
        // Left side carpet layer 2
        {-0.170f, 0.066f, MedalKind::Silver1},
        {-0.138f, 0.068f, MedalKind::Silver1},
        {-0.106f, 0.066f, MedalKind::Silver1},
        {-0.075f, 0.065f, MedalKind::Gold10},
        {-0.168f, 0.096f, MedalKind::Silver1},
        {-0.136f, 0.098f, MedalKind::Silver1},
        {-0.104f, 0.100f, MedalKind::Silver1},
        {-0.074f, 0.100f, MedalKind::Silver1},
        {-0.166f, 0.126f, MedalKind::Silver1},
        {-0.136f, 0.128f, MedalKind::Gold10},
        {-0.104f, 0.130f, MedalKind::Silver1},
        {-0.074f, 0.132f, MedalKind::Silver1},
        {-0.158f, 0.161f, MedalKind::Silver1},
        {-0.124f, 0.163f, MedalKind::Silver1},
        {-0.090f, 0.164f, MedalKind::Silver1},
        {-0.056f, 0.162f, MedalKind::Silver1},

        // Center-rear behind tower & center-front poised right at the golden lip
        {-0.044f, 0.056f, MedalKind::Silver1},
        {-0.015f, 0.055f, MedalKind::Silver1},
        {+0.015f, 0.055f, MedalKind::Silver1},
        {+0.044f, 0.056f, MedalKind::Silver1},
        {-0.024f, 0.162f, MedalKind::Silver1},
        {+0.002f, 0.163f, MedalKind::Silver1},
        {+0.028f, 0.162f, MedalKind::Silver1},

        // Right side carpet layer 2
        {+0.075f, 0.065f, MedalKind::Gold10},
        {+0.106f, 0.066f, MedalKind::Silver1},
        {+0.138f, 0.068f, MedalKind::Silver1},
        {+0.170f, 0.066f, MedalKind::Silver1},
        {+0.074f, 0.100f, MedalKind::Silver1},
        {+0.104f, 0.100f, MedalKind::Silver1},
        {+0.136f, 0.098f, MedalKind::Silver1},
        {+0.168f, 0.096f, MedalKind::Silver1},
        {+0.074f, 0.132f, MedalKind::Silver1},
        {+0.104f, 0.130f, MedalKind::Silver1},
        {+0.136f, 0.128f, MedalKind::Gold10},
        {+0.166f, 0.126f, MedalKind::Silver1},
        {+0.056f, 0.162f, MedalKind::Silver1},
        {+0.090f, 0.164f, MedalKind::Silver1},
        {+0.124f, 0.163f, MedalKind::Silver1},
        {+0.158f, 0.161f, MedalKind::Silver1},

        // Layer-3 shingled mound accents flanking the tower
        {-0.152f, 0.082f, MedalKind::Silver1},
        {-0.120f, 0.114f, MedalKind::Silver1},
        {-0.088f, 0.140f, MedalKind::Silver1},
        {+0.088f, 0.140f, MedalKind::Silver1},
        {+0.120f, 0.114f, MedalKind::Silver1},
        {+0.152f, 0.082f, MedalKind::Silver1},
        {-0.140f, 0.144f, MedalKind::Silver1},
        {+0.140f, 0.144f, MedalKind::Silver1},
        {+0.000f, 0.058f, MedalKind::Silver1},
    };
    for (int i = 0; i < 48; ++i) {
        const auto& sp = lowerTopSpots[i];
        if (lowerBaseCount + i >= 106 && sp.kind != MedalKind::Gold10) continue;
        float tdx = sp.x - towerCenterX;
        float tdz = sp.z - towerCenterZ;
        if (tdx * tdx + tdz * tdz < towerClearRadius * towerClearRadius) continue;
        float h = (sp.kind == MedalKind::Gold10) ? gH : sH;
        float baseH = (i >= 39) ? (4.0f * sH) : (2.0f * sH);
        float jx = sp.x + randUniform(-0.0025f, 0.0025f);
        float jz = sp.z + randUniform(-0.0022f, 0.0022f);
        spawnBody(sp.kind, {jx, kLowerDeckY + baseH + h + 0.0003f, jz}, {}, flatCoinOrient(0.05f), false);
    }

    // -------------------------------------------------------------------------
    // 4. Two Iconic Cellophane Candy Rolls (Blue 25x on right, Red 50x on left)
    // -------------------------------------------------------------------------
    {
        Quat blueYaw = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, -0.45f);
        spawnBody(
            MedalKind::CandyRollBlue25,
            {+0.105f, kLowerDeckY + 4.0f * sH + kBlueRollRadius + 0.0012f, +0.082f},
            {},
            blueYaw,
            false
        );
    }
    {
        Quat redYaw = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, +0.52f);
        spawnBody(
            MedalKind::CandyRollRed50,
            {-0.108f, kLowerDeckY + 4.0f * sH + kRedRollRadius + 0.0012f, +0.094f},
            {},
            redYaw,
            false
        );
    }

    // -------------------------------------------------------------------------
    // 5. Realistic Settled Silver Medals Gleaming Inside the Lower Payout Tray
    //    (Marked paidOut = true at seed so they NEVER falsely alter credit accounting!)
    // -------------------------------------------------------------------------
    const float traySpots[14][2] = {
        {-0.092f, 0.194f}, {-0.068f, 0.214f}, {-0.044f, 0.198f}, {-0.018f, 0.218f},
        {+0.012f, 0.196f}, {+0.038f, 0.215f}, {+0.066f, 0.196f}, {+0.092f, 0.212f},
        {-0.080f, 0.218f}, {-0.030f, 0.205f}, {+0.026f, 0.206f}, {+0.078f, 0.218f},
        {-0.002f, 0.204f}, {+0.052f, 0.204f},
    };
    for (int i = 0; i < 14; ++i) {
        float y = kPayoutTrayFloorY + sH + (i >= 8 ? (2.0f * sH + 0.0004f) : 0.0002f);
        int slot = spawnBody(
            MedalKind::Silver1,
            {traySpots[i][0], y, traySpots[i][1]},
            {},
            flatCoinOrient(i >= 8 ? 0.05f : 0.0f),
            false
        );
        bodies_[slot].paidOut = true;
        bodies_[slot].postPayoutTimer = 0.05f * static_cast<float>(i);
    }
}

int MedalWorld::allocateBodySlot() {
    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) return i;
    }
    // Ring reuse when full: ALWAYS reclaim already paid-out lower-tray display coins first,
    // then excess upper-deck stacked coins or far-corner coins without disturbing active gameplay!
    int bestIdx = -1;
    float bestScore = -1e9f;
    for (int i = 0; i < MAX_MEDALS; ++i) {
        const auto& b = bodies_[i];
        float score = b.age * 0.5f;
        if (b.paidOut) score += 2000.0f + b.postPayoutTimer * 500.0f;
        if (b.pos.y > kUpperDeckY + 0.0045f && b.pos.z < -0.05f) score += 60.0f;
        if (std::abs(b.pos.x) > 0.165f && b.pos.z < 0.04f) score += 35.0f;
        score -= b.pos.z * 6.0f;
        if (isCandyRoll(b.kind) && !b.paidOut) score -= 500.0f;
        if (b.kind == MedalKind::Gold10 && !b.paidOut) score -= 200.0f;
        if (b.isTowerMember && !b.paidOut) score -= 120.0f;
        if (b.pos.z > kPayoutLipZ - 0.030f && !b.paidOut) score -= 300.0f;
        if (score > bestScore) {
            bestScore = score;
            bestIdx = i;
        }
    }
    return (bestIdx >= 0) ? bestIdx : 0;
}

int MedalWorld::spawnBody(MedalKind kind, Vec3 pos, Vec3 vel, Quat orient, bool isTower) {
    int slot = allocateBodySlot();
    MedalBody& b = bodies_[slot];
    b = MedalBody{};
    b.pos = pos;
    b.vel = vel;
    b.orient = normalize(orient);
    b.angVel = {};
    b.kind = kind;
    // Zero-RNG deterministic hash assigns 1 of 4 persistent mint-design/wear tiers per coin
    // without touching std::mt19937 state (preserves bit-exact physics across libc++/libstdc++/MSVC!)
    uint32_t h = (spawnSeq_++ * 2654435761u) ^ (static_cast<uint32_t>(slot) * 2246822519u);
    b.visualVariant = static_cast<uint8_t>((h >> 24) & 3u);
    b.active = true;
    b.passedChecker = false;
    b.isTowerMember = isTower;
    b.paidOut = false;
    b.age = 0.0f;
    b.settleTimer = 0.0f;
    b.postPayoutTimer = 0.0f;
    b.prevY = pos.y;
    b.audioCooldown = 0.0f;
    return slot;
}

void MedalWorld::addCredits(int64_t delta) {
    credits_ = std::max<int64_t>(0, credits_ + delta);
}

bool MedalWorld::dropMedal(float aimNorm) {
    if (credits_ <= 0) return false;
    credits_ -= 1;
    totalDropped_ += 1;
    jackpotPool_ = std::min(jackpotPool_ + 1, 9999);

    float aim = clampf(aimNorm, -1.0f, 1.0f);

    if (aim <= -0.62f) {
        // Left angled clear acrylic chute: spawn cleanly near entry mouth so player watches coin glide down chute!
        float alongFrac = clampf((-aim - 0.62f) / 0.38f, 0.0f, 1.0f);
        Vec3 spawnPos = leftChute_.start + leftChute_.dir * (0.008f + 0.008f * alongFrac)
                      + leftChute_.normal * (kSilverHalfThick + 0.0022f)
                      + leftChute_.side * randUniform(-0.0018f, 0.0018f);
        Vec3 spawnVel = leftChute_.dir * (0.38f + 0.14f * alongFrac);
        Quat alignChute = quatFromTwoVectors({0.0f, 1.0f, 0.0f}, leftChute_.normal);
        Quat spin = quatFromAxisAngle(leftChute_.normal, randUniform(0.0f, 2.0f * constants::kPi));
        int slot = spawnBody(MedalKind::Silver1, spawnPos, spawnVel, normalize(quatMul(spin, alignChute)), false);
        bodies_[slot].angVel = leftChute_.normal * randUniform(-5.0f, 5.0f);
    } else if (aim >= +0.62f) {
        // Right angled clear acrylic chute: spawn cleanly near entry mouth so player watches coin glide down chute!
        float alongFrac = clampf((aim - 0.62f) / 0.38f, 0.0f, 1.0f);
        Vec3 spawnPos = rightChute_.start + rightChute_.dir * (0.008f + 0.008f * alongFrac)
                      + rightChute_.normal * (kSilverHalfThick + 0.0022f)
                      + rightChute_.side * randUniform(-0.0018f, 0.0018f);
        Vec3 spawnVel = rightChute_.dir * (0.38f + 0.14f * alongFrac);
        Quat alignChute = quatFromTwoVectors({0.0f, 1.0f, 0.0f}, rightChute_.normal);
        Quat spin = quatFromAxisAngle(rightChute_.normal, randUniform(0.0f, 2.0f * constants::kPi));
        int slot = spawnBody(MedalKind::Silver1, spawnPos, spawnVel, normalize(quatMul(spin, alignChute)), false);
        bodies_[slot].angVel = rightChute_.normal * randUniform(-5.0f, 5.0f);
    } else {
        // Direct top-center backboard drop toward brass guide pegs & START checker
        float aimX = clampf(aim * 0.175f + randUniform(-0.0018f, 0.0018f), -0.175f, +0.175f);
        Vec3 spawnPos{aimX, 0.218f, -0.195f};
        Vec3 spawnVel{randUniform(-0.025f, 0.025f), -0.18f, randUniform(-0.015f, 0.025f)};
        // Face forward (+Z) like a coin falling down the backboard channel
        Quat upright = quatFromAxisAngle({1.0f, 0.0f, 0.0f}, 0.5f * constants::kPi);
        Quat roll = quatFromAxisAngle({0.0f, 0.0f, 1.0f}, randUniform(0.0f, 2.0f * constants::kPi));
        int slot = spawnBody(MedalKind::Silver1, spawnPos, spawnVel, normalize(quatMul(roll, upright)), false);
        bodies_[slot].angVel = {0.0f, 0.0f, randUniform(-4.0f, 4.0f)};
    }

    emitAudio(MedalAudioEvent::kStainlessClack, 0.32f, aim * 0.175f);
    return true;
}

void MedalWorld::spawnTowerBonus() {
    // Drops a fresh gleaming mini-stack + Blue Candy Roll onto the upper pusher deck
    float baseX = randUniform(-0.055f, +0.055f);
    float baseZ = clampf(pusherFrontZ_ - 0.075f, -0.165f, -0.060f);
    for (int i = 0; i < 6; ++i) {
        MedalKind k = (i == 5) ? MedalKind::Gold10 : MedalKind::Silver1;
        float h = (k == MedalKind::Gold10) ? kGoldHalfThick : kSilverHalfThick;
        float y = kUpperDeckY + 0.032f + static_cast<float>(i) * (2.0f * kSilverHalfThick + 0.0010f) + h;
        Quat q = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, randUniform(0.0f, 2.0f * constants::kPi));
        spawnBody(k, {baseX, y, baseZ}, {0.0f, -0.05f, 0.02f}, q, false);
    }
    float rollX = (baseX >= 0.0f) ? -0.095f : +0.095f;
    Quat rollQ = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, randUniform(-0.4f, 0.4f));
    spawnBody(
        MedalKind::CandyRollBlue25,
        {rollX, kUpperDeckY + 0.055f, baseZ},
        {0.0f, -0.05f, 0.04f},
        rollQ,
        false
    );
    emitAudio(MedalAudioEvent::kCheckerWin, 0.85f, baseX);
}

void MedalWorld::triggerJackpotShower(int count) {
    int clampedCount = std::max(0, std::min(count, 200));
    int goldCount = std::max(1, clampedCount / 9);
    int silverCount = std::max(0, clampedCount - goldCount);
    pendingHopperSilver_ += silverCount;
    pendingHopperGold_ += goldCount;
    pendingHopperRedRolls_ += 1;

    slotPhase_ = 3;
    slotDigits_[0] = 7;
    slotDigits_[1] = 7;
    slotDigits_[2] = 7;
    slotGlow_ = 1.0f;
    slotDisplayTimer_ = 2.6f;
    hopperTimer_ = 0.0f;
    emitAudio(MedalAudioEvent::kJackpotFanfare, 1.0f, 0.0f);
}

void MedalWorld::step(float dtSeconds) {
    framePayoutMedals_ = 0;
    framePayoutCount_ = 0;
    frameCheckerHits_ = 0;

    if (!std::isfinite(dtSeconds) || dtSeconds <= 0.0f) return;
    float clampedDt = std::min(dtSeconds, 0.1f);
    accumulator_ += clampedDt;

    int substeps = 0;
    constexpr int kMaxSubstepsPerFrame = 24;
    while (accumulator_ >= kSubstepDt && substeps < kMaxSubstepsPerFrame) {
        stepSubstep(kSubstepDt);
        accumulator_ -= kSubstepDt;
        ++substeps;
    }
}

void MedalWorld::updatePusher(float dt) {
    const float omega = (2.0f * constants::kPi) / kPusherPeriodSec;
    pusherPhase_ += omega * dt;
    if (pusherPhase_ > 2.0f * constants::kPi) {
        pusherPhase_ -= 2.0f * constants::kPi;
    }
    pusherFrontZ_ = kPusherRetractZ + kPusherHalfStroke * (1.0f + std::sin(pusherPhase_));
    pusherVelZ_ = kPusherHalfStroke * omega * std::cos(pusherPhase_);
}

void MedalWorld::updateSlotMachine(float dt) {
    if (slotPhase_ == 0) {
        slotGlow_ = std::max(0.0f, slotGlow_ - dt * 1.4f);
        if (slotDisplayTimer_ > 0.0f) {
            // Brief stop-reveal hold between banked spins so players see the stopped reels
            slotDisplayTimer_ = std::max(0.0f, slotDisplayTimer_ - dt);
            return;
        }
        if (queuedSpins_ > 0) {
            --queuedSpins_;
            slotPhase_ = 1;
            slotSpinTimer_ = 0.0f;
            slotGlow_ = 0.65f;

            // Roll authentic arcade outcome
            float roll = randUniform(0.0f, 1.0f);
            if (roll < 0.045f) {
                slotTargetOutcome_ = 3;  // 777 JACKPOT
                slotTargetDigits_[0] = 7;
                slotTargetDigits_[1] = 7;
                slotTargetDigits_[2] = 7;
            } else if (roll < 0.165f) {
                slotTargetOutcome_ = 2;  // Triple Odd BIG WIN
                const int odds[4] = {1, 3, 5, 9};
                int d = odds[randInt(0, 3)];
                slotTargetDigits_[0] = d;
                slotTargetDigits_[1] = d;
                slotTargetDigits_[2] = d;
            } else if (roll < 0.405f) {
                slotTargetOutcome_ = 1;  // Triple Even WIN
                const int evens[4] = {2, 4, 6, 8};
                int d = evens[randInt(0, 3)];
                slotTargetDigits_[0] = d;
                slotTargetDigits_[1] = d;
                slotTargetDigits_[2] = d;
            } else {
                slotTargetOutcome_ = 0;  // Miss (guaranteed non-triple)
                slotTargetDigits_[0] = randInt(1, 9);
                slotTargetDigits_[1] = randInt(1, 9);
                slotTargetDigits_[2] = randInt(1, 9);
                if (slotTargetDigits_[0] == slotTargetDigits_[1] &&
                    slotTargetDigits_[1] == slotTargetDigits_[2]) {
                    slotTargetDigits_[2] = (slotTargetDigits_[2] % 9) + 1;
                }
            }
        }
        return;
    }

    if (slotPhase_ == 1) {
        slotSpinTimer_ += dt;
        slotGlow_ = 0.55f + 0.35f * (0.5f + 0.5f * std::sin(slotSpinTimer_ * 14.0f));
        int tick = static_cast<int>(slotSpinTimer_ * 22.0f);

        if (slotSpinTimer_ < 0.70f) {
            slotDigits_[0] = ((tick + 1) % 9) + 1;
        } else {
            slotDigits_[0] = slotTargetDigits_[0];
        }

        if (slotSpinTimer_ < 1.25f) {
            slotDigits_[1] = ((tick + 4) % 9) + 1;
        } else {
            slotDigits_[1] = slotTargetDigits_[1];
        }

        if (slotSpinTimer_ < 1.85f) {
            slotDigits_[2] = ((tick + 7) % 9) + 1;
        } else {
            slotDigits_[2] = slotTargetDigits_[2];
            // Resolve spin outcome
            if (slotTargetOutcome_ == 3) {
                slotPhase_ = 3;
                slotDisplayTimer_ = 2.4f;
                slotGlow_ = 1.0f;
                pendingHopperSilver_ += 57;
                pendingHopperGold_ += 8;
                pendingHopperRedRolls_ += 1;
                jackpotPool_ = kInitialJackpotPool;
                emitAudio(MedalAudioEvent::kJackpotFanfare, 1.0f, 0.0f);
            } else if (slotTargetOutcome_ == 2) {
                slotPhase_ = 2;
                slotDisplayTimer_ = 1.8f;
                slotGlow_ = 1.0f;
                pendingHopperSilver_ += 35;
                pendingHopperBlueRolls_ += 1;
                emitAudio(MedalAudioEvent::kJackpotFanfare, 0.90f, 0.0f);
            } else if (slotTargetOutcome_ == 1) {
                slotPhase_ = 2;
                slotDisplayTimer_ = 1.4f;
                slotGlow_ = 0.92f;
                pendingHopperSilver_ += 15;
                emitAudio(MedalAudioEvent::kCheckerWin, 0.85f, 0.0f);
            } else {
                slotPhase_ = 0;
                slotDisplayTimer_ = 0.45f;
            }
        }
        return;
    }

    // WIN (2) or JACKPOT (3) celebration hold
    slotDisplayTimer_ -= dt;
    slotGlow_ = 0.75f + 0.25f * (0.5f + 0.5f * std::sin(slotDisplayTimer_ * 18.0f));
    if (slotDisplayTimer_ <= 0.0f) {
        slotPhase_ = 0;
        slotDisplayTimer_ = 0.35f;
    }
}

void MedalWorld::updateHopperDispense(float dt) {
    if (pendingHopperCount() <= 0) return;

    hopperTimer_ -= dt;
    if (hopperTimer_ > 0.0f) return;

    float sideSign = hopperSideToggle_ ? 1.0f : -1.0f;
    hopperSideToggle_ = !hopperSideToggle_;

    // Dispense special Candy Roll near the middle of a burst so it rides onto the upper pile
    int totalCoinsLeft = pendingHopperSilver_ + pendingHopperGold_;
    if (pendingHopperRedRolls_ > 0 && (totalCoinsLeft <= 30 || totalCoinsLeft == 0)) {
        --pendingHopperRedRolls_;
        Vec3 pos{sideSign * kHopperX, kHopperY - 0.020f, kHopperZ + 0.018f};
        Vec3 vel{-sideSign * 0.10f, -0.22f, +0.16f};
        Quat q = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, randUniform(-0.45f, 0.45f));
        spawnBody(MedalKind::CandyRollRed50, pos, vel, q, false);
        hopperTimer_ = 0.090f;
        return;
    }
    if (pendingHopperBlueRolls_ > 0 && (totalCoinsLeft <= 18 || totalCoinsLeft == 0)) {
        --pendingHopperBlueRolls_;
        Vec3 pos{sideSign * kHopperX, kHopperY - 0.020f, kHopperZ + 0.018f};
        Vec3 vel{-sideSign * 0.10f, -0.22f, +0.16f};
        Quat q = quatFromAxisAngle({0.0f, 1.0f, 0.0f}, randUniform(-0.45f, 0.45f));
        spawnBody(MedalKind::CandyRollBlue25, pos, vel, q, false);
        hopperTimer_ = 0.090f;
        return;
    }

    MedalKind kind = MedalKind::Silver1;
    if (pendingHopperGold_ > 0 && (pendingHopperSilver_ == 0 || (totalCoinsLeft % 7 == 0))) {
        kind = MedalKind::Gold10;
        --pendingHopperGold_;
    } else if (pendingHopperSilver_ > 0) {
        kind = MedalKind::Silver1;
        --pendingHopperSilver_;
    } else {
        return;
    }

    Vec3 pos{
        sideSign * kHopperX + randUniform(-0.014f, 0.014f),
        kHopperY + randUniform(-0.008f, 0.008f),
        kHopperZ + randUniform(-0.010f, 0.016f)
    };
    Vec3 vel{
        -sideSign * randUniform(0.05f, 0.24f) + randUniform(-0.08f, 0.08f),
        randUniform(-0.36f, -0.14f),
        randUniform(0.08f, 0.28f)
    };
    Quat tilt = quatFromAxisAngle({randUniform(-1.0f, 1.0f), 0.2f, randUniform(-1.0f, 1.0f)}, randUniform(0.15f, 0.95f));
    int slot = spawnBody(kind, pos, vel, tilt, false);
    bodies_[slot].angVel = {randUniform(-6.0f, 6.0f), randUniform(-6.0f, 6.0f), randUniform(-6.0f, 6.0f)};
    hopperTimer_ = 0.042f;
}

void MedalWorld::stepSubstep(float dt) {
    updatePusher(dt);
    updateSlotMachine(dt);
    updateHopperDispense(dt);

    // 1. Apply gravity and air damping to velocities
    for (int i = 0; i < MAX_MEDALS; ++i) {
        MedalBody& b = bodies_[i];
        if (!b.active) continue;
        b.prevY = b.pos.y;
        b.age += dt;
        if (b.audioCooldown > 0.0f) {
            b.audioCooldown = std::max(0.0f, b.audioCooldown - dt);
        }

        b.vel.y += kGravityY * dt;

        // Subtle aerodynamic & internal energy damping
        float linDamp = std::max(0.0f, 1.0f - 0.18f * dt);
        float angDamp = std::max(0.0f, 1.0f - 0.85f * dt);
        b.vel = b.vel * linDamp;
        b.angVel = b.angVel * angDamp;

        // Clamp extreme speeds to guarantee numerical stability
        float vSq = lengthSq(b.vel);
        if (vSq > 16.0f) {
            b.vel = b.vel * (4.0f / std::sqrt(vSq));
        }
        float wSq = lengthSq(b.angVel);
        if (wSq > 900.0f) {
            b.angVel = b.angVel * (30.0f / std::sqrt(wSq));
        }
    }

    // 2. Build spatial grid & gather all rigid-body contacts
    buildSpatialGrid();
    contacts_.clear();
    generateContacts();

    // 3. Solve contacts via bottom-up Sequential Impulse (PGS)
    solveContacts(dt);

    // 4. Integrate positions & orientations + rest stabilization
    for (int i = 0; i < MAX_MEDALS; ++i) {
        MedalBody& b = bodies_[i];
        if (!b.active) continue;

        // Resting micro-damping on stationary lower deck only (eliminates idle tower jitter
        // without dampening slow pusher-driven creeping motion on either deck!)
        bool onLowerRestZone = (b.pos.y < kUpperDeckY - 0.004f && b.pos.y > -0.005f);
        if (onLowerRestZone && lengthSq(b.vel) < 0.0045f * 0.0045f && lengthSq(b.angVel) < 0.25f * 0.25f) {
            b.settleTimer += dt;
            if (b.settleTimer > 0.14f) {
                float extraLin = std::max(0.0f, 1.0f - 8.0f * dt);
                float extraAng = std::max(0.0f, 1.0f - 14.0f * dt);
                b.vel = b.vel * extraLin;
                b.angVel = b.angVel * extraAng;
                if (b.settleTimer > 0.40f && lengthSq(b.vel) < 0.0012f * 0.0012f && lengthSq(b.angVel) < 0.04f * 0.04f) {
                    b.vel = {};
                    b.angVel = {};
                }
            }
        } else {
            b.settleTimer = 0.0f;
        }

        b.pos = b.pos + b.vel * dt;

        // Quaternion integration
        Quat wq{b.angVel.x, b.angVel.y, b.angVel.z, 0.0f};
        Quat dq = quatMul(wq, b.orient);
        b.orient = normalize({
            b.orient.x + 0.5f * dt * dq.x,
            b.orient.y + 0.5f * dt * dq.y,
            b.orient.z + 0.5f * dt * dq.z,
            b.orient.w + 0.5f * dt * dq.w
        });

        // Hard safety guard against NaN/Inf
        if (!std::isfinite(b.pos.x) || !std::isfinite(b.pos.y) || !std::isfinite(b.pos.z) ||
            !std::isfinite(b.vel.x) || !std::isfinite(b.vel.y) || !std::isfinite(b.vel.z)) {
            b.active = false;
        }
    }

    // 5. Checker triggers, payouts, and side-gutter house drains
    checkZonesAndPayouts(dt);
}

void MedalWorld::buildSpatialGrid() {
    cellHead_.fill(-1);
    constexpr float kMinX = -0.245f;
    constexpr float kMaxX = +0.245f;
    constexpr float kMinZ = -0.245f;
    constexpr float kMaxZ = +0.225f;
    constexpr float kInvCellX = static_cast<float>(kGridCols) / (kMaxX - kMinX);
    constexpr float kInvCellZ = static_cast<float>(kGridRows) / (kMaxZ - kMinZ);

    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        int cx = static_cast<int>(clampf((bodies_[i].pos.x - kMinX) * kInvCellX, 0.0f, static_cast<float>(kGridCols - 1)));
        int cz = static_cast<int>(clampf((bodies_[i].pos.z - kMinZ) * kInvCellZ, 0.0f, static_cast<float>(kGridRows - 1)));
        int cell = cz * kGridCols + cx;
        nextInCell_[i] = cellHead_[cell];
        cellHead_[cell] = i;
    }
}

void MedalWorld::generateContacts() {
    // Environment contacts first
    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        BodyProps p = bodyProps(bodies_[i].kind);
        generateEnvironmentContacts(i, p);
        generateChuteContacts(i, p, leftChute_);
        generateChuteContacts(i, p, rightChute_);
        generateBackboardContacts(i, p);
    }

    // Body-body contacts via 2D spatial hash (3x3 cell neighborhood)
    constexpr float kMinX = -0.245f;
    constexpr float kMaxX = +0.245f;
    constexpr float kMinZ = -0.245f;
    constexpr float kMaxZ = +0.225f;
    constexpr float kInvCellX = static_cast<float>(kGridCols) / (kMaxX - kMinX);
    constexpr float kInvCellZ = static_cast<float>(kGridRows) / (kMaxZ - kMinZ);

    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        int cx = static_cast<int>(clampf((bodies_[i].pos.x - kMinX) * kInvCellX, 0.0f, static_cast<float>(kGridCols - 1)));
        int cz = static_cast<int>(clampf((bodies_[i].pos.z - kMinZ) * kInvCellZ, 0.0f, static_cast<float>(kGridRows - 1)));

        int z0 = std::max(0, cz - 1);
        int z1 = std::min(kGridRows - 1, cz + 1);
        int x0 = std::max(0, cx - 1);
        int x1 = std::min(kGridCols - 1, cx + 1);

        for (int gz = z0; gz <= z1; ++gz) {
            for (int gx = x0; gx <= x1; ++gx) {
                for (int j = cellHead_[gz * kGridCols + gx]; j >= 0; j = nextInCell_[j]) {
                    if (j <= i) continue;
                    generatePairContacts(i, j);
                }
            }
        }
    }
}

void MedalWorld::generateEnvironmentContacts(int idx, const BodyProps& p) {
    const MedalBody& b = bodies_[idx];
    Vec3 samples[6];
    int sampleCount = 0;

    if (!p.isRoll) {
        sampleCount = buildCoinDeckSamples(b, p.radius, p.halfExtent, samples);
        // Add exact lip-edge contact point when straddling the front lip, pusher edge, or side gutter
        Vec3 lipPt{};
        if (b.pos.y < 0.025f && computeCoinLipPointZ(b, p.radius, p.halfExtent, kPayoutLipZ, lipPt)) {
            samples[sampleCount++] = lipPt;
        } else if (b.pos.y >= 0.025f && computeCoinLipPointZ(b, p.radius, p.halfExtent, pusherFrontZ_, lipPt)) {
            samples[sampleCount++] = lipPt;
        }
        if (b.pos.y < 0.025f && sampleCount < 6) {
            if (b.pos.x < 0.0f && computeCoinLipPointX(b, p.radius, p.halfExtent, -kLowerDeckHalfWidth, lipPt)) {
                samples[sampleCount++] = lipPt;
            } else if (b.pos.x > 0.0f && computeCoinLipPointX(b, p.radius, p.halfExtent, +kLowerDeckHalfWidth, lipPt)) {
                samples[sampleCount++] = lipPt;
            }
        }
    } else {
        // Horizontal cylinder along local +X: sample both circular end rims along bottom-most generator line
        Vec3 axis = rotateVec(b.orient, {1.0f, 0.0f, 0.0f});
        Vec3 end0 = b.pos - axis * p.halfExtent;
        Vec3 end1 = b.pos + axis * p.halfExtent;
        Vec3 downPerp = Vec3{0.0f, -1.0f, 0.0f} - axis * (-axis.y);
        if (lengthSq(downPerp) > 1e-4f) {
            Vec3 rDir = safeNormalize(downPerp, {0.0f, -1.0f, 0.0f});
            Vec3 c0 = end0 + rDir * p.radius;
            Vec3 c1 = end1 + rDir * p.radius;
            samples[0] = c0;
            samples[1] = c1;
            samples[2] = (c0 + c1) * 0.5f;
            sampleCount = 3;
            // Lip-edge support point if the bottom line straddles the front payout lip or pusher edge
            float dz = c1.z - c0.z;
            if (std::abs(dz) > 1e-4f) {
                float targetLip = (b.pos.y < 0.032f) ? kPayoutLipZ : pusherFrontZ_;
                float t = (targetLip - c0.z) / dz;
                if (t > 0.02f && t < 0.98f) {
                    samples[sampleCount++] = c0 + (c1 - c0) * t;
                }
            }
        } else {
            // Roll standing upright on end cap
            Vec3 lowerEnd = (end0.y < end1.y) ? end0 : end1;
            Vec3 u1, u2;
            buildOrthonormalBasis(axis, u1, u2);
            samples[0] = lowerEnd + u1 * p.radius;
            samples[1] = lowerEnd - u1 * p.radius;
            samples[2] = lowerEnd + u2 * p.radius;
            samples[3] = lowerEnd - u2 * p.radius;
            sampleCount = 4;
        }
    }

    const Vec3 pusherVel{0.0f, 0.0f, pusherVelZ_};
    const float deckRest = p.isRoll ? 0.14f : 0.18f;
    // Polished brushed-stainless steel deck lets coin carpets & towers glide smoothly under push
    const float lowerFriction = p.isRoll ? 0.13f : 0.14f;
    // Upper stainless table grips forward on extension and slides smoothly beneath rear-pinned coins on retract
    const float upperFriction = p.isRoll ? 0.15f : ((pusherVelZ_ >= 0.0f) ? 0.24f : 0.07f);

    // 1. Upper Reciprocating Stainless Pusher Block:
    //    x in [-kUpperDeckHalfWidth, +kUpperDeckHalfWidth], y in [0, kUpperDeckY], z in [kUpperDeckMinZ, pusherFrontZ_]
    constexpr float kDeckSpecMargin = 0.00040f;
    bool sweptOverUpper = (b.prevY >= kUpperDeckY - 0.002f);
    for (int k = 0; k < sampleCount; ++k) {
        const Vec3& pt = samples[k];
        if (std::abs(pt.x) <= kUpperDeckHalfWidth && pt.z <= pusherFrontZ_ + 0.0005f && pt.z >= kUpperDeckMinZ) {
            if (pt.y < kUpperDeckY + kDeckSpecMargin && pt.y > kUpperDeckY - 0.022f && (b.pos.y >= kUpperDeckY - 0.006f || sweptOverUpper)) {
                float signedGap = pt.y - kUpperDeckY;
                float penTop = std::max(0.0f, -signedGap);
                float specGap = std::max(0.0f, signedGap);
                float penFront = pusherFrontZ_ - pt.z;
                if (penTop <= penFront + 0.0025f || sweptOverUpper) {
                    addContact(
                        idx, -1, pt, {0.0f, 1.0f, 0.0f}, penTop, pusherVel,
                        deckRest, upperFriction, MedalAudioEvent::kStainlessClack, specGap
                    );
                }
            }
        }
    }

    // 2. Front Vertical Pushing Face of Pusher (z = pusherFrontZ_, y in [0.0, kUpperDeckY])
    {
        float zReach = 0.0f;
        float yReach = 0.0f;
        if (!p.isRoll) {
            Vec3 n = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});
            zReach = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.z * n.z)) + p.halfExtent * std::abs(n.z);
            yReach = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.y * n.y)) + p.halfExtent * std::abs(n.y);
        } else {
            Vec3 axis = rotateVec(b.orient, {1.0f, 0.0f, 0.0f});
            zReach = p.halfExtent * std::abs(axis.z) + p.radius * std::sqrt(std::max(0.0f, 1.0f - axis.z * axis.z));
            yReach = p.halfExtent * std::abs(axis.y) + p.radius * std::sqrt(std::max(0.0f, 1.0f - axis.y * axis.y));
        }
        float minZ = b.pos.z - zReach;
        float minY = b.pos.y - yReach;
        bool belowUpperDeck = (b.pos.y < kUpperDeckY - 0.0006f) ||
                              (minY < kUpperDeckY - 0.0020f && b.pos.z > pusherFrontZ_ - 0.002f);
        if (belowUpperDeck && minZ < pusherFrontZ_ &&
            b.pos.z > pusherFrontZ_ - 0.018f && std::abs(b.pos.x) <= kUpperDeckHalfWidth + 0.004f) {
            float pen = pusherFrontZ_ - minZ;
            Vec3 pt{b.pos.x, clampf(b.pos.y, kLowerDeckY + 0.001f, kUpperDeckY - 0.001f), pusherFrontZ_};
            addContact(
                idx, -1, pt, {0.0f, 0.0f, 1.0f}, pen, pusherVel,
                0.12f, 0.30f, MedalAudioEvent::kStainlessClack
            );
        }
    }

    // 3. Lower Stationary Brushed-Stainless Playfield Deck (y = 0.0, x in [-0.205, 0.205], z in [-0.140, +0.168])
    bool sweptOverLower = (b.prevY >= kLowerDeckY - 0.002f);
    for (int k = 0; k < sampleCount; ++k) {
        const Vec3& pt = samples[k];
        if (std::abs(pt.x) <= kLowerDeckHalfWidth && pt.z >= kLowerDeckMinZ && pt.z <= kPayoutLipZ + 0.0003f) {
            if (pt.y < kLowerDeckY + kDeckSpecMargin && (pt.y > kLowerDeckY - 0.022f || sweptOverLower)) {
                float signedGap = pt.y - kLowerDeckY;
                float pen = std::max(0.0f, -signedGap);
                float specGap = std::max(0.0f, signedGap);
                addContact(
                    idx, -1, pt, {0.0f, 1.0f, 0.0f}, pen, {},
                    deckRest, lowerFriction, MedalAudioEvent::kStainlessClack, specGap
                );
            }
        }
    }

    // Prevent tumbling coins from clipping backward into the stainless front apron / gold lip strip
    if (b.pos.y < -0.0005f && b.pos.y > -0.105f && b.pos.z > kPayoutLipZ - 0.012f) {
        const float apronFaceZ = (b.pos.y > -0.0085f) ? (kPayoutLipZ + 0.0014f) : kPayoutLipZ;
        float zReachLip = p.isRoll ? p.radius : (p.halfExtent * 1.4f);
        if (!p.isRoll) {
            Vec3 n = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});
            zReachLip = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.z * n.z)) * 0.42f + p.halfExtent * std::abs(n.z);
        }
        float zMin = b.pos.z - zReachLip;
        if (zMin < apronFaceZ && b.pos.z > kPayoutLipZ - 0.005f) {
            addContact(
                idx, -1, {b.pos.x, b.pos.y, apronFaceZ}, {0.0f, 0.0f, 1.0f},
                apronFaceZ - zMin, {}, 0.16f, 0.14f, MedalAudioEvent::kStainlessClack
            );
        }
    }

    // 3b. Lower Brushed-Aluminum Payout Catch Trough (y = kPayoutTrayFloorY = -0.112, z in [0.172, 0.236], x in [-0.123, +0.123])
    //     Lets paid-out coins bounce, clatter, and rest visibly inside the brushed aluminum payout tray!
    if (b.pos.y < -0.055f && b.pos.z >= kPayoutLipZ - 0.005f && b.pos.z <= 0.244f && std::abs(b.pos.x) <= 0.195f) {
        for (int k = 0; k < sampleCount; ++k) {
            const Vec3& pt = samples[k];
            if (pt.y < kPayoutTrayFloorY + kDeckSpecMargin && pt.y > kPayoutTrayFloorY - 0.028f) {
                float signedGap = pt.y - kPayoutTrayFloorY;
                float pen = std::max(0.0f, -signedGap);
                float specGap = std::max(0.0f, signedGap);
                addContact(
                    idx, -1, pt, {0.0f, 1.0f, 0.0f}, pen, {},
                    0.24f, 0.28f, MedalAudioEvent::kCoinClink, specGap
                );
            }
        }
        // Keep paid-out tray coins neatly inside the visible aluminum coin-scoop basin walls
        constexpr float kTrayFrontZ = 0.234f;
        constexpr float kTrayRearZ = 0.177f;
        constexpr float kTrayHalfX = 0.120f;
        float horizR = p.isRoll ? p.halfExtent : p.radius;
        if (b.pos.z + horizR > kTrayFrontZ) {
            addContact(
                idx, -1, {b.pos.x, b.pos.y, kTrayFrontZ}, {0.0f, 0.0f, -1.0f},
                (b.pos.z + horizR) - kTrayFrontZ, {}, 0.16f, 0.24f, MedalAudioEvent::kStainlessClack
            );
        }
        if (b.pos.y < -0.092f && b.pos.z - horizR < kTrayRearZ) {
            addContact(
                idx, -1, {b.pos.x, b.pos.y, kTrayRearZ}, {0.0f, 0.0f, 1.0f},
                kTrayRearZ - (b.pos.z - horizR), {}, 0.16f, 0.22f, MedalAudioEvent::kStainlessClack
            );
        }
        if (b.pos.x + horizR > kTrayHalfX) {
            addContact(
                idx, -1, {kTrayHalfX, b.pos.y, b.pos.z}, {-1.0f, 0.0f, 0.0f},
                (b.pos.x + horizR) - kTrayHalfX, {}, 0.16f, 0.24f, MedalAudioEvent::kStainlessClack
            );
        } else if (b.pos.x - horizR < -kTrayHalfX) {
            addContact(
                idx, -1, {-kTrayHalfX, b.pos.y, b.pos.z}, {1.0f, 0.0f, 0.0f},
                -kTrayHalfX - (b.pos.x - horizR), {}, 0.16f, 0.24f, MedalAudioEvent::kStainlessClack
            );
        }
    }

    // 4. Rear Backboard Wall (z = -0.236) & Front Cabinet Glass (z = +0.215)
    {
        float zReach = 0.0f;
        float xReach = 0.0f;
        if (!p.isRoll) {
            Vec3 n = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});
            zReach = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.z * n.z)) + p.halfExtent * std::abs(n.z);
            xReach = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.x * n.x)) + p.halfExtent * std::abs(n.x);
        } else {
            Vec3 axis = rotateVec(b.orient, {1.0f, 0.0f, 0.0f});
            zReach = p.halfExtent * std::abs(axis.z) + p.radius * std::sqrt(std::max(0.0f, 1.0f - axis.z * axis.z));
            xReach = p.halfExtent * std::abs(axis.x) + p.radius * std::sqrt(std::max(0.0f, 1.0f - axis.x * axis.x));
        }

        if (b.pos.z - zReach < kRearBackboardZ) {
            float pen = kRearBackboardZ - (b.pos.z - zReach);
            addContact(
                idx, -1, {b.pos.x, b.pos.y, kRearBackboardZ}, {0.0f, 0.0f, 1.0f},
                pen, {}, 0.15f, 0.18f, MedalAudioEvent::kStainlessClack
            );
        }

        // Sloped brushed-stainless backboard lower apron & pusher scraper bar below START checker:
        // funnels falling backboard/hopper coins cleanly forward onto the upper table and holds
        // the upper carpet forward during pusher retraction!
        // Apron line: (z = -0.236, y = 0.094) -> (z = -0.146, y = 0.036), vertical scraper below y = 0.044
        if (b.pos.y >= kUpperDeckY - 0.002f && b.pos.y < 0.098f && b.pos.z < -0.125f) {
            constexpr float kApronTopZ = kRearBackboardZ;
            constexpr float kApronTopY = 0.094f;
            constexpr float kApronBotZ = -0.154f;
            constexpr float kApronBotY = kUpperDeckY;
            if (b.pos.y <= kUpperDeckY + 0.010f) {
                // Stationary vertical scraper lip at z = -0.146 holds upper-deck coins forward on retract
                if (b.pos.z - zReach < kApronBotZ) {
                    float pen = kApronBotZ - (b.pos.z - zReach);
                    addContact(
                        idx, -1, {b.pos.x, b.pos.y, kApronBotZ}, {0.0f, 0.0f, 1.0f},
                        pen, {}, 0.14f, 0.14f, MedalAudioEvent::kStainlessClack
                    );
                }
            } else {
                // Angled slide from (-0.236, 0.094) down to (-0.146, 0.036)
                Vec3 apronDir = safeNormalize({0.0f, kApronBotY - kApronTopY, kApronBotZ - kApronTopZ}, {0.0f, -0.54f, 0.84f});
                Vec3 apronNormal = safeNormalize({0.0f, apronDir.z, -apronDir.y}, {0.0f, 0.84f, 0.54f});
                Vec3 rel{0.0f, b.pos.y - kApronTopY, b.pos.z - kApronTopZ};
                float signedDist = dot(rel, apronNormal);
                float support = p.isRoll ? p.radius : (p.radius * 0.55f + p.halfExtent);
                if (signedDist < support) {
                    float pen = support - signedDist;
                    Vec3 pt = b.pos - apronNormal * signedDist;
                    addContact(
                        idx, -1, pt, apronNormal, pen, {},
                        0.16f, 0.10f, MedalAudioEvent::kStainlessClack
                    );
                }
            }
        }
        if (b.pos.z + zReach > kFrontGlassZ) {
            float pen = (b.pos.z + zReach) - kFrontGlassZ;
            addContact(
                idx, -1, {b.pos.x, b.pos.y, kFrontGlassZ}, {0.0f, 0.0f, -1.0f},
                pen, {}, 0.22f, 0.12f, MedalAudioEvent::kStainlessClack
            );
        }

        // Upper deck side guide walls (keeps upper-deck & backboard coins inside playfield)
        bool inUpperGuideZone = (b.pos.y >= kUpperDeckY - 0.002f) || (b.pos.z <= pusherFrontZ_ + 0.006f);
        float wallHalfX = inUpperGuideZone ? kUpperDeckHalfWidth : kOuterWallHalfWidth;
        if (b.pos.x - xReach < -wallHalfX) {
            float pen = (-wallHalfX) - (b.pos.x - xReach);
            addContact(
                idx, -1, {-wallHalfX, b.pos.y, b.pos.z}, {1.0f, 0.0f, 0.0f},
                pen, {}, 0.18f, 0.18f, MedalAudioEvent::kStainlessClack
            );
        }
        if (b.pos.x + xReach > +wallHalfX) {
            float pen = (b.pos.x + xReach) - wallHalfX;
            addContact(
                idx, -1, {+wallHalfX, b.pos.y, b.pos.z}, {-1.0f, 0.0f, 0.0f},
                pen, {}, 0.18f, 0.18f, MedalAudioEvent::kStainlessClack
            );
        }
    }
}

void MedalWorld::generateChuteContacts(int idx, const BodyProps& p, const ChuteGeom& chute) {
    const MedalBody& b = bodies_[idx];
    if (b.pos.y < 0.068f || b.pos.y > 0.195f) return;

    Vec3 rel = b.pos - chute.start;
    float s = dot(rel, chute.dir);
    if (s < -0.015f || s > chute.length + 0.012f) return;

    float lat = dot(rel, chute.side);
    if (std::abs(lat) > chute.halfWidth + p.radius + 0.006f) return;

    float h = dot(rel, chute.normal);
    if (h < -0.012f || h > p.radius + 0.012f) return;

    // Floor of clear acrylic chute
    float supportOffset = p.isRoll ? p.radius : p.halfExtent;
    if (!p.isRoll) {
        Vec3 n = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});
        float cosAng = std::abs(dot(n, chute.normal));
        supportOffset = p.halfExtent * cosAng + p.radius * std::sqrt(std::max(0.0f, 1.0f - cosAng * cosAng));
    }

    if (h < supportOffset && std::abs(lat) <= chute.halfWidth + 0.004f) {
        float pen = supportOffset - h;
        Vec3 pt = b.pos - chute.normal * (h);
        addContact(
            idx, -1, pt, chute.normal, pen, {},
            0.12f, 0.12f, MedalAudioEvent::kStainlessClack
        );
    }

    // Chute clear acrylic side walls keep coins smoothly centered while sliding
    if (s >= 0.0f && s <= chute.length && h > -0.004f && h < 0.018f) {
        float sideLimit = chute.halfWidth - p.radius * 0.72f;
        if (lat > sideLimit) {
            addContact(
                idx, -1, b.pos + chute.side * p.radius, chute.side * -1.0f,
                lat - sideLimit, {}, 0.15f, 0.10f, MedalAudioEvent::kStainlessClack
            );
        } else if (lat < -sideLimit) {
            addContact(
                idx, -1, b.pos - chute.side * p.radius, chute.side,
                (-sideLimit) - lat, {}, 0.15f, 0.10f, MedalAudioEvent::kStainlessClack
            );
        }
    }
}

void MedalWorld::generateBackboardContacts(int idx, const BodyProps& p) {
    const MedalBody& b = bodies_[idx];
    if (p.isRoll) return;
    if (b.pos.y < 0.090f || b.pos.y > 0.235f || b.pos.z > -0.168f) return;

    // Front clear acrylic guide pane on the upper backboard (z = -0.172) for coins inside the backboard channel
    constexpr float kBackboardFrontPaneZ = -0.172f;
    if (b.pos.z < kBackboardFrontPaneZ && std::abs(b.pos.x) < 0.185f) {
        Vec3 n = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});
        float zReach = p.radius * std::sqrt(std::max(0.0f, 1.0f - n.z * n.z)) + p.halfExtent * std::abs(n.z);
        if (b.pos.z + zReach > kBackboardFrontPaneZ) {
            float pen = (b.pos.z + zReach) - kBackboardFrontPaneZ;
            addContact(
                idx, -1, {b.pos.x, b.pos.y, kBackboardFrontPaneZ}, {0.0f, 0.0f, -1.0f},
                pen, {}, 0.20f, 0.10f, MedalAudioEvent::kStainlessClack
            );
        }
    }

    // Brass guide pegs protruding along +Z
    for (const auto& peg : pegs_) {
        float dx = b.pos.x - peg.x;
        float dy = b.pos.y - peg.y;
        float distSq = dx * dx + dy * dy;
        float minDist = p.radius + peg.radius;
        if (distSq < minDist * minDist && distSq > 1e-10f) {
            float dist = std::sqrt(distSq);
            float invDist = 1.0f / dist;
            Vec3 normal{dx * invDist, dy * invDist, 0.0f};
            Vec3 pt{peg.x + normal.x * peg.radius, peg.y + normal.y * peg.radius, b.pos.z};
            addContact(
                idx, -1, pt, normal, minDist - dist, {},
                0.36f, 0.14f, MedalAudioEvent::kCoinClink
            );
        }
    }
}

void MedalWorld::generatePairContacts(int idxA, int idxB) {
    const MedalBody& a = bodies_[idxA];
    const MedalBody& b = bodies_[idxB];
    BodyProps pA = bodyProps(a.kind);
    BodyProps pB = bodyProps(b.kind);

    float boundA = pA.isRoll ? (pA.halfExtent + pA.radius) : pA.radius;
    float boundB = pB.isRoll ? (pB.halfExtent + pB.radius) : pB.radius;
    float maxDist = boundA + boundB + 0.003f;
    Vec3 diff = b.pos - a.pos;
    if (lengthSq(diff) > maxDist * maxDist) return;

    if (!pA.isRoll && !pB.isRoll) {
        generateCoinCoinContacts(idxA, pA, idxB, pB);
    } else if (!pA.isRoll && pB.isRoll) {
        generateCoinRollContacts(idxA, pA, idxB, pB);
    } else if (pA.isRoll && !pB.isRoll) {
        generateCoinRollContacts(idxB, pB, idxA, pA);
    } else {
        generateRollRollContacts(idxA, pA, idxB, pB);
    }
}

void MedalWorld::generateCoinCoinContacts(int idxA, const BodyProps& pA, int idxB, const BodyProps& pB) {
    const MedalBody& a = bodies_[idxA];
    const MedalBody& b = bodies_[idxB];

    Vec3 nA = rotateVec(a.orient, {0.0f, 1.0f, 0.0f});
    Vec3 nB = rotateVec(b.orient, {0.0f, 1.0f, 0.0f});

    // Align normals to point in the same hemisphere
    if (dot(nA, nB) < 0.0f) {
        nB = nB * -1.0f;
    }

    float align = dot(nA, nB);
    Vec3 d = b.pos - a.pos;  // from A to B

    if (align > 0.45f) {
        // Co-planar / shingled / stacked coin regime
        Vec3 nAvg = safeNormalize(nA + nB, {0.0f, 1.0f, 0.0f});
        // Orient nAvg so it points from lower coin toward upper coin (A -> B)
        if (dot(d, nAvg) < 0.0f) {
            nAvg = nAvg * -1.0f;
            nA = nA * -1.0f;
            nB = nB * -1.0f;
        }
        // Now nA and nB both satisfy dot(nA, nAvg) > 0, dot(nB, nAvg) > 0, and B is on the +nAvg side of A
        float dN = dot(d, nAvg);
        Vec3 dLatVec = d - nAvg * dN;
        float dLat = length(dLatVec);
        float sumR = pA.radius + pB.radius;
        if (dLat >= sumR) return;

        float sumH = pA.halfExtent + pB.halfExtent;
        float penHoriz = sumR - dLat;

        // Co-planar side-by-side coins ALWAYS resolve as crisp horizontal edge-to-edge push
        // (never pop vertically onto layer 2 under pusher/rear-wall compression!)
        if (dN < sumH * 0.72f && dLat > 1e-4f) {
            Vec3 dirAB = dLatVec * (1.0f / dLat);
            Vec3 normalBA = dirAB * -1.0f;
            Vec3 pt = a.pos + dirAB * (pA.radius - 0.5f * penHoriz) + nAvg * (0.5f * dN);
            addContact(
                idxA, idxB, pt, normalBA, penHoriz, {},
                0.18f, 0.20f, MedalAudioEvent::kCoinClink
            );
            return;
        }

        // Vertical stack / shingle contact with up to 4 support points inside the circular overlap lens!
        if (dN > sumH + 0.0038f) return;

        Vec3 dirLat;
        Vec3 dirPerp;
        if (dLat > 1e-4f) {
            dirLat = dLatVec * (1.0f / dLat);
            dirPerp = safeNormalize(cross(nAvg, dirLat), {1.0f, 0.0f, 0.0f});
        } else {
            buildOrthonormalBasis(nAvg, dirLat, dirPerp);
        }

        float rMin = std::min(pA.radius, pB.radius);
        float lensHalfAlong = clampf(0.5f * (sumR - dLat), 0.0f, rMin);
        float halfSep = 0.5f * dLat;
        float lensHalfPerp = (halfSep < rMin) ? std::sqrt(std::max(0.0f, rMin * rMin - halfSep * halfSep)) : 0.0f;

        // Midpoint of overlap lens projected into the contact mid-plane
        float offsetAlong = 0.5f * (dLat + pA.radius - pB.radius);
        Vec3 midPlaneBase = a.pos + nAvg * (0.5f * dN) + dirLat * offsetAlong;

        Vec3 lensPts[4];
        int numLens = 0;
        if (lensHalfAlong > 0.0018f && lensHalfPerp > 0.0018f) {
            float kAlong = 0.82f * lensHalfAlong;
            float kPerp = 0.82f * lensHalfPerp;
            lensPts[0] = midPlaneBase + dirLat * kAlong;
            lensPts[1] = midPlaneBase - dirLat * kAlong;
            lensPts[2] = midPlaneBase + dirPerp * kPerp;
            lensPts[3] = midPlaneBase - dirPerp * kPerp;
            numLens = 4;
        } else {
            lensPts[0] = midPlaneBase;
            numLens = 1;
        }

        float cosA = std::max(0.45f, dot(nAvg, nA));
        float cosB = std::max(0.45f, dot(nAvg, nB));

        // Normal points from B -> A, so since B is above A along +nAvg, normal = -nAvg!
        Vec3 normalBA = nAvg * -1.0f;
        // Speculative margin catches flush stacks & fast falling coins before tunneling!
        float closingAlongN = dot(a.vel - b.vel, normalBA);  // < 0 when approaching
        float specMargin = std::max(0.00038f, std::min(0.0032f, -closingAlongN * kSubstepDt * 1.25f));

        for (int k = 0; k < numLens; ++k) {
            const Vec3& pk = lensPts[k];
            float sA = (pA.halfExtent - dot(pk - a.pos, nA)) / cosA;
            float sB = (-pB.halfExtent - dot(pk - b.pos, nB)) / cosB;
            float gap = sB - sA;
            if (gap < specMargin) {
                float pen = std::max(0.0f, -gap);
                float specGap = std::max(0.0f, gap);
                if (pen < 0.008f) {
                    Vec3 contactPt = pk + nAvg * (0.5f * (sA + sB));
                    addContact(
                        idxA, idxB, contactPt, normalBA, pen, {},
                        0.10f, 0.62f, MedalAudioEvent::kCoinClink, specGap
                    );
                }
            }
        }
        return;
    }

    // Steeply tilted / edge-on coin vs coin collision: sample rim of steeper coin against flatter coin slab
    bool aFlatter = (std::abs(nA.y) >= std::abs(nB.y));
    int flatIdx = aFlatter ? idxA : idxB;
    int steepIdx = aFlatter ? idxB : idxA;
    const MedalBody& flat = bodies_[flatIdx];
    const MedalBody& steep = bodies_[steepIdx];
    const BodyProps& pFlat = aFlatter ? pA : pB;
    const BodyProps& pSteep = aFlatter ? pB : pA;

    Vec3 nFlat = rotateVec(flat.orient, {0.0f, 1.0f, 0.0f});
    Vec3 nSteep = rotateVec(steep.orient, {0.0f, 1.0f, 0.0f});
    if (dot(steep.pos - flat.pos, nFlat) < 0.0f) {
        nFlat = nFlat * -1.0f;
    }

    // Direction on steep coin's plane pointing closest toward flat coin's center
    Vec3 toFlat = flat.pos - steep.pos;
    Vec3 inSteep = toFlat - nSteep * dot(toFlat, nSteep);
    Vec3 rimDir = safeNormalize(inSteep, {0.0f, -1.0f, 0.0f});
    Vec3 rimPt = steep.pos + rimDir * pSteep.radius;

    // Project rimPt onto flat coin's slab
    Vec3 rel = rimPt - flat.pos;
    float h = dot(rel, nFlat);
    Vec3 radial = rel - nFlat * h;
    float radDist = length(radial);
    if (radDist <= pFlat.radius + pSteep.halfExtent && std::abs(h) < pFlat.halfExtent + pSteep.halfExtent + 0.002f) {
        float penVert = (pFlat.halfExtent + pSteep.halfExtent) - h;
        if (penVert > 0.0f && penVert < 0.009f) {
            // Normal points from flat -> steep if bodyA == steepIdx, else from steep -> flat
            addContact(
                steepIdx, flatIdx, rimPt, nFlat, penVert, {},
                0.22f, 0.25f, MedalAudioEvent::kCoinClink
            );
        }
    }
}

void MedalWorld::generateCoinRollContacts(int idxCoin, const BodyProps& pCoin, int idxRoll, const BodyProps& pRoll) {
    const MedalBody& coin = bodies_[idxCoin];
    const MedalBody& roll = bodies_[idxRoll];

    Vec3 axis = rotateVec(roll.orient, {1.0f, 0.0f, 0.0f});
    Vec3 end0 = roll.pos - axis * pRoll.halfExtent;
    Vec3 end1 = roll.pos + axis * pRoll.halfExtent;

    Vec3 nCoin = rotateVec(coin.orient, {0.0f, 1.0f, 0.0f});

    // Closest point on the candy roll spine segment to the coin center
    Vec3 qSpine = closestPointOnSegment(end0, end1, coin.pos);
    Vec3 rel = qSpine - coin.pos;
    float h = dot(rel, nCoin);
    Vec3 radial = rel - nCoin * h;
    float rLen = length(radial);
    Vec3 clampedRadial = (rLen > pCoin.radius) ? (radial * (pCoin.radius / rLen)) : radial;
    float clampedH = clampf(h, -pCoin.halfExtent, pCoin.halfExtent);
    Vec3 closestOnCoin = coin.pos + clampedRadial + nCoin * clampedH;

    Vec3 delta = qSpine - closestOnCoin;
    float distSq = lengthSq(delta);
    if (distSq < pRoll.radius * pRoll.radius) {
        float dist = std::sqrt(distSq);
        Vec3 normalFromCoinToRoll = (dist > 1e-5f)
            ? (delta * (1.0f / dist))
            : safeNormalize(roll.pos - coin.pos, {0.0f, 1.0f, 0.0f});
        float pen = pRoll.radius - dist;
        Vec3 contactPt = closestOnCoin + normalFromCoinToRoll * (0.5f * pen);
        // bodyA = roll, bodyB = coin, normal points from coin -> roll
        addContact(
            idxRoll, idxCoin, contactPt, normalFromCoinToRoll, pen, {},
            0.14f, 0.26f, MedalAudioEvent::kCoinClink
        );
    }
}

void MedalWorld::generateRollRollContacts(int idxA, const BodyProps& pA, int idxB, const BodyProps& pB) {
    const MedalBody& a = bodies_[idxA];
    const MedalBody& b = bodies_[idxB];

    Vec3 axisA = rotateVec(a.orient, {1.0f, 0.0f, 0.0f});
    Vec3 axisB = rotateVec(b.orient, {1.0f, 0.0f, 0.0f});
    Vec3 cA{}, cB{};
    closestPointsSegments(
        a.pos - axisA * pA.halfExtent, a.pos + axisA * pA.halfExtent,
        b.pos - axisB * pB.halfExtent, b.pos + axisB * pB.halfExtent,
        cA, cB
    );
    Vec3 delta = cA - cB;
    float sumR = pA.radius + pB.radius;
    float distSq = lengthSq(delta);
    if (distSq < sumR * sumR) {
        float dist = std::sqrt(distSq);
        Vec3 normal = (dist > 1e-5f) ? (delta * (1.0f / dist)) : Vec3{0.0f, 1.0f, 0.0f};
        float pen = sumR - dist;
        Vec3 contactPt = cB + normal * (pB.radius - 0.5f * pen);
        addContact(
            idxA, idxB, contactPt, normal, pen, {},
            0.16f, 0.24f, MedalAudioEvent::kStainlessClack
        );
    }
}

void MedalWorld::addContact(
    int bodyA,
    int bodyB,
    Vec3 point,
    Vec3 normal,
    float pen,
    Vec3 surfaceVel,
    float restitution,
    float friction,
    uint8_t audioKind,
    float specGap
) {
    if (pen < 0.0f || specGap < 0.0f) return;
    if (contacts_.size() >= 8192) return;

    ContactConstraint c{};
    c.bodyA = bodyA;
    c.bodyB = bodyB;
    c.point = point;
    c.normal = normal;
    buildOrthonormalBasis(normal, c.t1, c.t2);
    c.surfaceVel = surfaceVel;
    c.pen = std::min(pen, 0.014f);
    c.specGap = specGap;
    c.restitution = restitution;
    c.friction = friction;
    c.audioKind = audioKind;
    c.audioEligible = true;
    contacts_.push_back(c);
}

void MedalWorld::solveContacts(float dt) {
    if (contacts_.empty()) return;

    // Sort contacts:
    //   1) static/kinematic environment contacts first (deck -> walls -> pusher), ascending Y then Z
    //   2) dynamic vertical stack contacts (bottom-to-top)
    //   3) dynamic horizontal push contacts (back-to-front along +Z so push waves travel cleanly!)
    std::sort(contacts_.begin(), contacts_.end(), [](const ContactConstraint& a, const ContactConstraint& b) {
        int rankA = (a.bodyB < 0) ? 0 : ((std::abs(a.normal.y) >= 0.55f) ? 1 : 2);
        int rankB = (b.bodyB < 0) ? 0 : ((std::abs(b.normal.y) >= 0.55f) ? 1 : 2);
        if (rankA != rankB) return rankA < rankB;
        if (rankA == 2) return a.point.z < b.point.z;
        if (std::abs(a.point.y - b.point.y) > 1e-4f) return a.point.y < b.point.y;
        return a.point.z < b.point.z;
    });

    constexpr float kSlop = 0.000015f;
    constexpr float kBaumgarte = 0.18f;
    constexpr float kMaxBiasVel = 0.45f;
    constexpr float kBounceThreshold = 0.28f;

    // Pre-cache per-body world axes & inverse mass/inertia ONCE per substep (4-6x faster PGS!)
    struct BodyCache {
        Vec3 ax, ay, az;
        BodyProps props;
    };
    std::array<BodyCache, MAX_MEDALS> cache{};
    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        const Quat& q = bodies_[i].orient;
        cache[i].ax = rotateVec(q, {1.0f, 0.0f, 0.0f});
        cache[i].ay = rotateVec(q, {0.0f, 1.0f, 0.0f});
        cache[i].az = rotateVec(q, {0.0f, 0.0f, 1.0f});
        cache[i].props = bodyProps(bodies_[i].kind);
    }
    auto mulInvI = [](const BodyCache& bc, const Vec3& v) -> Vec3 {
        float lx = dot(v, bc.ax) * bc.props.invInertiaLocal.x;
        float ly = dot(v, bc.ay) * bc.props.invInertiaLocal.y;
        float lz = dot(v, bc.az) * bc.props.invInertiaLocal.z;
        return bc.ax * lx + bc.ay * ly + bc.az * lz;
    };

    // Pre-compute effective masses, lever arms, inertia-scaled Jacobians, bias, and audio
    for (auto& c : contacts_) {
        MedalBody& a = bodies_[c.bodyA];
        const BodyCache& bcA = cache[c.bodyA];
        c.rA = c.point - a.pos;

        Vec3 vA = a.vel + cross(a.angVel, c.rA);
        Vec3 vB = c.surfaceVel;

        float invMassSum = bcA.props.invMass;
        c.invIA_rAxN = mulInvI(bcA, cross(c.rA, c.normal));
        c.invIA_rAxT1 = mulInvI(bcA, cross(c.rA, c.t1));
        c.invIA_rAxT2 = mulInvI(bcA, cross(c.rA, c.t2));

        float angN = dot(cross(c.invIA_rAxN, c.rA), c.normal);
        float angT1 = dot(cross(c.invIA_rAxT1, c.rA), c.t1);
        float angT2 = dot(cross(c.invIA_rAxT2, c.rA), c.t2);

        if (c.bodyB >= 0) {
            MedalBody& b = bodies_[c.bodyB];
            const BodyCache& bcB = cache[c.bodyB];
            c.rB = c.point - b.pos;
            vB = b.vel + cross(b.angVel, c.rB);
            invMassSum += bcB.props.invMass;
            c.invIB_rBxN = mulInvI(bcB, cross(c.rB, c.normal));
            c.invIB_rBxT1 = mulInvI(bcB, cross(c.rB, c.t1));
            c.invIB_rBxT2 = mulInvI(bcB, cross(c.rB, c.t2));
            angN += dot(cross(c.invIB_rBxN, c.rB), c.normal);
            angT1 += dot(cross(c.invIB_rBxT1, c.rB), c.t1);
            angT2 += dot(cross(c.invIB_rBxT2, c.rB), c.t2);
        }

        c.effMassN = 1.0f / std::max(1e-7f, invMassSum + angN);
        c.effMassT1 = 1.0f / std::max(1e-7f, invMassSum + angT1);
        c.effMassT2 = 1.0f / std::max(1e-7f, invMassSum + angT2);

        float vn = dot(vA - vB, c.normal);
        if (c.pen > 0.0f) {
            // Use gentle Baumgarte on vertical coin-coin stacks so split-impulse corrects micro-overlap
            // without injecting spurious tilt torque into tall 14-layer brick-bonded coin towers!
            float baum = (c.bodyB >= 0 && std::abs(c.normal.y) >= 0.78f) ? 0.06f : kBaumgarte;
            float posBias = (c.pen > kSlop) ? std::min(kMaxBiasVel, (baum / dt) * (c.pen - kSlop)) : 0.0f;
            float bounceBias = (vn < -kBounceThreshold) ? (-c.restitution * vn) : 0.0f;
            c.bias = std::max(posBias, bounceBias);
        } else {
            // Speculative contact: allow approach up to specGap / dt, then arrest before penetrating
            c.bias = -(c.specGap / dt);
        }

        // Emit crisp tactile collision audio for meaningful impacts
        float impactSpeed = -vn;
        if (c.audioEligible && c.pen > 0.0f && impactSpeed > 0.22f && a.audioCooldown <= 0.0f) {
            emitAudio(c.audioKind, impactSpeed, c.point.x);
            a.audioCooldown = 0.048f;
            if (c.bodyB >= 0) {
                bodies_[c.bodyB].audioCooldown = 0.048f;
            }
        }
    }

    // 1. Symmetric Sequential Impulse (Projected Gauss-Seidel) — odd count ends bottom-to-top!
    const int nContacts = static_cast<int>(contacts_.size());
    const int totalIters = kSolverIterations + 7;  // 15 iterations: rock-solid 14-layer brick-bonded tower!
    for (int iter = 0; iter < totalIters; ++iter) {
        bool forward = (iter % 2 == 0);
        int start = forward ? 0 : (nContacts - 1);
        int end = forward ? nContacts : -1;
        int step = forward ? 1 : -1;

        for (int ci = start; ci != end; ci += step) {
            ContactConstraint& c = contacts_[ci];
            MedalBody& a = bodies_[c.bodyA];
            const float invMA = cache[c.bodyA].props.invMass;

            MedalBody* bPtr = (c.bodyB >= 0) ? &bodies_[c.bodyB] : nullptr;
            const float invMB = (bPtr != nullptr) ? cache[c.bodyB].props.invMass : 0.0f;

            // Normal impulse
            Vec3 vA = a.vel + cross(a.angVel, c.rA);
            Vec3 vB = (bPtr != nullptr) ? (bPtr->vel + cross(bPtr->angVel, c.rB)) : c.surfaceVel;
            float vn = dot(vA - vB, c.normal);
            float dLambdaN = c.effMassN * (c.bias - vn);
            float oldAccumN = c.accumN;
            c.accumN = std::max(0.0f, oldAccumN + dLambdaN);
            dLambdaN = c.accumN - oldAccumN;

            if (std::abs(dLambdaN) > 1e-9f) {
                Vec3 impN = c.normal * dLambdaN;
                a.vel = a.vel + impN * invMA;
                a.angVel = a.angVel + c.invIA_rAxN * dLambdaN;
                if (bPtr != nullptr) {
                    bPtr->vel = bPtr->vel - impN * invMB;
                    bPtr->angVel = bPtr->angVel - c.invIB_rBxN * dLambdaN;
                }
            }

            // Coulomb friction impulses along t1 & t2
            vA = a.vel + cross(a.angVel, c.rA);
            vB = (bPtr != nullptr) ? (bPtr->vel + cross(bPtr->angVel, c.rB)) : c.surfaceVel;
            Vec3 rv = vA - vB;

            float maxF = c.friction * c.accumN;

            float dT1 = -dot(rv, c.t1) * c.effMassT1;
            float dT2 = -dot(rv, c.t2) * c.effMassT2;
            float newT1 = c.accumT1 + dT1;
            float newT2 = c.accumT2 + dT2;
            float magSq = newT1 * newT1 + newT2 * newT2;
            if (magSq > maxF * maxF && magSq > 1e-14f) {
                float scale = maxF / std::sqrt(magSq);
                newT1 *= scale;
                newT2 *= scale;
            }
            float applyT1 = newT1 - c.accumT1;
            float applyT2 = newT2 - c.accumT2;
            c.accumT1 = newT1;
            c.accumT2 = newT2;

            if (std::abs(applyT1) > 1e-9f || std::abs(applyT2) > 1e-9f) {
                Vec3 impF = c.t1 * applyT1 + c.t2 * applyT2;
                a.vel = a.vel + impF * invMA;
                a.angVel = a.angVel + c.invIA_rAxT1 * applyT1 + c.invIA_rAxT2 * applyT2;
                if (bPtr != nullptr) {
                    bPtr->vel = bPtr->vel - impF * invMB;
                    bPtr->angVel = bPtr->angVel - c.invIB_rBxT1 * applyT1 - c.invIB_rBxT2 * applyT2;
                }
            }
        }
    }

    // 2. Bottom-Up Vertical + Back-to-Front Horizontal Shock Propagation (2 sweeps)
    //    Propagates vertical support up tall towers AND horizontal push force across coin carpets!
    for (int sweep = 0; sweep < 2; ++sweep) {
        for (int ci = 0; ci < nContacts; ++ci) {
            const ContactConstraint& c = contacts_[ci];
            float targetVn = (c.pen > 0.0f) ? 0.0f : -(c.specGap / dt);

            if (std::abs(c.normal.y) >= 0.80f) {
                MedalBody& a = bodies_[c.bodyA];
                if (c.bodyB < 0) {
                    // Only clamp linear COM vertical velocity when COM is actually over the supporting deck;
                    // overhanging coins past the front lip, pusher edge, or side gutters tip freely via rotational PGS!
                    bool overUpper = (a.pos.y >= kUpperDeckY - 0.004f) &&
                                     (a.pos.z <= pusherFrontZ_ - 0.001f) &&
                                     (std::abs(a.pos.x) <= kUpperDeckHalfWidth - 0.001f);
                    bool overLower = (a.pos.y < kUpperDeckY - 0.004f) &&
                                     (a.pos.z <= kPayoutLipZ - 0.001f) &&
                                     (std::abs(a.pos.x) <= kLowerDeckHalfWidth - 0.001f);
                    if (overUpper || overLower) {
                        float vn = dot(a.vel - c.surfaceVel, c.normal);
                        if (vn < targetVn) {
                            a.vel = a.vel + c.normal * (targetVn - vn);
                        }
                    }
                } else {
                    MedalBody& b = bodies_[c.bodyB];
                    float vn = dot(a.vel - b.vel, c.normal);
                    if (vn < targetVn) {
                        if (a.pos.y <= b.pos.y) {
                            b.vel = b.vel - c.normal * (targetVn - vn);
                        } else {
                            a.vel = a.vel + c.normal * (targetVn - vn);
                        }
                    }
                }
            } else if (std::abs(c.normal.z) >= 0.55f && c.pen > 0.0f) {
                // Back-to-front horizontal push wave propagation (rear wall & pusher front face -> coin carpet!)
                MedalBody& a = bodies_[c.bodyA];
                if (c.bodyB < 0) {
                    if (c.normal.z > 0.5f) {
                        float vn = dot(a.vel - c.surfaceVel, c.normal);
                        if (vn < 0.0f) {
                            a.vel = a.vel + c.normal * (-vn);
                        }
                    }
                } else {
                    MedalBody& b = bodies_[c.bodyB];
                    float vn = dot(a.vel - b.vel, c.normal);
                    if (vn < 0.0f) {
                        // Drive the forward-most coin along +Z so multi-row carpets transfer push crisply
                        if (a.pos.z <= b.pos.z) {
                            b.vel = b.vel - c.normal * (0.90f * (-vn));
                            a.vel = a.vel + c.normal * (0.10f * (-vn));
                        } else {
                            a.vel = a.vel + c.normal * (0.90f * (-vn));
                            b.vel = b.vel - c.normal * (0.10f * (-vn));
                        }
                    }
                }
            }
        }
    }

    // 3. Bottom-Up & Back-to-Front Split-Impulse Positional Stabilization (zero velocity injection!)
    std::array<Vec3, MAX_MEDALS> posCorr{};
    for (int sweep = 0; sweep < 4; ++sweep) {
        for (int ci = 0; ci < nContacts; ++ci) {
            const ContactConstraint& c = contacts_[ci];
            Vec3 dA = posCorr[c.bodyA];
            Vec3 dB = (c.bodyB >= 0) ? posCorr[c.bodyB] : Vec3{};
            float remainingPen = c.pen - dot(dA - dB, c.normal);
            if (remainingPen <= kSlop) continue;

            float relax = (c.bodyB < 0) ? 0.85f : 0.65f;
            float corr = std::min(0.0028f, relax * (remainingPen - kSlop));
            if (c.bodyB < 0) {
                posCorr[c.bodyA] = posCorr[c.bodyA] + c.normal * corr;
            } else {
                const MedalBody& a = bodies_[c.bodyA];
                const MedalBody& b = bodies_[c.bodyB];
                if (std::abs(c.normal.y) > 0.78f) {
                    // Pure bottom-up projection: never drive the lower coin into the deck below it
                    if (a.pos.y <= b.pos.y) {
                        posCorr[c.bodyB] = posCorr[c.bodyB] - c.normal * corr;
                    } else {
                        posCorr[c.bodyA] = posCorr[c.bodyA] + c.normal * corr;
                    }
                } else {
                    float wA = cache[c.bodyA].props.invMass;
                    float wB = cache[c.bodyB].props.invMass;
                    // Bias forward (+Z) propagation across compressed horizontal rows
                    if (std::abs(c.normal.z) > 0.45f) {
                        if (a.pos.z <= b.pos.z) {
                            wA *= 0.15f;
                        } else {
                            wB *= 0.15f;
                        }
                    }
                    float wSum = wA + wB;
                    if (wSum > 1e-9f) {
                        float invSum = 1.0f / wSum;
                        posCorr[c.bodyA] = posCorr[c.bodyA] + c.normal * (corr * wA * invSum);
                        posCorr[c.bodyB] = posCorr[c.bodyB] - c.normal * (corr * wB * invSum);
                    }
                }
            }
        }
    }
    // Static-friction horizontal carry through vertical coin stacks (bottom-to-top):
    // When horizontal split-impulse slides a lower coin forward on the deck, coins genuinely resting
    // flat atop it ride with it cohesively until the front columns overhang the payout lip and unzip!
    for (int ci = 0; ci < nContacts; ++ci) {
        const ContactConstraint& c = contacts_[ci];
        if (c.bodyB < 0 || std::abs(c.normal.y) < 0.85f || c.accumN <= 0.0f) continue;
        int lowerIdx = (bodies_[c.bodyA].pos.y <= bodies_[c.bodyB].pos.y) ? c.bodyA : c.bodyB;
        int upperIdx = (lowerIdx == c.bodyA) ? c.bodyB : c.bodyA;
        const MedalBody& lower = bodies_[lowerIdx];
        const MedalBody& upper = bodies_[upperIdx];
        // Only carry when lower coin is still supported on deck (not overhanging front lip!)
        if (lower.pos.y < -0.002f || lower.pos.z > kPayoutLipZ - 0.004f) continue;
        if (upper.pos.y < lower.pos.y + 0.0008f) continue;
        const Vec3& lc = posCorr[lowerIdx];
        if (lc.x * lc.x + lc.z * lc.z > 1e-12f) {
            // Take strongest directional carry from supporting coins without double-adding
            if (std::abs(lc.z) > std::abs(posCorr[upperIdx].z)) {
                posCorr[upperIdx].z += (lc.z - posCorr[upperIdx].z) * 0.86f;
            }
            if (std::abs(lc.x) > std::abs(posCorr[upperIdx].x)) {
                posCorr[upperIdx].x += (lc.x - posCorr[upperIdx].x) * 0.86f;
            }
        }
    }

    // Final static-environment clamp pass so no dynamic push ever embeds a coin into a stainless deck
    for (int ci = 0; ci < nContacts; ++ci) {
        const ContactConstraint& c = contacts_[ci];
        if (c.bodyB >= 0) break;  // contacts_ is sorted with bodyB < 0 first
        float remainingPen = c.pen - dot(posCorr[c.bodyA], c.normal);
        if (remainingPen > kSlop) {
            posCorr[c.bodyA] = posCorr[c.bodyA] + c.normal * std::min(0.004f, remainingPen - kSlop);
        }
    }
    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        float cLenSq = lengthSq(posCorr[i]);
        if (cLenSq > 0.006f * 0.006f) {
            posCorr[i] = posCorr[i] * (0.006f / std::sqrt(cLenSq));
        }
        bodies_[i].pos = bodies_[i].pos + posCorr[i];
    }
}

void MedalWorld::checkZonesAndPayouts(float dt) {
    for (int i = 0; i < MAX_MEDALS; ++i) {
        MedalBody& b = bodies_[i];
        if (!b.active) continue;

        // 1. Upper Backboard START Checker Gate
        if (!b.passedChecker && !b.paidOut && !isCandyRoll(b.kind)) {
            if (std::abs(b.pos.x) <= kCheckerHalfWidth &&
                b.pos.y >= kCheckerMinY && b.pos.y <= kCheckerMaxY &&
                b.pos.z >= kCheckerMinZ && b.pos.z <= kCheckerMaxZ) {
                b.passedChecker = true;
                ++frameCheckerHits_;
                queuedSpins_ = std::min(queuedSpins_ + 1, 8);
                emitAudio(MedalAudioEvent::kCheckerWin, 1.0f, b.pos.x);
            }
        }

        // 2. Front Payout Tray vs Side House Gutter drain (y < -0.045 m)
        if (!b.paidOut && b.pos.y < kPayoutScoreY) {
            bool isFrontPayout = (b.pos.z >= 0.148f && std::abs(b.pos.x) <= kCabinetHalfWidth + 0.008f);
            if (isFrontPayout) {
                int32_t value = medalValue(b.kind);
                credits_ += value;
                totalPaidOut_ += value;
                framePayoutMedals_ += value;
                framePayoutCount_ += 1;
                emitAudio(
                    MedalAudioEvent::kPayoutDrop,
                    isCandyRoll(b.kind) ? 1.0f : 0.72f,
                    b.pos.x
                );
                // Keep front-payout medals alive briefly so players watch them tumble past the
                // brushed stainless apron and clatter onto the bright lower payout catch tray!
                b.paidOut = true;
                b.postPayoutTimer = 0.0f;
            } else {
                // Side house gutter drains out of sight immediately
                b.active = false;
            }
        } else if (b.paidOut) {
            b.postPayoutTimer += dt;
            // Despawn only if fallen past hard floor, or candy rolls after landing cleanly in tray
            if (b.pos.y < kPayoutDespawnY || (isCandyRoll(b.kind) && b.postPayoutTimer >= 1.6f)) {
                b.active = false;
            }
        }
    }

    // Keep up to 22 gleaming settled coins resting visibly in the lower payout tray;
    // smoothly retire the oldest settled tray coin when newly paid-out medals fill the tray!
    constexpr int kMaxRestingTrayCoins = 22;
    int trayCount = 0;
    int oldestTrayIdx = -1;
    float oldestTrayTime = -1.0f;
    for (int i = 0; i < MAX_MEDALS; ++i) {
        const MedalBody& b = bodies_[i];
        if (!b.active || !b.paidOut) continue;
        ++trayCount;
        if (b.postPayoutTimer > oldestTrayTime) {
            oldestTrayTime = b.postPayoutTimer;
            oldestTrayIdx = i;
        }
    }
    if (trayCount > kMaxRestingTrayCoins && oldestTrayIdx >= 0) {
        bodies_[oldestTrayIdx].active = false;
    }
}

void MedalWorld::emitAudio(uint8_t kind, float impactSpeed, float posX) {
    MedalAudioEvent ev{};
    ev.impactSpeed = clampf(impactSpeed, 0.0f, 5.0f);
    ev.panX = clampf(posX / kCabinetHalfWidth, -1.0f, 1.0f);
    ev.kind = kind;

    if (static_cast<int>(audioEvents_.size()) < kMaxAudioEvents) {
        audioEvents_.push_back(ev);
        return;
    }

    // Priority events (PayoutDrop, CheckerWin, JackpotFanfare) displace low-priority clinks
    if (kind >= MedalAudioEvent::kPayoutDrop) {
        for (auto& existing : audioEvents_) {
            if (existing.kind < MedalAudioEvent::kPayoutDrop) {
                existing = ev;
                return;
            }
        }
    }
}

int MedalWorld::drainAudioEvents(MedalAudioEvent* out, int maxEvents) {
    if (out == nullptr || maxEvents <= 0 || audioEvents_.empty()) {
        if (maxEvents > 0 && out != nullptr) {
            audioEvents_.clear();
        }
        return 0;
    }
    int count = std::min(maxEvents, static_cast<int>(audioEvents_.size()));
    for (int i = 0; i < count; ++i) {
        out[i] = audioEvents_[i];
    }
    audioEvents_.erase(audioEvents_.begin(), audioEvents_.begin() + count);
    return count;
}

int MedalWorld::readBodies(float* outBuffer, int maxBodies) const {
    if (outBuffer == nullptr || maxBodies <= 0) return 0;
    int written = 0;
    for (int i = 0; i < MAX_MEDALS && written < maxBodies; ++i) {
        const MedalBody& b = bodies_[i];
        if (!b.active) continue;
        float* dst = outBuffer + written * kFloatsPerBody;
        dst[0] = b.pos.x;
        dst[1] = b.pos.y;
        dst[2] = b.pos.z;
        dst[3] = b.orient.x;
        dst[4] = b.orient.y;
        dst[5] = b.orient.z;
        dst[6] = b.orient.w;
        // Pack kind (low 2 bits) + persistent visualVariant (bits 2..3) for 4-design/patina individuality!
        uint8_t packedKind = static_cast<uint8_t>((static_cast<uint8_t>(b.kind) & 3u) | ((b.visualVariant & 3u) << 2));
        dst[7] = static_cast<float>(packedKind);
        ++written;
    }
    return written;
}

MedalTelemetry MedalWorld::telemetry() const {
    MedalTelemetry t{};
    t.credits = credits_;
    t.totalDropped = totalDropped_;
    t.totalPaidOut = totalPaidOut_;
    t.framePayoutMedals = framePayoutMedals_;
    t.framePayoutCount = framePayoutCount_;
    t.frameCheckerHits = frameCheckerHits_;
    t.jackpotPool = jackpotPool_;
    t.pusherZ = pusherFrontZ_;
    t.slotDigit0 = slotDigits_[0];
    t.slotDigit1 = slotDigits_[1];
    t.slotDigit2 = slotDigits_[2];
    t.slotPhase = slotPhase_;
    t.slotGlow = slotGlow_;

    int32_t active = 0;
    int32_t towerRem = 0;
    for (int i = 0; i < MAX_MEDALS; ++i) {
        if (!bodies_[i].active) continue;
        ++active;
        if (bodies_[i].isTowerMember && !bodies_[i].paidOut && bodies_[i].pos.y > -0.010f) {
            ++towerRem;
        }
    }
    t.activeBodies = active;
    t.towerRemainingCount = towerRem;
    return t;
}

float MedalWorld::randUniform(float lo, float hi) {
    std::uniform_real_distribution<float> dist(lo, hi);
    return dist(rng_);
}

int MedalWorld::randInt(int lo, int hi) {
    std::uniform_int_distribution<int> dist(lo, hi);
    return dist(rng_);
}

}  // namespace vzone
