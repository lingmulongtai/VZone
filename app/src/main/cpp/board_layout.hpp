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
    KruunDish kruun;

    // Launch lane reference coordinates (17.2 mm center-to-center, 14.0 mm clear width)
    Vec2 launchOrigin{-0.1934f, 0.068f};
    Vec2 domeCenter{0.0f, 0.335f};
    float outerDomeRadius = 0.2020f;
    float innerDomeRadius = 0.1848f;
};

BoardLayout createStandardVZoneBoard();

}  // namespace vzone
