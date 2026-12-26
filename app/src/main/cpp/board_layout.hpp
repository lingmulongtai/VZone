#pragma once

#include <vector>
#include "physics_types.hpp"

namespace vzone {

struct BoardLayout {
    std::vector<BrassPin> pins;
    std::vector<RailSegment> rails;
    std::vector<Windmill> windmills;
    std::vector<Pocket> pockets;
    OscillatingGate vGate;

    // Launch lane reference coordinates:
    // Outer radius = 0.2020 m, Inner radius = 0.1848 m (17.2 mm center-to-center;
    // minus 3.2 mm combined rail thickness -> 14.0 mm clear channel for 11.0 mm ball = 3.0 mm smooth play)
    Vec2 launchOrigin{-0.1934f, 0.068f};
    Vec2 domeCenter{0.0f, 0.335f};
    float outerDomeRadius = 0.2020f;
    float innerDomeRadius = 0.1848f;
};

BoardLayout createStandardVZoneBoard();

}  // namespace vzone
