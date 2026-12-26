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

}  // namespace

BoardLayout createStandardVZoneBoard() {
    BoardLayout board;
    const float cx = board.domeCenter.x;
    const float cy = board.domeCenter.y;
    const float rOut = board.outerDomeRadius;
    const float rIn = board.innerDomeRadius;

    // -------------------------------------------------------------------------
    // 1. OUTER STEEL RAIL (外レール): Smooth 60-segment dome + vertical launch wall
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0018f, 0.30f, 0.20f, RailKind::OuterSteel);
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);
    addArc(board.rails, cx, cy, rOut, 180.0f, -28.0f, 60, 0.0016f, 0.40f, 0.030f, RailKind::OuterSteel);

    const float rEndRad = -28.0f * constants::kPi / 180.0f;
    const float rightEndX = cx + rOut * std::cos(rEndRad);
    const float rightEndY = cy + rOut * std::sin(rEndRad);
    addSegment(board.rails, rightEndX, rightEndY, 0.168f, 0.095f, 0.0018f, 0.36f, 0.10f, RailKind::OuterSteel);

    // -------------------------------------------------------------------------
    // 2. INNER STEEL RAIL (内レール): Smooth 22-segment concentric channel to 132 deg
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 132.0f, 22, 0.0016f, 0.34f, 0.030f, RailKind::InnerSteel);

    // Left playfield boundary below launch exit
    addSegment(board.rails, -0.174f, 0.335f, -0.168f, 0.095f, 0.0018f, 0.36f, 0.10f, RailKind::InnerSteel);

    // Return-prevention one-way flap (返しゴム) angled at inner rail exit (~132 deg)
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
        // Points into playfield (+X, -Y)
        flap.blockNormalX = 0.878f;
        flap.blockNormalY = 0.479f;
        board.rails.push_back(flap);
    }

    // -------------------------------------------------------------------------
    // 3. LOWER GUTTER WALLS (底面アウト誘導レール)
    // -------------------------------------------------------------------------
    addSegment(board.rails, -0.168f, 0.095f, -0.015f, 0.046f, 0.0020f, 0.30f, 0.12f, RailKind::GutterWall);
    addSegment(board.rails, 0.168f, 0.095f, 0.015f, 0.046f, 0.0020f, 0.30f, 0.12f, RailKind::GutterWall);
    addSegment(board.rails, -0.024f, 0.024f, 0.024f, 0.024f, 0.0020f, 0.20f, 0.20f, RailKind::GutterWall);

    // -------------------------------------------------------------------------
    // 4. CENTRAL YAKUMONO & V-ZONE CHAMBER (中央役物 & Vゾーン構造)
    // -------------------------------------------------------------------------
    // Left acrylic arch wall
    addSegment(board.rails, -0.021f, 0.376f, -0.056f, 0.356f, 0.0018f, 0.38f, 0.09f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.056f, 0.356f, -0.068f, 0.312f, 0.0018f, 0.38f, 0.09f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.068f, 0.312f, -0.062f, 0.242f, 0.0018f, 0.38f, 0.09f, RailKind::YakumonoAcrylic);

    // Right arch upper wall + generous right-shooting warp intake chute (y=0.296..0.362)
    addSegment(board.rails, 0.021f, 0.376f, 0.056f, 0.360f, 0.0018f, 0.38f, 0.09f, RailKind::YakumonoAcrylic);
    // Right warp catcher ramp: authentic narrower intake mouth so ~20-30% of right shots enter Kruun!
    addSegment(board.rails, 0.112f, 0.334f, 0.054f, 0.300f, 0.0018f, 0.24f, 0.06f, RailKind::YakumonoAcrylic);
    // Right lower wall below warp ramp
    addSegment(board.rails, 0.062f, 0.294f, 0.062f, 0.242f, 0.0018f, 0.38f, 0.09f, RailKind::YakumonoAcrylic);

    // Inner V-Zone chamber floor dividers (steep enough so balls never stall)
    addSegment(board.rails, -0.062f, 0.242f, -0.022f, 0.226f, 0.0018f, 0.34f, 0.09f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.062f, 0.242f, 0.022f, 0.226f, 0.0018f, 0.34f, 0.09f, RailKind::YakumonoAcrylic);

    // Lower Stage subtle guide walls below Kruun drain exits directing stage balls toward 命釘!
    addSegment(board.rails, -0.044f, 0.224f, -0.015f, 0.206f, 0.0015f, 0.22f, 0.06f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.044f, 0.224f, 0.015f, 0.206f, 0.0015f, 0.22f, 0.06f, RailKind::YakumonoAcrylic);

    // Heso (ヘソ) pocket cup housing at (0.0, 0.142)
    addSegment(board.rails, -0.0128f, 0.153f, -0.0128f, 0.132f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0128f, 0.153f, 0.0128f, 0.132f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0128f, 0.132f, 0.0128f, 0.132f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // Side general pocket cups (一般入賞口)
    addSegment(board.rails, -0.130f, 0.139f, -0.130f, 0.118f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.106f, 0.139f, -0.106f, 0.118f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.130f, 0.118f, -0.106f, 0.118f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    addSegment(board.rails, 0.106f, 0.139f, 0.106f, 0.118f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.130f, 0.139f, 0.130f, 0.118f, 0.0016f, 0.28f, 0.14f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.106f, 0.118f, 0.130f, 0.118f, 0.0016f, 0.20f, 0.20f, RailKind::YakumonoAcrylic);

    // -------------------------------------------------------------------------
    // 5. OSCILLATING V-GATE (役物内の可動Vゲート羽根)
    // -------------------------------------------------------------------------
    board.vGate.pivotX = 0.0f;
    board.vGate.pivotY = 0.344f;
    board.vGate.armLength = 0.022f;
    board.vGate.halfThickness = 0.0020f;
    board.vGate.angularFreq = 2.2f;
    board.vGate.maxAngle = 0.72f;

    // -------------------------------------------------------------------------
    // 6. WINDMILLS (左右の風車)
    // -------------------------------------------------------------------------
    Windmill leftMill;
    leftMill.x = -0.094f;
    leftMill.y = 0.222f;
    leftMill.radius = 0.0145f;
    leftMill.angle = 0.25f;
    board.windmills.push_back(leftMill);

    Windmill rightMill;
    rightMill.x = 0.094f;
    rightMill.y = 0.222f;
    rightMill.radius = 0.0145f;
    rightMill.angle = -0.25f;
    board.windmills.push_back(rightMill);

    // -------------------------------------------------------------------------
    // 7. DIRECTIONAL POCKETS (ヘソ / Vゾーン / 一般入賞 / 電動右アタッカー / アウト)
    // -------------------------------------------------------------------------
    board.pockets.push_back({0.0f, 0.143f, 0.0092f, 0.0085f, 0.149f, 15, PocketKind::Heso});
    board.pockets.push_back({0.0f, 0.270f, 0.0086f, 0.0086f, 0.278f, 100, PocketKind::VZone});
    board.pockets.push_back({-0.118f, 0.128f, 0.0082f, 0.0082f, 0.136f, 10, PocketKind::SideLeft});
    board.pockets.push_back({0.118f, 0.128f, 0.0082f, 0.0082f, 0.136f, 10, PocketKind::SideRight});
    // Motorized lower-right BONUS/RUSH Attacker (opens during BONUS/RUSH for rapid 1500/3000/6000 payout!)
    board.pockets.push_back({0.095f, 0.088f, 0.0155f, 0.0185f, 0.096f, 15, PocketKind::RightAttacker});
    board.pockets.push_back({0.0f, 0.036f, 0.0135f, 0.0145f, 0.044f, 0, PocketKind::Out});

    // -------------------------------------------------------------------------
    // 8. BRASS PINS (真鍮釘配列) — Calibrated for Bukkomi / Ten / Right-Warp & ZERO stalls!
    // -------------------------------------------------------------------------
    // A. 天釘 (Top dome crown scatter pins)
    addPin(board.pins, 0.0f, 0.494f, PinGroup::Ten, 0.020f);
    addPinPair(board.pins, 0.024f, 0.484f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.048f, 0.470f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.456f, PinGroup::Ten, 0.016f);
    addPinPair(board.pins, 0.030f, 0.440f, PinGroup::Ten, 0.015f);
    addPinPair(board.pins, 0.056f, 0.430f, PinGroup::Ten, 0.015f);
    addPinPair(board.pins, 0.026f, 0.402f, PinGroup::YakumonoGuard, 0.015f);

    // B. ブッコミ釘 (Upper-left bukkomi cluster directly along 10:30–11:15 drop zone!)
    addPin(board.pins, -0.096f, 0.470f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.074f, 0.460f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.114f, 0.448f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.092f, 0.434f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.070f, 0.416f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.132f, 0.416f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.110f, 0.398f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.086f, 0.382f, PinGroup::Bukkomi, 0.016f);

    // C. 右打ち誘導釘 (Upper-right pins channeling right-shooting balls onto the Right Warp ramp!)
    addPin(board.pins, 0.096f, 0.468f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.074f, 0.456f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.122f, 0.440f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.096f, 0.426f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.144f, 0.410f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.120f, 0.394f, PinGroup::RightRoute, 0.016f);
    // Right warp entrance gate nails (creates authentic thrilling squeeze into the 3-hole Kruun!)
    addPin(board.pins, 0.174f, 0.388f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.156f, 0.362f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.126f, 0.356f, PinGroup::RightRoute, 0.016f);

    // D. 中段バラ釘 (Left & right mid-field flanking yakumono)
    addPin(board.pins, -0.146f, 0.360f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.120f, 0.344f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.094f, 0.328f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.148f, 0.312f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.122f, 0.296f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.094f, 0.282f, PinGroup::Scatter, 0.016f);

    addPin(board.pins, 0.152f, 0.314f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.132f, 0.290f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.104f, 0.278f, PinGroup::RightRoute, 0.016f);

    // E. 寄り釘 (Approach cluster directly above both windmills)
    addPinPair(board.pins, 0.114f, 0.258f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.088f, 0.252f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.144f, 0.264f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.138f, 0.228f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.154f, 0.200f, PinGroup::Yori, 0.015f);

    // F. 道釘 (Anti-stall ~22-deg sloped guide bridge with 9.8 mm pitch + deliberate spill gap!)
    // At 9.8 mm pitch + 22 deg slope, an 11 mm steel ball rides HIGH over the pins with strong
    // downhill gravity component (zero saddle trapping!) while naturally rolling toward the 命釘.
    addPinPair(board.pins, 0.110f, 0.202f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.101f, 0.198f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.092f, 0.194f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.083f, 0.190f, PinGroup::Michi, 0.015f);
    // Natural spill gap (こぼしポイント) around x=0.072 so not every ball gets a free ride
    addPinPair(board.pins, 0.062f, 0.183f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.053f, 0.179f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.044f, 0.175f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.035f, 0.171f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.026f, 0.167f, PinGroup::Michi, 0.015f);

    // Lower companion row below 道釘 (wide >=18mm spacing so balls never wedge)
    addPinPair(board.pins, 0.140f, 0.162f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.082f, 0.150f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.054f, 0.138f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.032f, 0.126f, PinGroup::Michi, 0.014f);

    // Lower out-lane scatter pins
    addPinPair(board.pins, 0.068f, 0.102f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.042f, 0.092f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.020f, 0.084f, PinGroup::Scatter, 0.012f);

    // G. 命釘 (Inochi-kugi — iconic Heso start gate pair)
    // Center-to-center = 15.4 mm -> shaft clear gap 13.5 mm, head clear gap 12.4 mm
    addPinPair(board.pins, 0.0077f, 0.161f, PinGroup::Inochi, 0.020f);

    // H. Stage deflector pins flanking the Stage exit lane (wide clear corridor directly to 命釘)
    addPinPair(board.pins, 0.046f, 0.208f, PinGroup::YakumonoGuard, 0.015f);
    addPinPair(board.pins, 0.028f, 0.194f, PinGroup::YakumonoGuard, 0.015f);

    return board;
}

}  // namespace vzone
