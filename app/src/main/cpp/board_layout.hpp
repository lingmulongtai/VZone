#pragma once

#include <vector>
#include "physics_types.hpp"

namespace vzone {

// Shared 1:1 coordinate contract for molded polycarbonate playfield plastic guides
// (synced directly with ProceduralMeshes.kt 3D translucent guide & chrome trim builders).
namespace plastic_guides {
inline constexpr Vec2 kDigipachiRightIntakeHood[7] = {
    {0.120f, 0.494f},
    {0.146f, 0.473f},
    {0.168f, 0.445f},
    {0.184f, 0.412f},
    {0.188f, 0.382f},
    {0.173f, 0.357f},
    {0.197f, 0.335f}
};

inline constexpr Vec2 kHanemonoRightShoulderHood[5] = {
    {0.145f, 0.474f},
    {0.168f, 0.444f},
    {0.185f, 0.410f},
    {0.195f, 0.372f},
    {0.202f, 0.335f}
};
}  // namespace plastic_guides

struct BoardLayout {
    std::vector<BrassPin> pins;
    std::vector<RailSegment> rails;
    std::vector<Windmill> windmills;
    std::vector<Pocket> pockets;
    OscillatingGate vGate;
    KruunDish kruun;
    KruunDish upperKruun;
    bool hasUpperKruun = false;
    KickBumper kickBumper;

    // Launch lane reference coordinates (17.2 mm center-to-center, 14.0 mm clear width)
    Vec2 launchOrigin{-0.1934f, 0.068f};
    Vec2 domeCenter{0.0f, 0.335f};
    float outerDomeRadius = 0.2020f;
    float innerDomeRadius = 0.1848f;

    // Hanemono mechanical wing geometry (Mode 1, 5, 7)
    Vec2 leftWingPivot{-0.068f, 0.372f};
    Vec2 rightWingPivot{0.068f, 0.372f};
    float wingBladeLength = 0.036f;
    float wingHalfThickness = 0.0020f;

    static BoardLayout createFlagshipLayout();
    static BoardLayout createHanemonoLayout();
    static BoardLayout createOceanWideLayout();
    static BoardLayout createCyberSlalomLayout();
    static BoardLayout createGoldMiniKruunLayout();
    static BoardLayout createHanemonoRouletteLayout();
    static BoardLayout createPinballChuteLayout();
    static BoardLayout createTripleKruunTowerLayout();
    static BoardLayout createForMode(int32_t mode);
};

BoardLayout createStandardVZoneBoard();

}  // namespace vzone
