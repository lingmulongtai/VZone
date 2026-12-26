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
    // 1. OUTER STEEL RAIL (外レール): Left launcher wall -> Top dome -> Right wall
    // -------------------------------------------------------------------------
    // Bottom launcher floor stopper
    addSegment(board.rails, -rOut, 0.045f, -rIn, 0.045f, 0.0020f, 0.30f, 0.20f, RailKind::OuterSteel);
    // Left vertical launch rail
    addSegment(board.rails, -rOut, 0.045f, -rOut, cy, 0.0020f, 0.42f, 0.045f, RailKind::OuterSteel);
    // Smooth top dome arc: 180 deg -> -28 deg (curves cleanly around top & right side)
    addArc(board.rails, cx, cy, rOut, 180.0f, -28.0f, 44, 0.0020f, 0.42f, 0.045f, RailKind::OuterSteel);

    // Right lower wall down to right gutter
    const float rEndRad = -28.0f * constants::kPi / 180.0f;
    const float rightEndX = cx + rOut * std::cos(rEndRad);
    const float rightEndY = cy + rOut * std::sin(rEndRad);
    addSegment(board.rails, rightEndX, rightEndY, 0.168f, 0.095f, 0.0020f, 0.38f, 0.12f, RailKind::OuterSteel);

    // -------------------------------------------------------------------------
    // 2. INNER STEEL RAIL (内レール): Guides ball up left channel to Bukkomi (130 deg)
    // -------------------------------------------------------------------------
    addSegment(board.rails, -rIn, 0.045f, -rIn, cy, 0.0018f, 0.36f, 0.045f, RailKind::InnerSteel);
    addArc(board.rails, cx, cy, rIn, 180.0f, 130.0f, 14, 0.0018f, 0.36f, 0.045f, RailKind::InnerSteel);

    // Left playfield inner boundary (below inner rail exit so balls stay in field, not back in shooter)
    addSegment(board.rails, -0.174f, 0.335f, -0.168f, 0.095f, 0.0018f, 0.38f, 0.12f, RailKind::InnerSteel);

    // Return-prevention one-way flap (返しゴム) near inner rail exit (~130 deg)
    // Allows clockwise moving balls to pass into playfield, stops them falling backward into launch channel.
    {
        float aTip = 130.0f * constants::kPi / 180.0f;
        float tx = cx + rIn * std::cos(aTip);
        float ty = cy + rIn * std::sin(aTip);
        float ox = cx + (rOut - 0.001f) * std::cos(aTip);
        float oy = cy + (rOut - 0.001f) * std::sin(aTip);
        // Slightly inward-angled one-way guard
        RailSegment flap;
        flap.ax = tx;
        flap.ay = ty;
        flap.bx = tx + 0.008f;
        flap.by = ty - 0.012f;
        flap.halfThickness = 0.0016f;
        flap.restitution = 0.25f;
        flap.friction = 0.35f;
        flap.kind = RailKind::OneWayFlap;
        // Normal pointing into the playfield (+X, -Y)
        float nx = 0.83f;
        float ny = 0.55f;
        flap.blockNormalX = nx;
        flap.blockNormalY = ny;
        board.rails.push_back(flap);
        (void)ox;
        (void)oy;
    }

    // -------------------------------------------------------------------------
    // 3. LOWER GUTTER WALLS (底面アウト誘導レール)
    // -------------------------------------------------------------------------
    // Left gutter: (-0.168, 0.095) -> (-0.014, 0.044)
    addSegment(board.rails, -0.168f, 0.095f, -0.014f, 0.044f, 0.0022f, 0.32f, 0.14f, RailKind::GutterWall);
    // Right gutter: (+0.168, 0.095) -> (+0.014, 0.044)
    addSegment(board.rails, 0.168f, 0.095f, 0.014f, 0.044f, 0.0022f, 0.32f, 0.14f, RailKind::GutterWall);
    // Bottom safety floor underneath out hole
    addSegment(board.rails, -0.024f, 0.025f, 0.024f, 0.025f, 0.0022f, 0.20f, 0.25f, RailKind::GutterWall);

    // -------------------------------------------------------------------------
    // 4. CENTRAL YAKUMONO & V-ZONE CHAMBER (中央役物 & Vゾーン構造)
    // -------------------------------------------------------------------------
    // Outer acrylic arch framing the V-Zone chamber, with a top entry mouth (width ~36mm)
    // and a right-side warp mouth for right-shooting (右打ち)
    // Left arch wall: (-0.020, 0.376) -> (-0.068, 0.342) -> (-0.062, 0.242)
    addSegment(board.rails, -0.020f, 0.376f, -0.056f, 0.356f, 0.0020f, 0.40f, 0.10f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.056f, 0.356f, -0.068f, 0.312f, 0.0020f, 0.40f, 0.10f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.068f, 0.312f, -0.062f, 0.242f, 0.0020f, 0.40f, 0.10f, RailKind::YakumonoAcrylic);

    // Right arch upper wall (leaves a generous right-entry warp mouth at y=0.295..0.345)
    addSegment(board.rails, 0.020f, 0.376f, 0.056f, 0.358f, 0.0020f, 0.40f, 0.10f, RailKind::YakumonoAcrylic);
    // Right warp intake funnel lip guiding right-shot balls cleanly into the V-Zone chamber
    addSegment(board.rails, 0.094f, 0.312f, 0.064f, 0.296f, 0.0020f, 0.32f, 0.08f, RailKind::YakumonoAcrylic);
    // Right arch lower wall below warp mouth
    addSegment(board.rails, 0.064f, 0.296f, 0.062f, 0.242f, 0.0020f, 0.40f, 0.10f, RailKind::YakumonoAcrylic);

    // Inner V-Zone funnel guides flanking the V-Zone pocket at (0, 0.268)
    // Sloped gently inward so balls entering chamber roll toward V-Zone or stage drains
    addSegment(board.rails, -0.062f, 0.242f, -0.024f, 0.228f, 0.0020f, 0.35f, 0.10f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.062f, 0.242f, 0.024f, 0.228f, 0.0020f, 0.35f, 0.10f, RailKind::YakumonoAcrylic);

    // V-Zone cup walls (central gold pocket around x=0, y=0.266, clear mouth ~21mm)
    addSegment(board.rails, -0.0125f, 0.282f, -0.0125f, 0.256f, 0.0018f, 0.30f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0125f, 0.282f, 0.0125f, 0.256f, 0.0018f, 0.30f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0125f, 0.256f, 0.0125f, 0.256f, 0.0018f, 0.22f, 0.20f, RailKind::YakumonoAcrylic);

    // Heso (ヘソ) pocket cup housing at (0.0, 0.142)
    addSegment(board.rails, -0.0125f, 0.153f, -0.0125f, 0.132f, 0.0018f, 0.30f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.0125f, 0.153f, 0.0125f, 0.132f, 0.0018f, 0.30f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.0125f, 0.132f, 0.0125f, 0.132f, 0.0018f, 0.22f, 0.20f, RailKind::YakumonoAcrylic);

    // Side general pocket cups (一般入賞口)
    // Left pocket at (-0.118, 0.128)
    addSegment(board.rails, -0.130f, 0.139f, -0.130f, 0.118f, 0.0018f, 0.32f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.106f, 0.139f, -0.106f, 0.118f, 0.0018f, 0.32f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, -0.130f, 0.118f, -0.106f, 0.118f, 0.0018f, 0.25f, 0.20f, RailKind::YakumonoAcrylic);

    // Right pocket at (+0.118, 0.128)
    addSegment(board.rails, 0.106f, 0.139f, 0.106f, 0.118f, 0.0018f, 0.32f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.130f, 0.139f, 0.130f, 0.118f, 0.0018f, 0.32f, 0.15f, RailKind::YakumonoAcrylic);
    addSegment(board.rails, 0.106f, 0.118f, 0.130f, 0.118f, 0.0018f, 0.25f, 0.20f, RailKind::YakumonoAcrylic);

    // -------------------------------------------------------------------------
    // 5. OSCILLATING V-GATE (役物内の可動Vゲート羽根)
    // -------------------------------------------------------------------------
    board.vGate.pivotX = 0.0f;
    board.vGate.pivotY = 0.342f;
    board.vGate.armLength = 0.022f;
    board.vGate.halfThickness = 0.0020f;
    board.vGate.angularFreq = 2.2f;
    board.vGate.maxAngle = 0.72f;

    // -------------------------------------------------------------------------
    // 6. WINDMILLS (左右の風車)
    // -------------------------------------------------------------------------
    Windmill leftMill;
    leftMill.x = -0.094f;
    leftMill.y = 0.220f;
    leftMill.radius = 0.0145f;
    leftMill.angle = 0.25f;
    board.windmills.push_back(leftMill);

    Windmill rightMill;
    rightMill.x = 0.094f;
    rightMill.y = 0.220f;
    rightMill.radius = 0.0145f;
    rightMill.angle = -0.25f;
    board.windmills.push_back(rightMill);

    // -------------------------------------------------------------------------
    // 7. POCKETS (ヘソ / Vゾーン / 一般入賞 / アウト)
    // -------------------------------------------------------------------------
    board.pockets.push_back({0.0f, 0.143f, 0.0092f, 15, PocketKind::Heso});
    board.pockets.push_back({0.0f, 0.268f, 0.0095f, 100, PocketKind::VZone});
    board.pockets.push_back({-0.118f, 0.128f, 0.0080f, 10, PocketKind::SideLeft});
    board.pockets.push_back({0.118f, 0.128f, 0.0080f, 10, PocketKind::SideRight});
    board.pockets.push_back({0.0f, 0.040f, 0.0135f, 0, PocketKind::Out});

    // -------------------------------------------------------------------------
    // 8. BRASS PINS (真鍮釘配列) — Real pachinko geometry & Michi-kugi ramp
    // -------------------------------------------------------------------------
    // A. 天釘 (Top dome crown scatter pins, leaving a central lane into Yakumono top mouth)
    addPin(board.pins, 0.0f, 0.494f, PinGroup::Ten, 0.02f);
    addPinPair(board.pins, 0.022f, 0.484f, PinGroup::Ten, 0.02f);
    addPinPair(board.pins, 0.044f, 0.470f, PinGroup::Ten, 0.018f);
    addPin(board.pins, 0.0f, 0.456f, PinGroup::Ten, 0.018f);
    addPinPair(board.pins, 0.028f, 0.440f, PinGroup::Ten, 0.015f);
    addPinPair(board.pins, 0.054f, 0.432f, PinGroup::Ten, 0.015f);
    addPinPair(board.pins, 0.026f, 0.402f, PinGroup::YakumonoGuard, 0.015f);

    // B. ブッコミ釘 (Upper-left bukkomi cluster — classic sweet spot!)
    addPin(board.pins, -0.096f, 0.456f, PinGroup::Bukkomi, 0.022f);
    addPin(board.pins, -0.076f, 0.446f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.118f, 0.432f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.094f, 0.422f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.072f, 0.408f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.136f, 0.404f, PinGroup::Bukkomi, 0.020f);
    addPin(board.pins, -0.112f, 0.390f, PinGroup::Bukkomi, 0.018f);
    addPin(board.pins, -0.088f, 0.378f, PinGroup::Bukkomi, 0.018f);

    // C. 右打ち誘導釘 (Upper-right route feeding balls into the right warp mouth!)
    addPin(board.pins, 0.096f, 0.456f, PinGroup::RightRoute, 0.020f);
    addPin(board.pins, 0.076f, 0.446f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.118f, 0.432f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.094f, 0.420f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.138f, 0.404f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.112f, 0.388f, PinGroup::RightRoute, 0.018f);
    addPin(board.pins, 0.148f, 0.362f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.124f, 0.346f, PinGroup::RightRoute, 0.016f);
    // Dense 3-pin right warp guide bridge directing right-shot balls onto warp lip
    addPin(board.pins, 0.114f, 0.322f, PinGroup::RightRoute, 0.015f);
    addPin(board.pins, 0.103f, 0.317f, PinGroup::RightRoute, 0.015f);

    // D. 中段バラ釘 (Left & right mid-field flanking yakumono)
    addPin(board.pins, -0.146f, 0.360f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.120f, 0.344f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.096f, 0.328f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.148f, 0.312f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.122f, 0.296f, PinGroup::Scatter, 0.016f);
    addPin(board.pins, -0.094f, 0.284f, PinGroup::Scatter, 0.016f);

    addPin(board.pins, 0.150f, 0.308f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.126f, 0.290f, PinGroup::RightRoute, 0.016f);
    addPin(board.pins, 0.096f, 0.278f, PinGroup::RightRoute, 0.016f);

    // E. 寄り釘 (Approach cluster directly above both windmills)
    addPinPair(board.pins, 0.114f, 0.256f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.088f, 0.250f, PinGroup::Yori, 0.018f);
    addPinPair(board.pins, 0.142f, 0.264f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.136f, 0.228f, PinGroup::Yori, 0.016f);
    addPinPair(board.pins, 0.152f, 0.198f, PinGroup::Yori, 0.015f);

    // F. 道釘 (Authentic ~12.2 mm pitch diagonal bridge rolling balls straight toward Heso!)
    // Balls cannot fall straight through the bridge; they cascade & ride inward to the 命釘.
    addPinPair(board.pins, 0.114f, 0.192f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.102f, 0.189f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.090f, 0.186f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.078f, 0.183f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.066f, 0.180f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.054f, 0.177f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.042f, 0.174f, PinGroup::Michi, 0.015f);
    addPinPair(board.pins, 0.030f, 0.171f, PinGroup::Michi, 0.015f);

    // Lower companion row below 道釘 (splits overflow toward side pockets or out)
    addPinPair(board.pins, 0.140f, 0.162f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.082f, 0.150f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.054f, 0.140f, PinGroup::Michi, 0.014f);
    addPinPair(board.pins, 0.032f, 0.128f, PinGroup::Michi, 0.014f);

    // Lower out-lane scatter pins
    addPinPair(board.pins, 0.068f, 0.104f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.042f, 0.094f, PinGroup::Scatter, 0.012f);
    addPinPair(board.pins, 0.020f, 0.086f, PinGroup::Scatter, 0.012f);

    // G. 命釘 (Inochi-kugi — the iconic Heso gate pair!)
    // Center-to-center = 15.2 mm -> clear gap = 13.3 mm (+2.3 mm over 11.0 mm steel ball)
    addPinPair(board.pins, 0.0076f, 0.161f, PinGroup::Inochi, 0.022f);

    // H. Stage deflector pins directly under Yakumono drains
    addPinPair(board.pins, 0.036f, 0.210f, PinGroup::YakumonoGuard, 0.015f);
    addPinPair(board.pins, 0.018f, 0.198f, PinGroup::YakumonoGuard, 0.015f);

    return board;
}

}  // namespace vzone
