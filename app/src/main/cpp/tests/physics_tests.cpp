#include <cassert>
#include <cmath>
#include <iostream>
#include <vector>

#include "physics_world.hpp"

using namespace vzone;

namespace {

void testRealWorldConstants() {
    assert(std::abs(constants::kBallDiameter - 0.0110f) < 1e-6f);
    assert(std::abs(constants::kBallRadius - 0.0055f) < 1e-6f);
    assert(std::abs(constants::kBallMass - 0.0055f) < 1e-6f);
    assert(std::abs(constants::kSubstepHz - 480.0f) < 1e-4f);
    float gExpectedY = -constants::kGravity * std::cos(constants::kBoardTiltRad);
    float gExpectedZ = -constants::kGravity * std::sin(constants::kBoardTiltRad);
    assert(std::abs(constants::kGravityY - gExpectedY) < 1e-3f);
    assert(std::abs(constants::kGravityZ - gExpectedZ) < 1e-3f);
    std::cout << "[PASS] testRealWorldConstants\n";
}

void testDeterminism() {
    PhysicsWorld w1(123456789ULL);
    PhysicsWorld w2(123456789ULL);
    w1.setHandleState(0.55f, true);
    w2.setHandleState(0.55f, true);

    for (int i = 0; i < 480 * 4; ++i) {
        w1.stepFixed(constants::kSubstepDt);
        w2.stepFixed(constants::kSubstepDt);
    }

    auto t1 = w1.telemetry();
    auto t2 = w2.telemetry();
    assert(t1.ballsFired == t2.ballsFired && t1.ballsFired >= 6);
    assert(t1.activeBalls == t2.activeBalls);
    assert(std::abs(t1.lastLaunchSpeed - t2.lastLaunchSpeed) < 1e-6f);

    float buf1[constants::kMaxActiveBalls * 7];
    float buf2[constants::kMaxActiveBalls * 7];
    int n1 = w1.writeActiveBallTransforms(buf1, constants::kMaxActiveBalls);
    int n2 = w2.writeActiveBallTransforms(buf2, constants::kMaxActiveBalls);
    assert(n1 == n2);
    for (int i = 0; i < n1 * 7; ++i) {
        assert(std::abs(buf1[i] - buf2[i]) < 1e-6f);
    }
    std::cout << "[PASS] testDeterminism (fired=" << t1.ballsFired << ")\n";
}

void testCcdPreventsPinTunneling() {
    PhysicsWorld world(42ULL);
    // Find top-center Ten pin at (0.0, 0.494)
    const BrassPin& targetPin = world.board().pins.front();
    // Fire a ball directly upward at 6.5 m/s (faster than max launcher speed) aimed straight at pin center
    int idx = world.spawnBallAt(
        {targetPin.x, targetPin.y - 0.025f, constants::kBallRadius},
        {0.0f, 6.5f, 0.0f},
        true
    );
    assert(idx >= 0);

    bool hitPin = false;
    world.setEventCallback([&](const CollisionEvent& ev) {
        if (ev.pair == MaterialPair::SteelBrassPin) {
            hitPin = true;
        }
    });

    for (int i = 0; i < 40; ++i) {
        world.stepFixed(constants::kSubstepDt);
    }

    assert(hitPin && "High-speed ball must collide with brass pin without tunneling");
    // Ball must have bounced back (y below pin) instead of passing through
    assert(world.balls()[idx].pos.y < targetPin.y);
    std::cout << "[PASS] testCcdPreventsPinTunneling\n";
}

void testBukkomiAndRightRouteFlow() {
    // Verify bukkomi power (0.50) enters playfield and hits brass nails,
    // and right-shooting power (0.90) reaches right side (x > 0.08).
    PhysicsWorld bukkomiWorld(777ULL);
    bukkomiWorld.setHandleState(0.52f, true);
    int pinHits = 0;
    bukkomiWorld.setEventCallback([&](const CollisionEvent& ev) {
        if (ev.pair == MaterialPair::SteelBrassPin) ++pinHits;
    });
    for (int i = 0; i < 480 * 8; ++i) {
        bukkomiWorld.stepFixed(constants::kSubstepDt);
    }
    auto tb = bukkomiWorld.telemetry();
    assert(tb.ballsFired >= 10);
    assert(pinHits >= 15);
    assert(tb.outCount + tb.hesoHits + tb.vZoneHits + tb.sideHits >= 3);

    PhysicsWorld rightWorld(888ULL);
    bool reachedRight = false;
    rightWorld.setHandleState(0.92f, true);
    for (int i = 0; i < 480 * 5; ++i) {
        rightWorld.stepFixed(constants::kSubstepDt);
        for (const auto& b : rightWorld.balls()) {
            if (b.active && b.pos.x > 0.09f) {
                reachedRight = true;
            }
        }
    }
    assert(reachedRight && "Right-shooting handle power must carry balls over top dome to right field");
    std::cout << "[PASS] testBukkomiAndRightRouteFlow (pinHits=" << pinHits
              << ", heso=" << tb.hesoHits << ", vzone=" << tb.vZoneHits
              << ", out=" << tb.outCount << ")\n";
}

void testGlassClearanceAnd3DBounce() {
    PhysicsWorld world(999ULL);
    int idx = world.spawnBallAt({0.0f, 0.30f, constants::kBallRadius}, {0.0f, 0.0f, 1.4f}, true);
    assert(idx >= 0);

    bool hitGlass = false;
    world.setEventCallback([&](const CollisionEvent& ev) {
        if (ev.pair == MaterialPair::SteelGlass) hitGlass = true;
    });
    for (int i = 0; i < 60; ++i) {
        world.stepFixed(constants::kSubstepDt);
        const auto& b = world.balls()[idx];
        assert(b.pos.z >= constants::kBoardFaceZ + constants::kBallRadius - 1e-5f);
        assert(b.pos.z <= constants::kFrontGlassZ - constants::kBallRadius + 1e-5f);
    }
    assert(hitGlass && "Fast Z bounce must strike front glass and stay within clearance");
    std::cout << "[PASS] testGlassClearanceAnd3DBounce\n";
}

void testPin01MmAdjustment() {
    PhysicsWorld world(111ULL);
    float origX = world.board().pins[0].x;
    assert(world.adjustPinOffsetMm(0, 0.3f, -0.2f));
    assert(std::abs((world.board().pins[0].x - origX) - 0.0003f) < 1e-6f);
    std::cout << "[PASS] testPin01MmAdjustment\n";
}

}  // namespace

int main() {
    testRealWorldConstants();
    testDeterminism();
    testCcdPreventsPinTunneling();
    testBukkomiAndRightRouteFlow();
    testGlassClearanceAnd3DBounce();
    testPin01MmAdjustment();
    std::cout << "All VZone C++20 physics tests passed!\n";
    return 0;
}
