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
    addSegment(board.rails, -rIn, 0.100f, -0.022f, 0.056f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
    // Bottom-right sloped collector rail from (+0.182, 0.145) -> (+0.022, 0.058)
    addSegment(board.rails, 0.182f, 0.145f, 0.022f, 0.058f, 0.0020f, 0.28f, 0.10f, RailKind::GutterWall);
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
    // Center Out Pocket (アウト口)
    board.pockets.push_back({0.0f, 0.056f, 0.0165f, 0.0190f, 0.064f, 0, PocketKind::Out});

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

    // B. ブッコミ釘 (Upper-left Bukkomi cluster, x in [-0.172, -0.105], y in [0.365, 0.440])
    //    Plus two upper-left bukkomi gate pins catching the p=0.50 exit arc cleanly
    addPin(board.pins, -0.106f, 0.458f, PinGroup::Bukkomi, 0.020f);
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

}  // namespace vzone
