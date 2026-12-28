#include "board_layout.hpp"

#include <cmath>

namespace vzone {

namespace {

void addArc(
    std::vector<RailSegment>& rails,
    float cx,
    float cy,
    float radius,
    float startDeg,
    float endDeg,
    int segments,
    float halfThickness,
    float restitution,
    float friction,
    RailKind kind
) {
    for (int i = 0; i < segments; ++i) {
        float t0 = static_cast<float>(i) / static_cast<float>(segments);
        float t1 = static_cast<float>(i + 1) / static_cast<float>(segments);
        float a0 = (startDeg + (endDeg - startDeg) * t0) * constants::kPi / 180.0f;
        float a1 = (startDeg + (endDeg - startDeg) * t1) * constants::kPi / 180.0f;
        RailSegment seg;
        seg.ax = cx + radius * std::cos(a0);
        seg.ay = cy + radius * std::sin(a0);
        seg.bx = cx + radius * std::cos(a1);
        seg.by = cy + radius * std::sin(a1);
        seg.halfThickness = halfThickness;
        seg.restitution = restitution;
        seg.friction = friction;
        seg.kind = kind;
        rails.push_back(seg);
    }
}

void addSegment(
    std::vector<RailSegment>& rails,
    float ax,
    float ay,
    float bx,
    float by,
    float halfThickness,
    float restitution,
    float friction,
    RailKind kind
) {
    RailSegment seg;
    seg.ax = ax;
    seg.ay = ay;
    seg.bx = bx;
    seg.by = by;
    seg.halfThickness = halfThickness;
    seg.restitution = restitution;
    seg.friction = friction;
    seg.kind = kind;
    rails.push_back(seg);
}

void addPin(std::vector<BrassPin>& pins, float x, float y, PinGroup group, float tiltZ = 0.015f) {
    BrassPin p;
    p.x = x;
    p.y = y;
    p.baseX = x;
    p.baseY = y;
    p.tiltZ = tiltZ;
    p.group = group;
    pins.push_back(p);
}

void addPinPair(std::vector<BrassPin>& pins, float absX, float y, PinGroup group, float tiltZ = 0.015f) {
    addPin(pins, -absX, y, group, tiltZ);
    addPin(pins, +absX, y, group, tiltZ);
}

void addDigipachiOuterFrameAndRightHighway(BoardLayout& board) {
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // Outer steel rail & right-highway outer boundary
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    addArc(board.rails, cx, cy, rOut, 180.0f, 0.0f, 52, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    addSegment(board.rails, rOut, cy, 0.197f, 0.285f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.197f, 0.285f, 0.193f, 0.220f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.193f, 0.220f, 0.182f, 0.145f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);

    // Inner steel launch rail + one-way flap at 132 deg
    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    {
        float aTip = 132.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.006f;
        flap.by = ty - 0.011f;
        flap.halfThickness = 0.0015f;
        flap.restitution = 0.25f;
        flap.friction = 0.30f;
        flap.kind = RailKind::OneWayFlap;
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    // Lower collector gutter walls -> Center Out (0.0, 0.056)
    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.24f, 0.12f, RailKind::GutterWall);
    addSegment(board.rails, 0.182f, 0.145f, 0.022f, 0.058f, 0.0020f, 0.18f, 0.14f, RailKind::GutterWall);
    addSegment(board.rails, -0.028f, 0.032f, 0.028f, 0.032f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // Top pitched arch roof of Center LCD Frame + solid Right Divider Wall
    addSegment(board.rails, -0.088f, 0.422f, 0.0f, 0.438f, 0.0018f, 0.34f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.438f, 0.088f, 0.422f, 0.0018f, 0.34f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.088f, 0.422f, 0.088f, 0.195f, 0.0018f, 0.16f, 0.055f, RailKind::YakumonoAcrylic);

    // Upper-Right Curved Polycarbonate Intake Hood (1:1 with plastic_guides::kDigipachiRightIntakeHood)
    for (int i = 0; i < 6; ++i) {
        const Vec2& p0 = plastic_guides::kDigipachiRightIntakeHood[i];
        const Vec2& p1 = plastic_guides::kDigipachiRightIntakeHood[i + 1];
        addSegment(board.rails, p0.x, p0.y, p1.x, p1.y, 0.0016f, 0.15f, 0.045f, RailKind::YakumonoAcrylic);
    }

    // Enclosed Right-Highway molded polycarbonate side chute wings
    addSegment(board.rails, 0.088f, 0.396f, 0.119f, 0.358f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.119f, 0.358f, 0.088f, 0.334f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.195f, 0.264f, 0.163f, 0.236f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.163f, 0.236f, 0.193f, 0.220f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.088f, 0.264f, 0.123f, 0.236f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.123f, 0.236f, 0.088f, 0.218f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.088f, 0.195f, 0.101f, 0.154f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.191f, 0.200f, 0.153f, 0.162f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.153f, 0.162f, 0.182f, 0.145f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);

    // Center Heso pocket cup housing at (0.0, 0.132)
    addSegment(board.rails, -0.0142f, 0.140f, -0.0142f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0142f, 0.140f, 0.0142f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0142f, 0.122f, 0.0142f, 0.122f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // Parked V-Gate indicator at Right Denchu hub
    board.vGate.pivotX = 0.144f;
    board.vGate.pivotY = 0.232f;
    board.vGate.armLength = 0.012f;
    board.vGate.halfThickness = 0.0016f;
    board.vGate.angularFreq = 2.0f;
    board.vGate.maxAngle = 0.55f;

    // Shared Digipachi pockets (LeftSide pocket(s) added per layout!)
    board.pockets.push_back({0.0f, 0.132f, 0.0110f, 0.0125f, 0.140f, 3, PocketKind::Heso});
    board.pockets.push_back({0.148f, 0.352f, 0.0120f, 0.0360f, 0.352f, 0, PocketKind::ThroughGate});
    board.pockets.push_back({0.144f, 0.228f, 0.0145f, 0.0175f, 0.236f, 2, PocketKind::RightDenchu});
    board.pockets.push_back({0.126f, 0.142f, 0.0250f, 0.0270f, 0.150f, 15, PocketKind::RightAttacker});
    board.pockets.push_back({0.0f, 0.056f, 0.0195f, 0.0220f, 0.072f, 0, PocketKind::Out});

    // Dedicated Right-Shooting Highway guide pins
    addPin(board.pins, 0.122f, 0.330f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.158f, 0.326f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.138f, 0.302f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.116f, 0.284f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.144f, 0.272f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.112f, 0.200f, PinGroup::RightRoute, 0.015f);
    addPin(board.pins, 0.160f, 0.204f, PinGroup::RightRoute, 0.015f);
}

void addPocketCup(std::vector<RailSegment>& rails, float cx, float cy, float halfW = 0.0115f, float topDy = 0.0075f, float botDy = 0.0080f) {
    addSegment(rails, cx - halfW, cy + topDy, cx - halfW, cy - botDy, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(rails, cx + halfW, cy + topDy, cx + halfW, cy - botDy, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(rails, cx - halfW, cy - botDy, cx + halfW, cy - botDy, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);
}

}  // namespace

BoardLayout createStandardVZoneBoard() {
    BoardLayout board;
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // -------------------------------------------------------------------------
    // 1. OUTER STEEL RAIL (外レール) & RIGHT-SHOOTING HIGHWAY OUTER BOUNDARY
    //    Calibrated launch separation: rOut = 0.2020, rIn = 0.1848, halfT = 0.0016
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    // Top circular dome from 180 deg (left) over crown to 0 deg (right edge x=+0.202, y=0.335)
    addArc(board.rails, cx, cy, rOut, 180.0f, 0.0f, 52, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    // Outer Right Curved Rail descending cleanly along x ~ +0.194 down to (+0.182, 0.145)
    addSegment(board.rails, rOut, cy, 0.197f, 0.285f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.197f, 0.285f, 0.193f, 0.220f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.193f, 0.220f, 0.182f, 0.145f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);

    // -------------------------------------------------------------------------
    // 2. INNER STEEL RAIL (内レール): Smooth 22-segment concentric channel to 132 deg
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);

    // Return-prevention one-way flap (返しゴム) angled at inner rail exit (132 deg)
    {
        float aTip = 132.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.006f;
        flap.by = ty - 0.011f;
        flap.halfThickness = 0.0015f;
        flap.restitution = 0.25f;
        flap.friction = 0.30f;
        flap.kind = RailKind::OneWayFlap;
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    // -------------------------------------------------------------------------
    // 3. LOWER COLLECTOR GUTTER WALLS (底面アウト誘導レール) -> Center Out (0.0, 0.056)
    // -------------------------------------------------------------------------
    // Bottom-left sloped collector rail (steep ~15 deg, wide clearance under LeftSide pocket)
    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.24f, 0.12f, RailKind::GutterWall);
    // Bottom-right sloped collector rail from (+0.182, 0.145) -> (+0.022, 0.058)
    addSegment(board.rails, 0.182f, 0.145f, 0.022f, 0.058f, 0.0020f, 0.18f, 0.14f, RailKind::GutterWall);
    // Safety floor below Center Out
    addSegment(board.rails, -0.028f, 0.032f, 0.028f, 0.032f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // -------------------------------------------------------------------------
    // 4. CENTER LCD CHAMBER, MOLDED POLYCARBONATE PLASTIC GUIDES & CURVED 3D STAGE
    //    (RailKind::YakumonoAcrylic, kind = 2, dampened polycarbonate e = 0.14..0.22)
    //    Seals LCD glass (x in [-0.088, +0.084], y in [0.232, 0.425]) completely so
    //    balls NEVER cross the LCD, frames Left Bukkomi / Left Warp -> Curved 3D Stage,
    //    and encloses the Right-Shooting Highway with curved polycarbonate intake & side chutes!
    // -------------------------------------------------------------------------
    // Top pitched arch roof of Center LCD Frame: (-0.088, 0.422) -> (0.0, 0.438) -> (+0.088, 0.422)
    // Preserve exact left/crown roof calibration so Bukkomi (0.50) & Ten (0.70) deflect cleanly!
    addSegment(board.rails, -0.088f, 0.422f, 0.0f, 0.438f, 0.0018f, 0.34f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.438f, 0.088f, 0.422f, 0.0018f, 0.34f, 0.06f, RailKind::YakumonoAcrylic);

    // Upper-left wall of Center LCD Frame down to Left Warp Gate top (y = 0.282)
    addSegment(board.rails, -0.088f, 0.422f, -0.088f, 0.282f, 0.0018f, 0.34f, 0.07f, RailKind::YakumonoAcrylic);

    // Left Warp Gate chute ceiling + horizontal LCD bottom bezel (seals LCD at y >= 0.234)
    addSegment(board.rails, -0.088f, 0.282f, -0.056f, 0.234f, 0.0016f, 0.24f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.056f, 0.234f, 0.088f, 0.234f, 0.0016f, 0.24f, 0.05f, RailKind::YakumonoAcrylic);

    // Left Warp Gate floor (y = 0.256) sloping cleanly onto left edge of Curved Stage (-0.072, 0.214)
    addSegment(board.rails, -0.088f, 0.256f, -0.072f, 0.214f, 0.0016f, 0.22f, 0.045f, RailKind::YakumonoAcrylic);

    // Curved 3D Center Stage Deck: y = 0.214 at x = ±0.072 dipping gently to y = 0.200 at x = ±0.011
    // Central drop slot x in [-0.011, +0.011] with 12 mm vertical centering lips directly above Inochi & Heso!
    addSegment(board.rails, -0.072f, 0.214f, -0.042f, 0.206f, 0.0016f, 0.18f, 0.055f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.042f, 0.206f, -0.011f, 0.200f, 0.0016f, 0.18f, 0.055f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.011f, 0.200f, -0.011f, 0.188f, 0.0016f, 0.16f, 0.08f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.200f, 0.011f, 0.188f, 0.0016f, 0.16f, 0.08f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.200f, 0.042f, 0.206f, 0.0016f, 0.18f, 0.055f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.042f, 0.206f, 0.072f, 0.214f, 0.0016f, 0.18f, 0.055f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.072f, 0.214f, 0.088f, 0.220f, 0.0016f, 0.18f, 0.055f, RailKind::YakumonoAcrylic);

    // Solid continuous molded polycarbonate Right Divider Wall: (+0.088, 0.422) -> (+0.088, 0.195)
    // Low-restitution dampened polycarbonate (e = 0.16) cleanly separates Left Playfield from Right Highway!
    addSegment(board.rails, 0.088f, 0.422f, 0.088f, 0.195f, 0.0018f, 0.16f, 0.055f, RailKind::YakumonoAcrylic);

    // Upper-Right Curved Polycarbonate Plastic Ceiling/Intake Hood (e = 0.15, mu = 0.045)
    // Hugs flush inside the upper-right outer steel dome from 54 deg down into Through-Gate outer collar
    // and seals cleanly back to the outer rail at (+0.197, 0.335) so NO ball can bounce behind or kick left!
    for (int i = 0; i < 6; ++i) {
        const Vec2& p0 = plastic_guides::kDigipachiRightIntakeHood[i];
        const Vec2& p1 = plastic_guides::kDigipachiRightIntakeHood[i + 1];
        addSegment(board.rails, p0.x, p0.y, p1.x, p1.y, 0.0016f, 0.15f, 0.045f, RailKind::YakumonoAcrylic);
    }

    // Enclosed Right-Highway Molded Polycarbonate Inner & Outer Side Chute Wings (e = 0.15..0.16):
    // 1. Through-Gate inner molded polycarbonate cheek (closed cleanly into x = +0.088 divider wall; 54 mm throat!)
    addSegment(board.rails, 0.088f, 0.396f, 0.119f, 0.358f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.119f, 0.358f, 0.088f, 0.334f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    // 2. Mid-right outer molded polycarbonate Denchu wing (closed cleanly into outer right rail)
    addSegment(board.rails, 0.195f, 0.264f, 0.163f, 0.236f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.163f, 0.236f, 0.193f, 0.220f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    // 3. Mid-right inner molded polycarbonate Denchu wing (closed cleanly into x = +0.088 divider wall; 40 mm throat!)
    addSegment(board.rails, 0.088f, 0.264f, 0.123f, 0.236f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.123f, 0.236f, 0.088f, 0.218f, 0.0016f, 0.16f, 0.050f, RailKind::YakumonoAcrylic);
    // 4. Lower-right Attacker inner & outer molded polycarbonate chutes (>= 52 mm clear throat, 53 mm exit clearance
    //    above bottom-right collector rail when Attacker is closed; feeds >= 98% straight into Giant Attacker!)
    addSegment(board.rails, 0.088f, 0.195f, 0.101f, 0.154f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.191f, 0.200f, 0.153f, 0.162f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.153f, 0.162f, 0.182f, 0.145f, 0.0016f, 0.15f, 0.050f, RailKind::YakumonoAcrylic);

    // Center Heso (ヘソ) pocket cup housing at (0.0, 0.132)
    addSegment(board.rails, -0.0142f, 0.140f, -0.0142f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0142f, 0.140f, 0.0142f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0142f, 0.122f, 0.0142f, 0.122f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // Left Side general pocket cup (左一般入賞口) at (-0.128, 0.118)
    addSegment(board.rails, -0.140f, 0.126f, -0.140f, 0.110f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.116f, 0.126f, -0.116f, 0.110f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.140f, 0.110f, -0.116f, 0.110f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // -------------------------------------------------------------------------
    // 5. PARKED V-GATE (Visual indicator parked cleanly at Right Denchu hub)
    // -------------------------------------------------------------------------
    board.vGate.pivotX = 0.144f;
    board.vGate.pivotY = 0.232f;
    board.vGate.armLength = 0.012f;
    board.vGate.halfThickness = 0.0016f;
    board.vGate.angularFreq = 2.0f;
    board.vGate.maxAngle = 0.55f;

    // -------------------------------------------------------------------------
    // 6. WINDMILLS: Left Windmill (-0.132, 0.218) + Right Guide Spinner (+0.168, 0.275)
    // -------------------------------------------------------------------------
    Windmill leftMill;
    leftMill.x = -0.132f;
    leftMill.y = 0.218f;
    leftMill.radius = 0.0150f;
    leftMill.hubRadius = 0.0032f;
    leftMill.angle = 0.25f;
    board.windmills.push_back(leftMill);

    Windmill rightSpinner;
    rightSpinner.x = 0.168f;
    rightSpinner.y = 0.275f;
    rightSpinner.radius = 0.0115f;
    rightSpinner.hubRadius = 0.0028f;
    rightSpinner.angle = -0.25f;
    board.windmills.push_back(rightSpinner);

    // -------------------------------------------------------------------------
    // 7. POCKETS & SENSORS (Codes: 0=Heso, 1=VZone, 2=LeftSide, 3=RightSide,
    //    4=Out, 5=RightAttacker, 6=ThroughGate, 7=RightDenchu)
    // -------------------------------------------------------------------------
    // Center Heso (特図1スタート)
    board.pockets.push_back({0.0f, 0.132f, 0.0110f, 0.0125f, 0.140f, 3, PocketKind::Heso});
    // Left Side Pocket (一般入賞口)
    board.pockets.push_back({-0.128f, 0.118f, 0.0095f, 0.0105f, 0.126f, 4, PocketKind::LeftSide});
    // Station 1 — Through-Gate Sensor (スルー, NON-CAPTURING; full throat span x in [0.112, 0.184])
    board.pockets.push_back({0.148f, 0.352f, 0.0120f, 0.0360f, 0.352f, 0, PocketKind::ThroughGate});
    // Station 2 — Motorized Electric Tulip / Denchu (電チュー, open via setDenchuOpen)
    board.pockets.push_back({0.144f, 0.228f, 0.0145f, 0.0175f, 0.236f, 2, PocketKind::RightDenchu});
    // Station 3 — GIANT 58 mm Motorized Right Attacker (大アタッカー, open via setAttackerOpen)
    board.pockets.push_back({0.126f, 0.142f, 0.0250f, 0.0270f, 0.150f, 15, PocketKind::RightAttacker});
    // Center Out Pocket (アウト口: full 44mm collector funnel mouth catches fast gutter rollers cleanly!)
    board.pockets.push_back({0.0f, 0.056f, 0.0195f, 0.0220f, 0.072f, 0, PocketKind::Out});

    // -------------------------------------------------------------------------
    // 8. ASYMMETRIC MODERN JAPANESE BRASS PIN ARRAY (真鍮釘配列)
    //    All non-Inochi pin spacings >= 15.5 mm for ZERO saddle stalls!
    // -------------------------------------------------------------------------

    // A. 天釘 (Top dome crown pins above Center LCD pitched roof y = 0.438)
    //    Positioned so p=0.70 Ten-uchi strikes cleanly while p=0.92 Right-Shoot sails over cleanly!
    addPin(board.pins, 0.0f, 0.484f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.024f, 0.474f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.048f, 0.464f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.456f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.032f, 0.450f, PinGroup::Ten, 0.015f);

    // B. ブッコミ釘 (Upper-left Bukkomi cluster, x in [-0.172, -0.102], y in [0.365, 0.456])
    //    Top-right Bukkomi pin clears the 132-deg one-way flap tip (-0.1177, 0.4613) by >= 16.5 mm!
    addPin(board.pins, -0.102f, 0.456f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.128f, 0.448f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.106f, 0.436f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.132f, 0.428f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.108f, 0.412f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.136f, 0.404f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.156f, 0.388f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.122f, 0.384f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.166f, 0.368f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.140f, 0.366f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.110f, 0.366f, PinGroup::Bukkomi, 0.016f);

    // C. 左中段バラ釘 (Left mid-playfield & Left Warp approach toward y in [0.256, 0.282])
    addPin(board.pins, -0.158f, 0.338f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.130f, 0.328f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.106f, 0.320f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.162f, 0.300f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.136f, 0.292f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.112f, 0.292f, PinGroup::Scatter, 0.016f);

    // D. 左寄り釘 (Yori cluster above Left Windmill at (-0.132, 0.218))
    //    Biased slightly left of windmill hub so windmill spins CW and feeds balls right onto Michi!
    addPin(board.pins, -0.154f, 0.258f, PinGroup::Yori, 0.018f);
    addPin(board.pins, -0.134f, 0.256f, PinGroup::Yori, 0.018f);
    addPin(board.pins, -0.108f, 0.250f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.164f, 0.232f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.104f, 0.214f, PinGroup::Yori, 0.015f);

    // E. 左道釘 (Left Michi staggered diagonal nail run: >= 15.8 mm pitch everywhere, ZERO stalls!)
    //    Upper run guides balls from (-0.140, 0.184) smoothly down-right toward Center Inochi & Heso;
    //    lower staggered companion pins deflect spillovers rightward into the Heso approach!
    addPin(board.pins, -0.140f, 0.184f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.123f, 0.180f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.106f, 0.176f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.089f, 0.172f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.072f, 0.168f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.055f, 0.164f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.039f, 0.160f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.023f, 0.157f, PinGroup::Michi, 0.015f);

    // Staggered lower companion Michi row (~18-20 mm offset -> zero traps, gentle rightward bounce!)
    addPin(board.pins, -0.114f, 0.158f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.082f, 0.150f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.052f, 0.142f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.028f, 0.136f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.062f, 0.106f, PinGroup::Scatter, 0.012f);
    addPin(board.pins, -0.046f, 0.122f, PinGroup::Scatter, 0.012f);

    // Right-of-Heso guard nails (gently deflects stage spillovers back toward Heso & keeps left balls < x=+0.080)
    addPin(board.pins, 0.026f, 0.160f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.046f, 0.168f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.064f, 0.176f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.042f, 0.132f, PinGroup::Scatter, 0.012f);

    // F. 命釘 (Center Inochi start-gate pair directly above Center Heso)
    //    x = ±0.0074 (14.8 mm center-to-center -> 12.9 mm shaft clear gap)
    addPinPair(board.pins, 0.0074f, 0.156f, PinGroup::Inochi, 0.020f);

    // G. 右打ちルート誘導釘 (Dedicated Right-Shooting Highway guide pins, >= 16 mm pitch)
    //    Upper-right crown approach stays completely unobstructed above y = 0.395 so right-shot balls
    //    NEVER ricochet left back over the Center LCD pitched roof (y = 0.422..0.438).

    // Mid-right guide nails (y in [0.270, 0.335], >= 16 mm pitch) pacing the right-shoot stream smoothly
    addPin(board.pins, 0.122f, 0.330f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.158f, 0.326f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.138f, 0.302f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.116f, 0.284f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.144f, 0.272f, PinGroup::RightRoute, 0.016f);

    // Lower-right pacing nails above the Attacker funnel guiding right stream cleanly into Giant 58 mm Attacker
    addPin(board.pins, 0.112f, 0.200f, PinGroup::RightRoute, 0.015f);
    addPin(board.pins, 0.160f, 0.204f, PinGroup::RightRoute, 0.015f);

    return board;
}

BoardLayout BoardLayout::createFlagshipLayout() {
    return createStandardVZoneBoard();
}

BoardLayout BoardLayout::createHanemonoLayout() {
    BoardLayout board;
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // -------------------------------------------------------------------------
    // 1. OUTER STEEL RAIL (外レール) & LAUNCH CHANNEL (identical dome ballistics)
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    addArc(board.rails, cx, cy, rOut, 180.0f, 0.0f, 52, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    // Outer Right Curved Rail descending cleanly along right edge down to (+0.182, 0.100) symmetric with left!
    addSegment(board.rails, rOut, cy, 0.197f, 0.285f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.197f, 0.285f, 0.193f, 0.220f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.193f, 0.220f, 0.182f, 0.100f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);

    // -------------------------------------------------------------------------
    // 2. INNER STEEL RAIL (内レール) + RETURN-PREVENTION FLAP (返しゴム)
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);

    {
        float aTip = 132.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.006f;
        flap.by = ty - 0.011f;
        flap.halfThickness = 0.0015f;
        flap.restitution = 0.25f;
        flap.friction = 0.30f;
        flap.kind = RailKind::OneWayFlap;
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    // -------------------------------------------------------------------------
    // 3. LOWER COLLECTOR GUTTER WALLS -> Center Out (0.0, 0.056)
    // -------------------------------------------------------------------------
    // Symmetric lower collector gutter walls cleanly below BOTH 2-chucker pockets (y=0.100 -> 0.056, ZERO V-wedge traps!)
    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, 0.182f, 0.100f, 0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, -0.028f, 0.032f, 0.028f, 0.032f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // -------------------------------------------------------------------------
    // 4. CLASSIC HANEMONO CENTRAL YAKUMONO HOUSING, BRASS FUNNEL & 3-HOLE KRUUN
    //    Mechanical Wing Pivots: (-0.068, 0.372) & (+0.068, 0.372), length 0.036 m
    //    3-Hole Kruun Saucer: center (0.0, 0.258), radius R = 0.044 m
    // -------------------------------------------------------------------------
    board.leftWingPivot = {-0.068f, 0.372f};
    board.rightWingPivot = {0.068f, 0.372f};
    board.wingBladeLength = 0.036f;
    board.wingHalfThickness = 0.0020f;

    // Pitched top roof cap above wing gap: seals center when wings are closed (0 rad)
    // and splits top-dropped balls cleanly down onto the left/right mechanical wings!
    addSegment(board.rails, -0.060f, 0.412f, 0.0f, 0.430f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.430f, 0.060f, 0.412f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);

    // Outer left & right molded polycarbonate walls of central Yakumono chamber below wing pivots
    addSegment(board.rails, -0.068f, 0.372f, -0.068f, 0.198f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.068f, 0.372f, 0.068f, 0.198f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);

    // Angled bottom Yakumono bezel well below Kruun saucer (no flat horizontal stall ledge!)
    addSegment(board.rails, -0.068f, 0.198f, 0.0f, 0.206f, 0.0018f, 0.22f, 0.08f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.206f, 0.068f, 0.198f, 0.0018f, 0.22f, 0.08f, RailKind::YakumonoAcrylic);

    // Inner brass/polycarbonate funnel chute walls matching 3D Yakumono House exact coordinates (±0.025, 0.316)
    addSegment(board.rails, -0.065f, 0.365f, -0.025f, 0.316f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.065f, 0.365f, 0.025f, 0.316f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);

    // Upper-right curved polycarbonate shoulder guide hugging outer right dome (44 deg -> 0 deg):
    // smoothly channels high-power shots along the outer right shoulder without wild rebounds or trapping!
    for (int i = 0; i < 4; ++i) {
        const Vec2& p0 = plastic_guides::kHanemonoRightShoulderHood[i];
        const Vec2& p1 = plastic_guides::kHanemonoRightShoulderHood[i + 1];
        addSegment(board.rails, p0.x, p0.y, p1.x, p1.y, 0.0016f, 0.16f, 0.05f, RailKind::YakumonoAcrylic);
    }

    // Bottom Center 1-Chucker (ヘソ) pocket cup housing at (0.0, 0.132)
    addSegment(board.rails, -0.0146f, 0.140f, -0.0146f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0146f, 0.140f, 0.0146f, 0.122f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0146f, 0.122f, 0.0146f, 0.122f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // Left 2-Chucker Side Pocket cup housing at (-0.126, 0.134)
    addSegment(board.rails, -0.138f, 0.142f, -0.138f, 0.124f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.114f, 0.142f, -0.114f, 0.124f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.138f, 0.124f, -0.114f, 0.124f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // Right 2-Chucker Side Pocket cup housing at (+0.126, 0.134)
    addSegment(board.rails, 0.114f, 0.142f, 0.114f, 0.124f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.138f, 0.142f, 0.138f, 0.124f, 0.0016f, 0.26f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.114f, 0.124f, 0.138f, 0.124f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // -------------------------------------------------------------------------
    // 5. REAL 3D PHYSICAL 3-HOLE KRUUN SAUCER at (0.0, 0.258), R = 0.044 m
    //    3 holes at r = 0.024 m:
    //      Front-Center V-HOLE: (0.0, 0.234) [6 o'clock -> Physical V-Zone Jackpot]
    //      Upper-Left Out Hole: (-0.021, 0.270) [10 o'clock -> underside out chute]
    //      Upper-Right Out Hole: (+0.021, 0.270) [2 o'clock -> underside out chute]
    // -------------------------------------------------------------------------
    board.kruun.centerX = 0.0f;
    board.kruun.centerY = 0.258f;
    board.kruun.dishRadius = 0.044f;
    board.kruun.centerBossRadius = 0.0050f;
    board.kruun.vHole = {0.0f, 0.234f};
    board.kruun.vHoleRadius = 0.0092f;
    board.kruun.leftDrainHole = {-0.021f, 0.270f};
    board.kruun.rightDrainHole = {+0.021f, 0.270f};
    board.kruun.drainHoleRadius = 0.0078f;
    board.kruun.leftStageExit = {-0.014f, 0.088f};
    board.kruun.rightStageExit = {+0.014f, 0.088f};

    // Parked V-Gate indicator centered at top of Yakumono
    board.vGate.pivotX = 0.0f;
    board.vGate.pivotY = 0.340f;
    board.vGate.armLength = 0.012f;
    board.vGate.halfThickness = 0.0016f;
    board.vGate.angularFreq = 2.0f;
    board.vGate.maxAngle = 0.55f;

    // -------------------------------------------------------------------------
    // 6. SYMMETRIC TWIN WINDMILLS: (-0.134, 0.228) & (+0.134, 0.228)
    // -------------------------------------------------------------------------
    Windmill leftMill;
    leftMill.x = -0.134f;
    leftMill.y = 0.228f;
    leftMill.radius = 0.0145f;
    leftMill.hubRadius = 0.0032f;
    leftMill.angle = 0.25f;
    board.windmills.push_back(leftMill);

    Windmill rightMill;
    rightMill.x = 0.134f;
    rightMill.y = 0.228f;
    rightMill.radius = 0.0145f;
    rightMill.hubRadius = 0.0032f;
    rightMill.angle = -0.25f;
    board.windmills.push_back(rightMill);

    // -------------------------------------------------------------------------
    // 7. CLASSIC HANEMONO POCKETS (NO ThroughGate / Denchu / RightAttacker!)
    //    1-Chucker (Center Heso) -> +1 wing cycle
    //    2-Chucker (Left & Right Side Pockets) -> +2 wing cycles
    //    Center Out Pocket -> bottom drain
    // -------------------------------------------------------------------------
    board.pockets.push_back({0.0f, 0.132f, 0.0115f, 0.0130f, 0.140f, 5, PocketKind::Heso});
    board.pockets.push_back({-0.126f, 0.134f, 0.0100f, 0.0110f, 0.142f, 5, PocketKind::LeftSide});
    board.pockets.push_back({+0.126f, 0.134f, 0.0100f, 0.0110f, 0.142f, 5, PocketKind::RightSide});
    board.pockets.push_back({0.0f, 0.056f, 0.0165f, 0.0190f, 0.064f, 0, PocketKind::Out});

    // -------------------------------------------------------------------------
    // 8. SYMMETRIC CLASSIC HANEMONO BRASS NAIL ARRAY (真鍮釘配列)
    //    All non-Inochi pin spacings >= 16.0 mm, full sweep clearance around wings!
    // -------------------------------------------------------------------------

    // A. 天釘 (Top dome crown pins above Yakumono pitched roof y = 0.430)
    addPin(board.pins, 0.0f, 0.484f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.024f, 0.474f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.048f, 0.464f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.456f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.032f, 0.448f, PinGroup::Ten, 0.015f);

    // B. 左右ブッコミ釘 (Symmetric Bukkomi clusters)
    addPinPair(board.pins, 0.098f, 0.456f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.124f, 0.446f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.088f, 0.434f, PinGroup::Bukkomi, 0.018f);
    addPinPair(board.pins, 0.114f, 0.422f, PinGroup::Bukkomi, 0.018f);
    addPinPair(board.pins, 0.142f, 0.414f, PinGroup::Bukkomi, 0.018f);

    // C. 左右肩・羽根寄り釘 (Symmetric shoulder nails feeding open wings & side lanes)
    //    Clear of wing arc radius 0.036 around (±0.068, 0.372)!
    addPinPair(board.pins, 0.130f, 0.392f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.156f, 0.382f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.120f, 0.362f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.150f, 0.354f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.094f, 0.344f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.134f, 0.330f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.162f, 0.322f, PinGroup::Yori, 0.016f);

    // D. 中段サイドバラ釘 (Symmetric mid-playfield & twin-windmill approach)
    addPinPair(board.pins, 0.096f, 0.312f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.126f, 0.296f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.156f, 0.290f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.096f, 0.278f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.138f, 0.264f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.114f, 0.258f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.164f, 0.252f, PinGroup::Scatter, 0.015f);
    addPinPair(board.pins, 0.096f, 0.236f, PinGroup::Scatter, 0.015f);

    // E. 下段道釘 (Symmetric lower Michi rails guiding balls to twin 2-chuckers & center 1-chucker)
    addPinPair(board.pins, 0.154f, 0.194f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.128f, 0.188f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.098f, 0.182f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.074f, 0.176f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.052f, 0.168f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.032f, 0.162f, PinGroup::Michi, 0.015f);

    // Staggered lower companion row (>= 18 mm pitch)
    addPinPair(board.pins, 0.084f, 0.150f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.054f, 0.138f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.032f, 0.126f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.056f, 0.098f, PinGroup::Scatter, 0.012f);

    // F. 命釘 (Center 1-Chucker Heso Inochi pair: 15.6 mm center-to-center)
    addPinPair(board.pins, 0.0078f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 2: BOARD_MODE_OCEAN_WIDE
// Wide open long stadium-arch Michi + Twin Large 34mm Windmills + High Warp
// + Extra-Wide Flat-Curved Ocean Stage + 2 Left Side Bonus Pockets
// =============================================================================
BoardLayout BoardLayout::createOceanWideLayout() {
    BoardLayout board;
    addDigipachiOuterFrameAndRightHighway(board);

    // 1. Sealed Center LCD Left Wall + Higher Curved Left Warp (y = 0.305..0.332)
    addSegment(board.rails, -0.088f, 0.422f, -0.088f, 0.332f, 0.0018f, 0.32f, 0.07f, RailKind::YakumonoAcrylic);
    // High Warp ceiling chute + horizontal LCD bottom bezel (seals LCD cleanly at y >= 0.240)
    addSegment(board.rails, -0.088f, 0.332f, -0.062f, 0.308f, 0.0016f, 0.22f, 0.045f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.062f, 0.308f, -0.056f, 0.240f, 0.0016f, 0.22f, 0.045f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.056f, 0.240f, 0.088f, 0.240f, 0.0016f, 0.22f, 0.050f, RailKind::YakumonoAcrylic);
    // High Warp floor curving smoothly onto extra-wide Ocean Stage (-0.080, 0.218)
    addSegment(board.rails, -0.088f, 0.305f, -0.084f, 0.285f, 0.0016f, 0.20f, 0.040f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.084f, 0.285f, -0.080f, 0.218f, 0.0016f, 0.20f, 0.040f, RailKind::YakumonoAcrylic);

    // Extra-Wide Flat-Curved Ocean Stage: x in [-0.080, +0.080], y = 0.218 -> 0.204
    addSegment(board.rails, -0.080f, 0.218f, -0.046f, 0.210f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.046f, 0.210f, -0.011f, 0.204f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.011f, 0.204f, -0.011f, 0.192f, 0.0016f, 0.16f, 0.075f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.204f, 0.011f, 0.192f, 0.0016f, 0.16f, 0.075f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.204f, 0.046f, 0.210f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.046f, 0.210f, 0.080f, 0.218f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.080f, 0.218f, 0.088f, 0.222f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);

    // 2. Two Left Side Bonus Pockets: (-0.152, 0.162) & (-0.118, 0.112)
    addPocketCup(board.rails, -0.152f, 0.162f, 0.0110f, 0.0070f, 0.0080f);
    addPocketCup(board.rails, -0.118f, 0.112f, 0.0110f, 0.0070f, 0.0080f);
    board.pockets.push_back({-0.152f, 0.162f, 0.0092f, 0.0102f, 0.169f, 4, PocketKind::LeftSide});
    board.pockets.push_back({-0.118f, 0.112f, 0.0092f, 0.0102f, 0.119f, 4, PocketKind::LeftSide});

    // 3. Three Windmills: Large 34mm Upper Ocean Mill + Right Spinner + Large 34mm Lower Ocean Mill
    Windmill upperOceanMill;
    upperOceanMill.x = -0.146f;
    upperOceanMill.y = 0.258f;
    upperOceanMill.radius = 0.0170f;
    upperOceanMill.hubRadius = 0.0036f;
    upperOceanMill.angle = 0.18f;
    upperOceanMill.inertia = 2.0e-6f;
    board.windmills.push_back(upperOceanMill);

    Windmill rightSpinner;
    rightSpinner.x = 0.168f;
    rightSpinner.y = 0.275f;
    rightSpinner.radius = 0.0115f;
    rightSpinner.hubRadius = 0.0028f;
    rightSpinner.angle = -0.25f;
    board.windmills.push_back(rightSpinner);

    Windmill lowerOceanMill;
    lowerOceanMill.x = -0.104f;
    lowerOceanMill.y = 0.206f;
    lowerOceanMill.radius = 0.0170f;
    lowerOceanMill.hubRadius = 0.0036f;
    lowerOceanMill.angle = -0.40f;
    lowerOceanMill.inertia = 2.0e-6f;
    board.windmills.push_back(lowerOceanMill);

    // 4. Ocean-Wide Brass Pin Array (open airy Bukkomi wave + 11-pin Stadium Arch Michi)
    // A. Open Arch Ten Crown
    addPin(board.pins, 0.0f, 0.486f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.028f, 0.476f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.054f, 0.464f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.018f, 0.454f, PinGroup::Ten, 0.015f);

    // B. Airy Flowing Upper-Left Bukkomi Wave (>= 18 mm clearance from 132-deg flap tip)
    addPin(board.pins, -0.101f, 0.454f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.132f, 0.444f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.156f, 0.426f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.108f, 0.420f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.134f, 0.406f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.160f, 0.388f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.112f, 0.372f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.142f, 0.360f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.164f, 0.338f, PinGroup::Bukkomi, 0.016f);

    // C. High-Warp & Twin-Windmill Yori Guide Pins
    addPin(board.pins, -0.114f, 0.326f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.142f, 0.314f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.166f, 0.296f, PinGroup::Scatter, 0.015f);
    addPin(board.pins, -0.114f, 0.284f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.168f, 0.228f, PinGroup::Scatter, 0.015f);
    addPin(board.pins, -0.134f, 0.224f, PinGroup::Yori, 0.015f);

    // D. Sweeping Wide 11-Pin Stadium Arch Michi Runway (x = -0.156..-0.022, y = 0.194..0.154)
    addPin(board.pins, -0.156f, 0.194f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.137f, 0.188f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.118f, 0.178f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.098f, 0.172f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.079f, 0.168f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.060f, 0.164f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.041f, 0.159f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.022f, 0.154f, PinGroup::Michi, 0.015f);
    // Lower stadium-arch companion trio (11 Michi pins total)
    addPin(board.pins, -0.088f, 0.146f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.060f, 0.138f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.034f, 0.132f, PinGroup::Michi, 0.014f);

    // E. Right-of-Heso Guard Nails & Wide Inochi Pair
    addPin(board.pins, 0.028f, 0.162f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.050f, 0.170f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.068f, 0.178f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.046f, 0.130f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.0075f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 3: BOARD_MODE_CYBER_SLALOM
// Twin Angled High-Elasticity Slalom Bumper Bars + Central Low-Inertia
// Speed-Diverter Spinner + Sparse Geometric Diamond-Lattice Pin Clusters
// =============================================================================
BoardLayout BoardLayout::createCyberSlalomLayout() {
    BoardLayout board;
    addDigipachiOuterFrameAndRightHighway(board);

    // 1. Sealed Center LCD Box + Sleek Right Cyber Under-Deflector (no curved stage)
    addSegment(board.rails, -0.088f, 0.422f, -0.088f, 0.234f, 0.0018f, 0.34f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.088f, 0.234f, 0.088f, 0.234f, 0.0016f, 0.28f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.024f, 0.208f, 0.088f, 0.234f, 0.0016f, 0.36f, 0.045f, RailKind::YakumonoAcrylic);

    // 2. Twin Angled High-Elasticity Cyber Slalom Bumper Bars (restitution = 0.52, halfThickness = 0.0024)
    addSegment(board.rails, -0.162f, 0.376f, -0.124f, 0.348f, 0.0024f, 0.52f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.112f, 0.312f, -0.152f, 0.284f, 0.0024f, 0.52f, 0.05f, RailKind::YakumonoAcrylic);

    // 3. Left Side Pocket at (-0.134, 0.116)
    addPocketCup(board.rails, -0.134f, 0.116f, 0.0110f, 0.0075f, 0.0080f);
    board.pockets.push_back({-0.134f, 0.116f, 0.0094f, 0.0104f, 0.124f, 4, PocketKind::LeftSide});

    // 4. Three Windmills: Left Cyber Mill + Right Spinner + 3rd Central Speed-Diverter Spinner
    Windmill leftMill;
    leftMill.x = -0.144f;
    leftMill.y = 0.228f;
    leftMill.radius = 0.0140f;
    leftMill.hubRadius = 0.0032f;
    leftMill.angle = 0.30f;
    board.windmills.push_back(leftMill);

    Windmill rightSpinner;
    rightSpinner.x = 0.168f;
    rightSpinner.y = 0.275f;
    rightSpinner.radius = 0.0115f;
    rightSpinner.hubRadius = 0.0028f;
    rightSpinner.angle = -0.25f;
    board.windmills.push_back(rightSpinner);

    Windmill centralDiverter;
    centralDiverter.x = -0.044f;
    centralDiverter.y = 0.186f;
    centralDiverter.radius = 0.0135f;
    centralDiverter.hubRadius = 0.0030f;
    centralDiverter.bladeCount = 6;
    centralDiverter.angle = 0.15f;
    centralDiverter.inertia = 1.1e-6f;
    centralDiverter.damping = 2.5f;
    board.windmills.push_back(centralDiverter);

    // 5. Sparse Geometric Diamond-Lattice Cyber Pin Clusters
    // A. Crown Diamond Ten Cluster
    addPin(board.pins, 0.0f, 0.486f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.024f, 0.470f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.454f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.048f, 0.462f, PinGroup::Ten, 0.016f);

    // B. Upper-Left Bukkomi Diamond Lattice
    addPin(board.pins, -0.128f, 0.448f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.106f, 0.432f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.150f, 0.432f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.128f, 0.412f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.106f, 0.398f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.152f, 0.402f, PinGroup::Bukkomi, 0.016f);

    // C. Mid-Corridor Slalom Deflection Nodes
    addPin(board.pins, -0.104f, 0.354f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.158f, 0.330f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.134f, 0.318f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.106f, 0.258f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.166f, 0.256f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.114f, 0.220f, PinGroup::Yori, 0.015f);

    // D. Lower Geometric Diamond Lattice + Approach Chevron feeding Central Diverter & Heso
    addPin(board.pins, -0.114f, 0.184f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.094f, 0.168f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.114f, 0.152f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.136f, 0.168f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.064f, 0.146f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.042f, 0.138f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.022f, 0.150f, PinGroup::Michi, 0.014f);

    // E. Right-of-Heso Cyber Diamond & Inochi Pair
    addPin(board.pins, 0.024f, 0.162f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.046f, 0.176f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.066f, 0.162f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.046f, 0.144f, PinGroup::Scatter, 0.013f);
    addPinPair(board.pins, 0.0074f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 4: BOARD_MODE_GOLD_MINIKRUUN
// Permanent 56mm Physical Mini 3-Hole Kruun Saucer right below Center LCD
// + Golden Left Warp Chute + Twin Vertical Cascading Nail Towers
// =============================================================================
BoardLayout BoardLayout::createGoldMiniKruunLayout() {
    BoardLayout board;
    addDigipachiOuterFrameAndRightHighway(board);

    // 1. Sealed Center LCD Left Wall + Golden Left Warp (y = 0.256..0.282) -> Mini-Kruun (0.0, 0.194)
    addSegment(board.rails, -0.088f, 0.422f, -0.088f, 0.282f, 0.0018f, 0.34f, 0.07f, RailKind::YakumonoAcrylic);
    // Warp ceiling + sealed LCD bottom bezel (y = 0.236)
    addSegment(board.rails, -0.088f, 0.282f, -0.046f, 0.236f, 0.0016f, 0.22f, 0.045f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.046f, 0.236f, 0.088f, 0.236f, 0.0016f, 0.22f, 0.050f, RailKind::YakumonoAcrylic);
    // Curved golden warp floor chute feeding smoothly into Mini-Kruun outer saucer rim
    addSegment(board.rails, -0.088f, 0.256f, -0.062f, 0.220f, 0.0016f, 0.20f, 0.040f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.062f, 0.220f, -0.028f, 0.208f, 0.0016f, 0.18f, 0.040f, RailKind::YakumonoAcrylic);
    // Right golden temple collar flanking Mini-Kruun
    addSegment(board.rails, 0.028f, 0.208f, 0.064f, 0.220f, 0.0016f, 0.20f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.064f, 0.220f, 0.088f, 0.224f, 0.0016f, 0.20f, 0.050f, RailKind::YakumonoAcrylic);

    // 2. Live Physical 56mm Mini 3-Hole Kruun Saucer at (0.0, 0.194)
    board.kruun.centerX = 0.0f;
    board.kruun.centerY = 0.194f;
    board.kruun.dishRadius = 0.028f;
    board.kruun.centerBossRadius = 0.0040f;
    board.kruun.vHole = {0.0f, 0.178f};
    board.kruun.vHoleRadius = 0.0080f;
    board.kruun.leftDrainHole = {-0.015f, 0.200f};
    board.kruun.rightDrainHole = {+0.015f, 0.200f};
    board.kruun.drainHoleRadius = 0.0068f;
    board.kruun.leftStageExit = {-0.036f, 0.172f};
    board.kruun.rightStageExit = {+0.036f, 0.172f};

    // 3. Temple Left Side Pocket nestled between the Twin Vertical Cascading Nail Towers
    addPocketCup(board.rails, -0.120f, 0.118f, 0.0110f, 0.0070f, 0.0080f);
    board.pockets.push_back({-0.120f, 0.118f, 0.0094f, 0.0104f, 0.125f, 4, PocketKind::LeftSide});

    // 4. Windmills: Left Temple Mill (-0.120, 0.244) + Right Guide Spinner (+0.168, 0.275)
    Windmill leftMill;
    leftMill.x = -0.120f;
    leftMill.y = 0.244f;
    leftMill.radius = 0.0145f;
    leftMill.hubRadius = 0.0032f;
    leftMill.angle = 0.22f;
    board.windmills.push_back(leftMill);

    Windmill rightSpinner;
    rightSpinner.x = 0.168f;
    rightSpinner.y = 0.275f;
    rightSpinner.radius = 0.0115f;
    rightSpinner.hubRadius = 0.0028f;
    rightSpinner.angle = -0.25f;
    board.windmills.push_back(rightSpinner);

    // 5. Golden Temple Brass Pin Array (Pyramid Ten + Twin Vertical Cascading Nail Towers)
    // A. Temple Pyramid Ten Crown
    addPin(board.pins, 0.0f, 0.486f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.022f, 0.474f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.044f, 0.462f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.456f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.030f, 0.450f, PinGroup::Ten, 0.015f);

    // B. Upper-Left Temple Bukkomi Cluster (>= 18 mm clearance from 132-deg flap tip)
    addPin(board.pins, -0.101f, 0.454f, PinGroup::Bukkomi, 0.019f);
    addPin(board.pins, -0.134f, 0.446f, PinGroup::Bukkomi, 0.019f);
    addPin(board.pins, -0.108f, 0.432f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.138f, 0.422f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.160f, 0.404f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.116f, 0.398f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.144f, 0.382f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.166f, 0.364f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.114f, 0.362f, PinGroup::Bukkomi, 0.016f);

    // C. Warp & Windmill Yori Approach
    addPin(board.pins, -0.156f, 0.336f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.128f, 0.328f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.104f, 0.318f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.160f, 0.298f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.134f, 0.290f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.108f, 0.288f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.158f, 0.258f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.158f, 0.232f, PinGroup::Yori, 0.015f);
    addPin(board.pins, -0.096f, 0.228f, PinGroup::Yori, 0.015f);

    // D. Twin Vertical Cascading Nail Towers (2 vertical zig-zag columns of 6 pins each)
    for (int row = 0; row < 6; ++row) {
        float y = 0.206f - static_cast<float>(row) * 0.018f;
        float xOuter = (row % 2 == 0) ? -0.162f : -0.148f;
        float xInner = (row % 2 == 0) ? -0.092f : -0.078f;
        addPin(board.pins, xOuter, y, PinGroup::Michi, 0.015f);
        addPin(board.pins, xInner, y, PinGroup::Michi, 0.015f);
    }

    // E. Flanking Lower Stage Nails beneath Mini-Kruun outer exits (±0.036, 0.172) & Inochi Pair
    addPinPair(board.pins, 0.042f, 0.154f, PinGroup::YakumonoGuard, 0.015f);
    addPinPair(board.pins, 0.062f, 0.144f, PinGroup::YakumonoGuard, 0.014f);
    addPinPair(board.pins, 0.046f, 0.122f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.0074f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 5: BOARD_MODE_HANEMONO_ROULETTE
// Next-Gen Hanemono: 64 deg Mechanical Wings + ACTIVE Oscillating V-Diverter
// Blade + Live Spinning 6-Pocket Mechanical Roulette Wheel (1 V-Zone + 5 Out)
// =============================================================================
BoardLayout BoardLayout::createHanemonoRouletteLayout() {
    BoardLayout board;
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // 1. Symmetric Outer/Inner Steel Rails + One-Way Flap + Bottom Collector Gutter
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    addArc(board.rails, cx, cy, rOut, 180.0f, 0.0f, 52, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    addSegment(board.rails, rOut, cy, 0.197f, 0.285f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.197f, 0.285f, 0.193f, 0.220f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.193f, 0.220f, 0.182f, 0.100f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);

    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    {
        float aTip = 132.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.006f;
        flap.by = ty - 0.011f;
        flap.halfThickness = 0.0015f;
        flap.restitution = 0.25f;
        flap.friction = 0.30f;
        flap.kind = RailKind::OneWayFlap;
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, 0.182f, 0.100f, 0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, -0.028f, 0.032f, 0.028f, 0.032f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // 2. Mechanical Wing Chamber + Wide V-Blade Diverter Funnel + Roulette Housing
    board.leftWingPivot = {-0.068f, 0.372f};
    board.rightWingPivot = {0.068f, 0.372f};
    board.wingBladeLength = 0.036f;
    board.wingHalfThickness = 0.0020f;

    addSegment(board.rails, -0.060f, 0.412f, 0.0f, 0.430f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.430f, 0.060f, 0.412f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);

    addSegment(board.rails, -0.068f, 0.372f, -0.068f, 0.194f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.068f, 0.372f, 0.068f, 0.194f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.068f, 0.194f, 0.0f, 0.202f, 0.0018f, 0.22f, 0.08f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.202f, 0.068f, 0.194f, 0.0018f, 0.22f, 0.08f, RailKind::YakumonoAcrylic);

    // Wide upper funnel chute leaving > 20 mm clearance around oscillating V-diverter blade
    addSegment(board.rails, -0.065f, 0.365f, -0.034f, 0.304f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.065f, 0.365f, 0.034f, 0.304f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);

    // Upper-right polycarbonate shoulder hood
    for (int i = 0; i < 4; ++i) {
        const Vec2& p0 = plastic_guides::kHanemonoRightShoulderHood[i];
        const Vec2& p1 = plastic_guides::kHanemonoRightShoulderHood[i + 1];
        addSegment(board.rails, p0.x, p0.y, p1.x, p1.y, 0.0016f, 0.16f, 0.05f, RailKind::YakumonoAcrylic);
    }

    // 3. ACTIVE Oscillating Upper V-Diverter Blade at (0.0, 0.332)
    board.vGate.pivotX = 0.0f;
    board.vGate.pivotY = 0.332f;
    board.vGate.armLength = 0.020f;
    board.vGate.halfThickness = 0.0020f;
    board.vGate.angularFreq = 2.6f;
    board.vGate.maxAngle = 0.68f;

    // 4. Live Spinning 6-Pocket Mechanical Roulette Wheel at (0.0, 0.254), R = 0.042 m
    board.kruun.centerX = 0.0f;
    board.kruun.centerY = 0.254f;
    board.kruun.dishRadius = 0.042f;
    board.kruun.centerBossRadius = 0.0050f;
    board.kruun.vHole = {0.024f, 0.254f};  // Dynamic angle = rouletteWheelAngle_ on r = 0.024 m ring
    board.kruun.vHoleRadius = 0.0088f;
    board.kruun.leftDrainHole = {-0.024f, 0.254f};
    board.kruun.rightDrainHole = {0.012f, 0.275f};
    board.kruun.drainHoleRadius = 0.0076f;
    board.kruun.leftStageExit = {-0.016f, 0.088f};
    board.kruun.rightStageExit = {+0.016f, 0.088f};

    // 5. Pocket Cups & Symmetric Hanemono Chuckers
    addPocketCup(board.rails, 0.0f, 0.132f, 0.0146f, 0.0080f, 0.0100f);
    addPocketCup(board.rails, -0.132f, 0.128f, 0.0120f, 0.0080f, 0.0100f);
    addPocketCup(board.rails, +0.132f, 0.128f, 0.0120f, 0.0080f, 0.0100f);

    board.pockets.push_back({0.0f, 0.132f, 0.0115f, 0.0130f, 0.140f, 5, PocketKind::Heso});
    board.pockets.push_back({-0.132f, 0.128f, 0.0100f, 0.0110f, 0.136f, 5, PocketKind::LeftSide});
    board.pockets.push_back({+0.132f, 0.128f, 0.0100f, 0.0110f, 0.136f, 5, PocketKind::RightSide});
    board.pockets.push_back({0.0f, 0.056f, 0.0165f, 0.0190f, 0.064f, 0, PocketKind::Out});

    // 6. Larger Symmetric Twin Windmills at (±0.144, 0.242), r = 0.0155 m
    Windmill leftMill;
    leftMill.x = -0.144f;
    leftMill.y = 0.242f;
    leftMill.radius = 0.0155f;
    leftMill.hubRadius = 0.0034f;
    leftMill.angle = 0.35f;
    board.windmills.push_back(leftMill);

    Windmill rightMill;
    rightMill.x = 0.144f;
    rightMill.y = 0.242f;
    rightMill.radius = 0.0155f;
    rightMill.hubRadius = 0.0034f;
    rightMill.angle = -0.35f;
    board.windmills.push_back(rightMill);

    // 7. Distinct Symmetric Roulette-Hanemono Brass Nail Array (all spacings >= 16.5 mm)
    // A. Crown Ten Chevron
    addPin(board.pins, 0.0f, 0.486f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.028f, 0.474f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.056f, 0.462f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.020f, 0.452f, PinGroup::Ten, 0.016f);

    // B. Symmetric Upper Bukkomi Gate
    addPinPair(board.pins, 0.094f, 0.454f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.122f, 0.442f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.148f, 0.422f, PinGroup::Bukkomi, 0.018f);
    addPinPair(board.pins, 0.106f, 0.420f, PinGroup::Bukkomi, 0.018f);

    // C. Wing-Feeder Shoulder Chevrons (clear of 36mm wing sweep around ±0.068, 0.372)
    addPinPair(board.pins, 0.128f, 0.396f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.156f, 0.380f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.124f, 0.360f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.156f, 0.346f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.096f, 0.340f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.136f, 0.320f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.102f, 0.306f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.160f, 0.296f, PinGroup::Scatter, 0.015f);
    addPinPair(board.pins, 0.118f, 0.280f, PinGroup::Yori, 0.015f);
    addPinPair(board.pins, 0.096f, 0.252f, PinGroup::Scatter, 0.015f);
    addPinPair(board.pins, 0.102f, 0.220f, PinGroup::Scatter, 0.015f);

    // D. Sweeping Fan Michi Rails guiding cleanly to Twin 2-Chuckers & Center 1-Chucker
    addPinPair(board.pins, 0.158f, 0.194f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.132f, 0.186f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.104f, 0.178f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.078f, 0.172f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.054f, 0.164f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.030f, 0.158f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.088f, 0.146f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.056f, 0.134f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.036f, 0.116f, PinGroup::Scatter, 0.012f);

    // E. Center 1-Chucker Inochi Pair
    addPinPair(board.pins, 0.0078f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 6: BOARD_MODE_PINBALL_CHUTE
// Dual-Warp + Electromagnetic Turbo Pinball Kick-Bumper (-0.138, 0.268)
// + Secondary Upper-Left Bypass Chute + Twin-Ramp W-Stage (W字ステージ)
// =============================================================================
BoardLayout BoardLayout::createPinballChuteLayout() {
    BoardLayout board;
    addDigipachiOuterFrameAndRightHighway(board);

    // 1. Active Mid-Left Electromagnetic Turbo Pinball Kick-Bumper
    board.kickBumper = {-0.138f, 0.268f, 0.0125f, 1.48f, true};

    // 2. Sealed Center LCD Left Wall + Secondary Upper-Left Bypass Chute -> Left Warp (-0.088, 0.284..0.258)
    addSegment(board.rails, -0.088f, 0.422f, -0.088f, 0.284f, 0.0018f, 0.34f, 0.07f, RailKind::YakumonoAcrylic);
    // Secondary Upper-Left Bypass Chute outer polycarbonate guide funneling upper-left stream into Left Warp
    addSegment(board.rails, -0.116f, 0.344f, -0.107f, 0.296f, 0.0016f, 0.20f, 0.045f, RailKind::YakumonoAcrylic);
    // Left Warp intake scoop lip catching bypass & kick-bumper trajectories cleanly into warp mouth
    addSegment(board.rails, -0.100f, 0.262f, -0.088f, 0.258f, 0.0016f, 0.20f, 0.045f, RailKind::YakumonoAcrylic);

    // Left Warp ceiling chute + sealed horizontal LCD bottom bezel (y = 0.236) + subtle upper center V-deflector
    addSegment(board.rails, -0.088f, 0.284f, -0.056f, 0.236f, 0.0016f, 0.22f, 0.045f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.056f, 0.236f, 0.088f, 0.236f, 0.0016f, 0.22f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.014f, 0.236f, 0.0f, 0.230f, 0.0015f, 0.24f, 0.045f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.230f, 0.014f, 0.236f, 0.0015f, 0.24f, 0.045f, RailKind::YakumonoAcrylic);

    // Left Warp floor sloping directly onto left edge of Twin-Ramp W-Stage (-0.078, 0.218)
    addSegment(board.rails, -0.088f, 0.258f, -0.078f, 0.218f, 0.0016f, 0.20f, 0.040f, RailKind::YakumonoAcrylic);

    // 3. Twin-Ramp W-Stage (W字ステージ): x in [-0.078, +0.078], y = 0.200..0.218
    //    Twin angled valley slopes (±0.044, 0.2045) + subtle inner V-ridge shoulders (±0.024, 0.2050)
    //    flanking the open center drop slot (x in [-0.011, +0.011]) directly above Inochi & Heso!
    addSegment(board.rails, -0.078f, 0.218f, -0.044f, 0.2045f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.044f, 0.2045f, -0.024f, 0.2050f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.024f, 0.2050f, -0.011f, 0.200f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.011f, 0.200f, -0.011f, 0.188f, 0.0016f, 0.16f, 0.075f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.200f, 0.011f, 0.188f, 0.0016f, 0.16f, 0.075f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.011f, 0.200f, 0.024f, 0.2050f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.024f, 0.2050f, 0.044f, 0.2045f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.044f, 0.2045f, 0.078f, 0.218f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.078f, 0.218f, 0.088f, 0.222f, 0.0016f, 0.18f, 0.050f, RailKind::YakumonoAcrylic);

    // 4. Left Side Pocket at (-0.144, 0.132)
    addPocketCup(board.rails, -0.144f, 0.132f, 0.0110f, 0.0075f, 0.0080f);
    board.pockets.push_back({-0.144f, 0.132f, 0.0094f, 0.0104f, 0.140f, 4, PocketKind::LeftSide});

    // 5. Two Windmills: Left Turbo Mill (-0.156, 0.204, r=0.0135) + Right Guide Spinner (+0.168, 0.275, r=0.0115)
    Windmill leftMill;
    leftMill.x = -0.156f;
    leftMill.y = 0.204f;
    leftMill.radius = 0.0135f;
    leftMill.hubRadius = 0.0030f;
    leftMill.angle = 0.28f;
    board.windmills.push_back(leftMill);

    Windmill rightSpinner;
    rightSpinner.x = 0.168f;
    rightSpinner.y = 0.275f;
    rightSpinner.radius = 0.0115f;
    rightSpinner.hubRadius = 0.0028f;
    rightSpinner.angle = -0.25f;
    board.windmills.push_back(rightSpinner);

    // 6. Distinct Staggered Technical Brass Pin Array (52 pins total; all non-Inochi >= 16 mm,
    //    >= 18 mm from 132-deg flap tip, >= 25 mm clearance around Kick-Bumper (-0.138, 0.268))
    // A. Technical Crown Ten Chevron (8 pins)
    addPin(board.pins, 0.0f, 0.485f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.025f, 0.475f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.048f, 0.464f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.455f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.030f, 0.450f, PinGroup::Ten, 0.015f);

    // B. Upper-Left Staggered Bukkomi Matrix (9 pins, >= 18 mm from 132-deg flap tip)
    addPin(board.pins, -0.101f, 0.454f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.132f, 0.444f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.108f, 0.432f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.148f, 0.412f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.122f, 0.402f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.160f, 0.386f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.104f, 0.380f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.138f, 0.370f, PinGroup::Bukkomi, 0.016f);
    addPin(board.pins, -0.164f, 0.354f, PinGroup::Bukkomi, 0.016f);

    // C. Mid-Upper Bumper & Bypass Feeder Array (6 pins, all >= 34 mm from Kick-Bumper (-0.138, 0.268))
    addPin(board.pins, -0.142f, 0.338f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.164f, 0.320f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.138f, 0.312f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.166f, 0.288f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.166f, 0.246f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.106f, 0.232f, PinGroup::Yori, 0.015f);

    // D. Lower-Left Technical Staggered Michi & Left-Mill Yori (16 pins)
    addPin(board.pins, -0.130f, 0.214f, PinGroup::Yori, 0.016f);
    addPin(board.pins, -0.108f, 0.200f, PinGroup::Yori, 0.015f);
    addPin(board.pins, -0.135f, 0.181f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.116f, 0.176f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.097f, 0.172f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.079f, 0.168f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.061f, 0.164f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.043f, 0.161f, PinGroup::Michi, 0.015f);
    addPin(board.pins, -0.025f, 0.158f, PinGroup::Michi, 0.015f);
    // Staggered lower companion Michi & side pocket feeders
    addPin(board.pins, -0.108f, 0.152f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.084f, 0.146f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.060f, 0.140f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.036f, 0.134f, PinGroup::Michi, 0.014f);
    addPin(board.pins, -0.082f, 0.116f, PinGroup::Scatter, 0.012f);
    addPin(board.pins, -0.054f, 0.106f, PinGroup::Scatter, 0.012f);
    addPin(board.pins, -0.166f, 0.164f, PinGroup::Scatter, 0.014f);

    // E. Right-of-Heso Guard Nails (4 pins) & Center Inochi Pair (2 pins)
    addPin(board.pins, 0.026f, 0.160f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.046f, 0.168f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.066f, 0.176f, PinGroup::YakumonoGuard, 0.015f);
    addPin(board.pins, 0.044f, 0.132f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.0074f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

// =============================================================================
// Mode 7: BOARD_MODE_TRIPLE_KRUUN_TOWER
// Mechanical 2-Tier Double-Kruun Tower Ippatsudai: 64-deg Mechanical Wings
// + Active Oscillating Gate Bridge + Upper Tier 3-Hole Kruun -> Lower Final V-Kruun
// =============================================================================
BoardLayout BoardLayout::createTripleKruunTowerLayout() {
    BoardLayout board;
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // 1. Symmetric Hanemono Outer/Inner Steel Rails + One-Way Flap + Bottom Collector Gutter
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    addArc(board.rails, cx, cy, rOut, 180.0f, 0.0f, 52, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    addSegment(board.rails, rOut, cy, 0.197f, 0.285f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.197f, 0.285f, 0.193f, 0.220f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);
    addSegment(board.rails, 0.193f, 0.220f, 0.182f, 0.100f, 0.0018f, 0.32f, 0.08f, RailKind::OuterSteel);

    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    {
        float aTip = 132.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.006f;
        flap.by = ty - 0.011f;
        flap.halfThickness = 0.0015f;
        flap.restitution = 0.25f;
        flap.friction = 0.30f;
        flap.kind = RailKind::OneWayFlap;
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, 0.182f, 0.100f, 0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    addSegment(board.rails, -0.028f, 0.032f, 0.028f, 0.032f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // 2. Mechanical Wing Chamber + Tower Side Walls (down to y = 0.172) + Upper Gate Bridge Funnel
    board.leftWingPivot = {-0.068f, 0.372f};
    board.rightWingPivot = {0.068f, 0.372f};
    board.wingBladeLength = 0.036f;
    board.wingHalfThickness = 0.0020f;

    addSegment(board.rails, -0.060f, 0.412f, 0.0f, 0.430f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0f, 0.430f, 0.060f, 0.412f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);

    // Tall vertical Yakumono Tower chamber walls enclosing both Upper & Lower Kruun tiers down to y = 0.172;
    // bottom side channels stay open around x = ±0.046 so upperKruun drain exits drop cleanly onto lower playfield!
    addSegment(board.rails, -0.068f, 0.372f, -0.068f, 0.172f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.068f, 0.372f, 0.068f, 0.172f, 0.0018f, 0.22f, 0.07f, RailKind::YakumonoAcrylic);

    // Upper funnel chute guiding wing-scooped balls cleanly past vGate (0.0, 0.344) into upperKruun (0.0, 0.296)
    addSegment(board.rails, -0.065f, 0.365f, -0.024f, 0.318f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.065f, 0.365f, 0.024f, 0.318f, 0.0016f, 0.18f, 0.05f, RailKind::YakumonoAcrylic);

    // Upper-right polycarbonate shoulder hood
    for (int i = 0; i < 4; ++i) {
        const Vec2& p0 = plastic_guides::kHanemonoRightShoulderHood[i];
        const Vec2& p1 = plastic_guides::kHanemonoRightShoulderHood[i + 1];
        addSegment(board.rails, p0.x, p0.y, p1.x, p1.y, 0.0016f, 0.16f, 0.05f, RailKind::YakumonoAcrylic);
    }

    // 3. Active Oscillating Upper Gate Bridge
    board.vGate = {0.0f, 0.344f, 0.018f, 0.0020f, 0.0f, 2.4f, 0.62f, 0.0f};

    // 4. Upper Tier 3-Hole Kruun (board.upperKruun) -> Front hole drops directly into Lower Final V-Kruun!
    board.hasUpperKruun = true;
    board.upperKruun.centerX = 0.0f;
    board.upperKruun.centerY = 0.296f;
    board.upperKruun.dishRadius = 0.032f;
    board.upperKruun.centerBossRadius = 0.0042f;
    board.upperKruun.vHole = {0.0f, 0.277f};
    board.upperKruun.vHoleRadius = 0.0080f;
    board.upperKruun.leftDrainHole = {-0.017f, 0.304f};
    board.upperKruun.rightDrainHole = {+0.017f, 0.304f};
    board.upperKruun.drainHoleRadius = 0.0070f;
    board.upperKruun.leftStageExit = {-0.046f, 0.268f};
    board.upperKruun.rightStageExit = {+0.046f, 0.268f};

    // 5. Lower Tier Final V-Kruun (board.kruun) -> Front golden hole = direct Physical V-Zone Jackpot (+15)!
    board.kruun.centerX = 0.0f;
    board.kruun.centerY = 0.214f;
    board.kruun.dishRadius = 0.036f;
    board.kruun.centerBossRadius = 0.0046f;
    board.kruun.vHole = {0.0f, 0.193f};
    board.kruun.vHoleRadius = 0.0084f;
    board.kruun.leftDrainHole = {-0.019f, 0.223f};
    board.kruun.rightDrainHole = {+0.019f, 0.223f};
    board.kruun.drainHoleRadius = 0.0074f;
    board.kruun.leftStageExit = {-0.020f, 0.092f};
    board.kruun.rightStageExit = {+0.020f, 0.092f};

    // 6. Pocket Cups & Symmetric Hanemono Chuckers
    addPocketCup(board.rails, 0.0f, 0.132f, 0.0146f, 0.0080f, 0.0100f);
    addPocketCup(board.rails, -0.132f, 0.128f, 0.0120f, 0.0080f, 0.0100f);
    addPocketCup(board.rails, +0.132f, 0.128f, 0.0120f, 0.0080f, 0.0100f);

    board.pockets.push_back({0.0f, 0.132f, 0.0115f, 0.0130f, 0.140f, 5, PocketKind::Heso});
    board.pockets.push_back({-0.132f, 0.128f, 0.0100f, 0.0110f, 0.136f, 5, PocketKind::LeftSide});
    board.pockets.push_back({+0.132f, 0.128f, 0.0100f, 0.0110f, 0.136f, 5, PocketKind::RightSide});
    board.pockets.push_back({0.0f, 0.056f, 0.0165f, 0.0190f, 0.064f, 0, PocketKind::Out});

    // 7. Symmetric Twin Windmills at (±0.144, 0.242), r = 0.0155 m
    Windmill leftMill;
    leftMill.x = -0.144f;
    leftMill.y = 0.242f;
    leftMill.radius = 0.0155f;
    leftMill.hubRadius = 0.0034f;
    leftMill.angle = 0.30f;
    board.windmills.push_back(leftMill);

    Windmill rightMill;
    rightMill.x = 0.144f;
    rightMill.y = 0.242f;
    rightMill.radius = 0.0155f;
    rightMill.hubRadius = 0.0034f;
    rightMill.angle = -0.30f;
    board.windmills.push_back(rightMill);

    // 8. Distinct Symmetric Tower Wing-Feeder Brass Nail Array (55 pins, all non-Inochi >= 16.5 mm)
    // A. Tower Crown Ten Arch (7 pins)
    addPin(board.pins, 0.0f, 0.484f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.026f, 0.474f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.052f, 0.460f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.018f, 0.450f, PinGroup::Ten, 0.016f);

    // B. Symmetric Upper Bukkomi Gate (10 pins, >= 18 mm from inner rail & 132-deg flap tip)
    addPinPair(board.pins, 0.092f, 0.456f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.122f, 0.440f, PinGroup::Bukkomi, 0.020f);
    addPinPair(board.pins, 0.144f, 0.418f, PinGroup::Bukkomi, 0.018f);
    addPinPair(board.pins, 0.104f, 0.422f, PinGroup::Bukkomi, 0.018f);
    addPinPair(board.pins, 0.132f, 0.402f, PinGroup::Bukkomi, 0.018f);

    // C. Wing-Feeder Shoulder & Side Chevrons (20 pins, clear of wing sweep & twin windmills)
    addPinPair(board.pins, 0.158f, 0.382f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.126f, 0.368f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.156f, 0.348f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.096f, 0.342f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.134f, 0.324f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.100f, 0.308f, PinGroup::Scatter, 0.016f);
    addPinPair(board.pins, 0.162f, 0.298f, PinGroup::Scatter, 0.015f);
    addPinPair(board.pins, 0.120f, 0.284f, PinGroup::Yori, 0.015f);
    addPinPair(board.pins, 0.096f, 0.256f, PinGroup::Scatter, 0.015f);
    addPinPair(board.pins, 0.100f, 0.220f, PinGroup::Scatter, 0.015f);

    // D. Symmetric Lower Michi & Chucker Guides (16 pins, cleanly clear of y = 0.172 tower side exits)
    addPinPair(board.pins, 0.158f, 0.194f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.130f, 0.186f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.102f, 0.178f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.084f, 0.160f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.056f, 0.154f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.030f, 0.152f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.072f, 0.134f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.042f, 0.122f, PinGroup::Scatter, 0.012f);

    // E. Center 1-Chucker Inochi Pair (2 pins)
    addPinPair(board.pins, 0.0078f, 0.156f, PinGroup::Inochi, 0.020f);

    return board;
}

BoardLayout BoardLayout::createForMode(int32_t mode) {
    switch (mode) {
        case kBoardModeHanemono:         return createHanemonoLayout();
        case kBoardModeOceanWide:        return createOceanWideLayout();
        case kBoardModeCyberSlalom:      return createCyberSlalomLayout();
        case kBoardModeGoldMiniKruun:    return createGoldMiniKruunLayout();
        case kBoardModeHanemonoRoulette: return createHanemonoRouletteLayout();
        case kBoardModePinballChute:     return createPinballChuteLayout();
        case kBoardModeTripleKruunTower: return createTripleKruunTowerLayout();
        case kBoardModeDigipachi:
        default:                         return createFlagshipLayout();
    }
}

}  // namespace vzone
