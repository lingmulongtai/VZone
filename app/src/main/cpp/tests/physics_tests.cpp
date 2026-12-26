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

void testResetBitExactDeterminism() {
    PhysicsWorld world(777ULL);
    assert(world.fireBall(0.50f));
    float speed1 = world.telemetry().lastLaunchSpeed;
    world.reset(777ULL);
    assert(world.fireBall(0.50f));
    float speed2 = world.telemetry().lastLaunchSpeed;
    assert(std::abs(speed1 - speed2) < 1e-7f);
    std::cout << "[PASS] testResetBitExactDeterminism (v0=" << speed1 << ")\n";
}

void testCcdPreventsPinAndBallTunneling() {
    // 1. High-speed ball vs brass pin
    {
        PhysicsWorld world(42ULL);
        const BrassPin& targetPin = world.board().pins.front();
        int idx = world.spawnBallAt(
            {targetPin.x, targetPin.y - 0.025f, constants::kBallRadius},
            {0.0f, 6.5f, 0.0f},
            true
        );
        assert(idx >= 0);
        bool hitPin = false;
        world.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) hitPin = true;
        });
        for (int i = 0; i < 40; ++i) world.stepFixed(constants::kSubstepDt);
        assert(hitPin);
        assert(world.balls()[idx].pos.y < targetPin.y);
    }

    // 2. Two 4.75 m/s balls crossing head-on must collide (no tunneling) and respect Z bounds
    {
        PhysicsWorld world(43ULL);
        int a = world.spawnBallAt({-0.008f, 0.30f, constants::kBallRadius}, {4.75f, 0.0f, 0.0f}, true);
        int b = world.spawnBallAt({+0.008f, 0.30f, constants::kBallRadius + 0.001f}, {-4.75f, 0.0f, 0.0f}, true);
        assert(a >= 0 && b >= 0);
        bool hitBall = false;
        world.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelSteelBall) hitBall = true;
        });
        for (int i = 0; i < 15; ++i) {
            world.stepFixed(constants::kSubstepDt);
            for (int idx : {a, b}) {
                if (world.balls()[idx].active) {
                    assert(world.balls()[idx].pos.z >= constants::kBoardFaceZ + constants::kBallRadius - 1e-5f);
                    assert(world.balls()[idx].pos.z <= constants::kFrontGlassZ - constants::kBallRadius + 1e-5f);
                }
            }
        }
        assert(hitBall && "High-speed crossing balls must trigger swept TOI collision");
    }
    std::cout << "[PASS] testCcdPreventsPinAndBallTunneling\n";
}

void testDirectionalPocketRejectsUpwardBall() {
    PhysicsWorld world(55ULL);
    // Spawn a ball moving upward just below the Out pocket plane; it must NOT be captured!
    int idx = world.spawnBallAt({0.0f, 0.038f, constants::kBallRadius}, {0.0f, 1.5f, 0.0f}, true);
    assert(idx >= 0);
    for (int i = 0; i < 12; ++i) {
        world.stepFixed(constants::kSubstepDt);
    }
    assert(world.balls()[idx].active && "Upward-moving ball must not be captured by Out pocket");
    assert(world.telemetry().outCount == 0);
    std::cout << "[PASS] testDirectionalPocketRejectsUpwardBall\n";
}

void testGlassClearanceAnd3DBounce() {
    PhysicsWorld world(999ULL);
    // Spawn outside central Kruun dish to verify front-glass 3D bounce
    int idx = world.spawnBallAt({-0.12f, 0.35f, constants::kBallRadius}, {0.0f, 0.0f, 1.4f}, true);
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
    assert(hitGlass);
    std::cout << "[PASS] testGlassClearanceAnd3DBounce\n";
}

void testKruunSwirlAnd3HoleMechanics() {
    int vWins = 0;
    int stageDrops = 0;
    int totalSwirlSteps = 0;

    for (int seed = 1; seed <= 36; ++seed) {
        PhysicsWorld world(static_cast<uint64_t>(seed) * 2654435761ULL);
        // Drop ball cleanly into top-right of Kruun saucer with realistic entry velocity
        float vx = -0.55f + (seed % 9) * 0.12f;
        int idx = world.spawnBallAt({0.024f, 0.330f, constants::kBallRadius + 0.002f}, {vx, -0.45f, 0.0f}, true);
        assert(idx >= 0);

        int dwellSteps = 0;
        for (int step = 0; step < 480 * 5; ++step) {
            world.stepFixed(constants::kSubstepDt);
            const auto& b = world.balls()[idx];
            if (b.active && b.inKruun) dwellSteps++;
            auto fc = world.drainFrameCounts();
            vWins += fc.vZoneEntries;
            stageDrops += fc.kruunStageDrops;
            if (!b.active || (!b.inKruun && dwellSteps > 10)) break;
        }
        assert(dwellSteps >= 120 && "Kruun ball must swirl visibly (>=0.25s) before dropping into a hole");
        totalSwirlSteps += dwellSteps;
    }

    assert(vWins >= 3 && "3-hole Kruun must produce genuine V-Zone hits");
    assert(stageDrops >= 8 && "3-hole Kruun must eject non-V balls onto the Lower Stage");
    float avgDwellSec = (static_cast<float>(totalSwirlSteps) / 36.0f) / 480.0f;
    std::cout << "[PASS] testKruunSwirlAnd3HoleMechanics (avgSwirl=" << avgDwellSec
              << "s, V=" << vWins << ", stageDrops=" << stageDrops << ")\n";
}

void testKruunSingleCaptureAndAttackerGate() {
    // 1. A single ball dropping straight into the Kruun V-hole must trigger AT MOST 1 V-Zone hit
    {
        PhysicsWorld world(77ULL);
        int idx = world.spawnBallAt({0.0f, 0.270f + 0.008f, constants::kBallRadius}, {0.0f, -0.35f, 0.0f}, true);
        assert(idx >= 0);
        int totalV = 0;
        for (int step = 0; step < 240; ++step) {
            world.stepFixed(constants::kSubstepDt);
            totalV += world.drainFrameCounts().vZoneEntries;
        }
        assert(totalV <= 1 && "Single ball in Kruun must never trigger duplicate V-Zone hits");
        assert(world.telemetry().vZoneHits <= 1);
    }

    // 2. Motorized lower-right Attacker only captures when setAttackerOpen(true)
    {
        PhysicsWorld closedWorld(88ULL);
        closedWorld.setAttackerOpen(false);
        closedWorld.spawnBallAt({0.095f, 0.088f + 0.020f, constants::kBallRadius}, {0.0f, -0.65f, 0.0f}, true);
        for (int step = 0; step < 120; ++step) closedWorld.stepFixed(constants::kSubstepDt);
        assert(closedWorld.drainFrameCounts().attackerEntries == 0 && "Closed Attacker must reject balls");

        PhysicsWorld openWorld(88ULL);
        openWorld.setAttackerOpen(true);
        openWorld.spawnBallAt({0.095f, 0.088f + 0.020f, constants::kBallRadius}, {0.0f, -0.65f, 0.0f}, true);
        int openHits = 0;
        for (int step = 0; step < 120; ++step) {
            openWorld.stepFixed(constants::kSubstepDt);
            openHits += openWorld.drainFrameCounts().attackerEntries;
        }
        assert(openHits == 1 && "Open Attacker must capture falling right-shoot ball exactly once");
    }
    std::cout << "[PASS] testKruunSingleCaptureAndAttackerGate\n";
}

void testNailLab01MmGroupAdjustment() {
    PhysicsWorld world(42ULL);
    // Find the two Inochi pins
    std::vector<size_t> inochiIdx;
    for (size_t i = 0; i < world.board().pins.size(); ++i) {
        if (world.board().pins[i].group == PinGroup::Inochi) inochiIdx.push_back(i);
    }
    assert(inochiIdx.size() == 2);
    float baseGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    world.setNailLabOffsetsMm(0.8f, 0.4f, -0.2f, 0.5f);
    float widenedGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    assert(std::abs((widenedGap - baseGap) - 0.0008f) < 1e-6f);
    world.resetNailOffsets();
    float restoredGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    assert(std::abs(restoredGap - baseGap) < 1e-6f);
    std::cout << "[PASS] testNailLab01MmGroupAdjustment\n";
}

void test256SeedBallisticCalibration() {
    struct PowerStats {
        float power;
        int enteredField = 0;
        int firstBukkomi = 0;
        int firstTen = 0;
        int firstRight = 0;
        int reachedRight = 0;
        int heso = 0;
        int vzone = 0;
        int side = 0;
        int out = 0;
        int timeouts = 0;
    };

    const float powers[] = {0.25f, 0.50f, 0.70f, 0.92f};
    std::vector<PowerStats> results;

    for (float p : powers) {
        PowerStats st{p};
        for (int seed = 1; seed <= 256; ++seed) {
            PhysicsWorld w(static_cast<uint64_t>(seed) * 1315423911ULL);
            // Randomize V-Gate phase across seeds so V-Zone timing is realistically sampled
            for (int pre = 0; pre < (seed % 96) * 5; ++pre) {
                w.stepFixed(constants::kSubstepDt);
            }
            w.fireBall(p);
            bool sawRight = false;
            int8_t firstPin = -1;
            bool leftLauncher = false;
            for (int step = 0; step < 480 * 14; ++step) {
                w.stepFixed(constants::kSubstepDt);
                const auto& b = w.balls()[0];
                if (b.active) {
                    if (b.exitedLauncher) leftLauncher = true;
                    if (b.pos.x > 0.08f) sawRight = true;
                    if (firstPin < 0 && b.firstPinGroup >= 0) firstPin = b.firstPinGroup;
                } else {
                    if (firstPin < 0 && b.firstPinGroup >= 0) firstPin = b.firstPinGroup;
                    break;
                }
            }
            auto t = w.telemetry();
            if (leftLauncher) st.enteredField++;
            if (sawRight) st.reachedRight++;
            if (firstPin == static_cast<int8_t>(PinGroup::Bukkomi)) st.firstBukkomi++;
            if (firstPin == static_cast<int8_t>(PinGroup::Ten)) st.firstTen++;
            if (firstPin == static_cast<int8_t>(PinGroup::RightRoute)) st.firstRight++;
            st.heso += t.hesoHits;
            st.vzone += t.vZoneHits;
            st.side += t.sideHits;
            st.out += t.outCount;
            st.timeouts += t.timeoutCount;
        }
        std::cout << "  [256-seed p=" << st.power << "] field=" << st.enteredField
                  << " 1st(Buk=" << st.firstBukkomi << ",Ten=" << st.firstTen << ",Rgt=" << st.firstRight
                  << ") reachR=" << st.reachedRight
                  << " heso=" << st.heso << " vzone=" << st.vzone
                  << " side=" << st.side << " out=" << st.out
                  << " timeouts=" << st.timeouts << "\n";
        results.push_back(st);
    }

    // Assertions verifying genuine shooting control & zero stuck balls
    for (const auto& r : results) {
        assert(r.timeouts == 0 && "No ball may stall for 24s on Michi pins");
    }
    assert(results[0].enteredField > 100 && "Choro power 0.25 must enter playfield");
    assert(results[1].firstBukkomi > 80 && "Bukkomi power 0.50 must primarily strike Bukkomi pins");
    assert(results[2].firstTen > 60 && "Ten-uchi power 0.70 must strike Ten crown pins");
    assert(results[3].reachedRight > 200 && "Right-shooting power 0.92 must carry balls to right side");
    std::cout << "[PASS] test256SeedBallisticCalibration\n";
}

}  // namespace

int main() {
    testRealWorldConstants();
    testResetBitExactDeterminism();
    testCcdPreventsPinAndBallTunneling();
    testDirectionalPocketRejectsUpwardBall();
    testGlassClearanceAnd3DBounce();
    testKruunSwirlAnd3HoleMechanics();
    testKruunSingleCaptureAndAttackerGate();
    testNailLab01MmGroupAdjustment();
    test256SeedBallisticCalibration();
    std::cout << "All VZone C++20 physics & ballistic tests passed!\n";
    return 0;
}
