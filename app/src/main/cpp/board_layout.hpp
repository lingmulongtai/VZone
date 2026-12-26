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

    // Launch lane reference coordinates
    Vec2 launchOrigin{-0.1926f, 0.068f};
    Vec2 domeCenter{0.0f, 0.335f};
    float outerDomeRadius = 0.200f;
    float innerDomeRadius = 0.1852f;
};

BoardLayout createStandardVZoneBoard();

}  // namespace vzone
