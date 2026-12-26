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
        int a = world.spawnBallAt({-0.008f, 0.18f, constants::kBallRadius}, {4.75f, 0.0f, 0.0f}, true);
        int b = world.spawnBallAt({+0.008f, 0.18f, constants::kBallRadius + 0.001f}, {-4.75f, 0.0f, 0.0f}, true);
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
    int idx = world.spawnBallAt({0.0f, 0.056f, constants::kBallRadius}, {0.0f, 1.5f, 0.0f}, true);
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
    int idx = world.spawnBallAt({-0.13f, 0.35f, constants::kBallRadius}, {0.0f, 0.0f, 1.4f}, true);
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

void testCenterStageAndLeftWarpToHeso() {
    PhysicsWorld world(123ULL);
    // Drop a ball into the Left Warp Gate mouth (-0.088, y in [0.256, 0.282]) moving rightward
    int idx = world.spawnBallAt({-0.084f, 0.268f, constants::kBallRadius}, {0.35f, -0.10f, 0.0f}, true);
    assert(idx >= 0);
    bool rolledOnStage = false;
    bool crossedLcd = false;
    for (int step = 0; step < 480 * 5; ++step) {
        world.stepFixed(constants::kSubstepDt);
        const auto& b = world.balls()[idx];
        if (!b.active) break;
        if (std::abs(b.pos.x) < 0.06f && b.pos.y >= 0.200f && b.pos.y <= 0.228f) {
            rolledOnStage = true;
        }
        // Check strict interior of sealed Center LCD panel (above warp chute ceiling & LCD bottom bezel)
        float warpCeilY = (b.pos.x < -0.056f)
            ? (0.282f + (b.pos.x - (-0.088f)) / (-0.056f - (-0.088f)) * (0.234f - 0.282f))
            : 0.234f;
        if (b.pos.x > -0.082f && b.pos.x < 0.082f && b.pos.y > warpCeilY + 0.008f && b.pos.y < 0.415f) {
            crossedLcd = true;
        }
    }
    assert(rolledOnStage && "Warp ball must visibly roll along Curved Center Stage");
    assert(!crossedLcd && "Ball must NEVER enter the sealed Center LCD panel");
    assert(world.telemetry().timeoutCount == 0 && "Stage ball must exit cleanly without stalling");
    std::cout << "[PASS] testCenterStageAndLeftWarpToHeso (heso=" << world.telemetry().hesoHits << ")\n";
}

void testRightHighwayStationsUnit() {
    // 1. Through-Gate is non-capturing and fires exactly once per falling ball
    {
        PhysicsWorld world(77ULL);
        int idx = world.spawnBallAt({0.148f, 0.372f, constants::kBallRadius}, {0.0f, -0.60f, 0.0f}, true);
        assert(idx >= 0);
        int throughCount = 0;
        for (int step = 0; step < 120; ++step) {
            world.stepFixed(constants::kSubstepDt);
            throughCount += world.drainFrameCounts().throughEntries;
        }
        assert(throughCount == 1 && "Through-Gate must trigger once per ball");
        assert(world.telemetry().throughHits == 1);
        assert(world.balls()[idx].active && "Through-Gate must NOT capture/deactivate the ball");
    }

    // 2. Denchu captures ONLY when setDenchuOpen(true)
    {
        PhysicsWorld closedW(88ULL);
        closedW.setDenchuOpen(false);
        closedW.spawnBallAt({0.144f, 0.252f, constants::kBallRadius}, {0.0f, -0.55f, 0.0f}, true);
        for (int step = 0; step < 140; ++step) closedW.stepFixed(constants::kSubstepDt);
        assert(closedW.telemetry().denchuHits == 0 && "Closed Denchu must reject balls");

        PhysicsWorld openW(88ULL);
        openW.setDenchuOpen(true);
        openW.spawnBallAt({0.144f, 0.252f, constants::kBallRadius}, {0.0f, -0.55f, 0.0f}, true);
        int openHits = 0;
        for (int step = 0; step < 140; ++step) {
            openW.stepFixed(constants::kSubstepDt);
            openHits += openW.drainFrameCounts().denchuEntries;
        }
        assert(openHits == 1 && openW.telemetry().denchuHits == 1 && "Open Denchu must capture exactly once");
    }

    // 3. Giant 58 mm Right Attacker captures ONLY when setAttackerOpen(true)
    {
        PhysicsWorld closedW(99ULL);
        closedW.setAttackerOpen(false);
        closedW.spawnBallAt({0.126f, 0.168f, constants::kBallRadius}, {0.0f, -0.65f, 0.0f}, true);
        for (int step = 0; step < 120; ++step) closedW.stepFixed(constants::kSubstepDt);
        assert(closedW.telemetry().attackerHits == 0 && "Closed Attacker must reject balls");

        PhysicsWorld openW(99ULL);
        openW.setAttackerOpen(true);
        int creditsBefore = openW.telemetry().credits;
        openW.spawnBallAt({0.126f, 0.168f, constants::kBallRadius}, {0.0f, -0.65f, 0.0f}, true);
        int openHits = 0;
        for (int step = 0; step < 120; ++step) {
            openW.stepFixed(constants::kSubstepDt);
            openHits += openW.drainFrameCounts().attackerEntries;
        }
        assert(openHits == 1 && openW.telemetry().attackerHits == 1 && "Open Attacker must capture exactly once");
        assert(openW.telemetry().credits == creditsBefore + 15 && "Right Attacker must pay 15 balls");
    }

    std::cout << "[PASS] testRightHighwayStationsUnit\n";
}

void testNailLab01MmGroupAdjustment() {
    PhysicsWorld world(42ULL);
    std::vector<size_t> inochiIdx;
    for (size_t i = 0; i < world.board().pins.size(); ++i) {
        if (world.board().pins[i].group == PinGroup::Inochi) inochiIdx.push_back(i);
    }
    assert(inochiIdx.size() == 2);
    float baseGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    assert(std::abs(baseGap - 0.0148f) < 1e-5f);
    world.setNailLabOffsetsMm(0.8f, 0.4f, -0.2f, 0.5f);
    float widenedGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    assert(std::abs((widenedGap - baseGap) - 0.0008f) < 1e-6f);
    world.resetNailOffsets();
    float restoredGap = std::abs(world.board().pins[inochiIdx[0]].x - world.board().pins[inochiIdx[1]].x);
    assert(std::abs(restoredGap - baseGap) < 1e-6f);
    std::cout << "[PASS] testNailLab01MmGroupAdjustment\n";
}

void test1024BallBallisticsAndRightHighway() {
    struct PowerStats {
        float power;
        int enteredField = 0;
        int firstBukkomi = 0;
        int firstTen = 0;
        int firstRight = 0;
        int reachedRightHighway = 0;
        int crossedLcd = 0;
        int heso = 0;
        int side = 0;
        int through = 0;
        int denchu = 0;
        int attacker = 0;
        int out = 0;
        int timeouts = 0;
    };

    auto runSweep = [](float p, bool denchuOpen, bool attackerOpen) {
        PowerStats st{p};
        for (int seed = 1; seed <= 256; ++seed) {
            PhysicsWorld w(static_cast<uint64_t>(seed) * 1315423911ULL);
            w.setDenchuOpen(denchuOpen);
            w.setAttackerOpen(attackerOpen);
            w.fireBall(p);

            bool sawRight = false;
            bool sawLcd = false;
            int8_t firstPin = -1;
            bool leftLauncher = false;

            for (int step = 0; step < 480 * 14; ++step) {
                w.stepFixed(constants::kSubstepDt);
                const auto& b = w.balls()[0];
                if (b.active) {
                    if (b.exitedLauncher) leftLauncher = true;
                    if (b.pos.x > 0.092f && b.pos.y < 0.420f) sawRight = true;
                    float warpCeilY = (b.pos.x < -0.056f)
                        ? (0.282f + (b.pos.x - (-0.088f)) / (-0.056f - (-0.088f)) * (0.234f - 0.282f))
                        : 0.234f;
                    if (b.pos.x > -0.082f && b.pos.x < 0.082f && b.pos.y > warpCeilY + 0.008f && b.pos.y < 0.415f) {
                        sawLcd = true;
                    }
                    if (firstPin < 0 && b.firstPinGroup >= 0) firstPin = b.firstPinGroup;
                } else {
                    if (firstPin < 0 && b.firstPinGroup >= 0) firstPin = b.firstPinGroup;
                    break;
                }
            }

            auto t = w.telemetry();
            if (leftLauncher) st.enteredField++;
            if (sawRight) st.reachedRightHighway++;
            if (sawLcd) st.crossedLcd++;
            if (firstPin == static_cast<int8_t>(PinGroup::Bukkomi)) st.firstBukkomi++;
            if (firstPin == static_cast<int8_t>(PinGroup::Ten)) st.firstTen++;
            if (firstPin == static_cast<int8_t>(PinGroup::RightRoute)) st.firstRight++;
            st.heso += t.hesoHits;
            st.side += t.sideHits;
            st.through += t.throughHits;
            st.denchu += t.denchuHits;
            st.attacker += t.attackerHits;
            st.out += t.outCount;
            st.timeouts += t.timeoutCount;
        }
        return st;
    };

    auto printStats = [](const char* label, const PowerStats& st) {
        std::cout << "  [" << label << " p=" << st.power << "] field=" << st.enteredField
                  << " 1st(Buk=" << st.firstBukkomi << ",Ten=" << st.firstTen << ",Rgt=" << st.firstRight
                  << ") rHwy=" << st.reachedRightHighway
                  << " lcd=" << st.crossedLcd
                  << " heso=" << st.heso << " side=" << st.side
                  << " thr=" << st.through << " den=" << st.denchu << " atk=" << st.attacker
                  << " out=" << st.out << " to=" << st.timeouts << "\n";
    };

    // Baseline 1,024-ball sweep across 4 handle powers (Denchu & Attacker closed)
    PowerStats sChoro = runSweep(0.25f, false, false);
    PowerStats sBukkomi = runSweep(0.50f, false, false);
    PowerStats sTen = runSweep(0.70f, false, false);
    PowerStats sRightClosed = runSweep(0.92f, false, false);

    printStats("Choro       ", sChoro);
    printStats("Bukkomi     ", sBukkomi);
    printStats("Ten         ", sTen);
    printStats("Right-Closed", sRightClosed);

    // Right-Shooting Highway station sweeps (p = 0.92)
    PowerStats sRightDenchu = runSweep(0.92f, true, false);
    PowerStats sRightAttacker = runSweep(0.92f, false, true);
    printStats("Right-Denchu", sRightDenchu);
    printStats("Right-Attack", sRightAttacker);

    // 1. ZERO timeouts & ZERO LCD glass crossings across all sweeps!
    for (const auto& r : {sChoro, sBukkomi, sTen, sRightClosed, sRightDenchu, sRightAttacker}) {
        assert(r.timeouts == 0 && "Zero timeouts required across all balls");
        assert(r.crossedLcd == 0 && "No ball may ever cross the sealed Center LCD glass");
    }

    // 2. Choro (0.25) enters left playfield
    assert(sChoro.enteredField > 100 && "Choro power 0.25 must enter playfield");

    // 3. Bukkomi (0.50) strikes left Bukkomi pins, hits Heso >= 8/256, 0 right-highway hits!
    assert(sBukkomi.firstBukkomi >= 80 && "Bukkomi power 0.50 must primarily strike left Bukkomi pins");
    assert(sBukkomi.heso >= 8 && "Bukkomi power 0.50 must produce >= 8/256 Heso hits");
    assert(sBukkomi.reachedRightHighway == 0 && "Bukkomi power 0.50 must have 0 Right-Shooting Highway hits");

    // 4. Ten (0.70) strikes top crown Ten pins
    assert(sTen.firstTen >= 60 && "Ten power 0.70 must strike top crown Ten pins");

    // 5. Right-Shoot (0.92) cleanly enters Right-Shooting Highway & hits all 3 stations
    assert(sRightClosed.through >= 180 && "Right-Shoot must pass Through-Gate >= 180/256");
    assert(sRightClosed.denchu == 0 && "Closed Denchu must record 0 entries");
    assert(sRightClosed.attacker == 0 && "Closed Attacker must record 0 entries");

    assert(sRightDenchu.through >= 180 && "Right-Shoot (Denchu open) must pass Through-Gate >= 180/256");
    assert(sRightDenchu.denchu >= 80 && "Open Denchu must capture >= 80/256 right-shot balls");
    assert(sRightDenchu.attacker == 0 && "Closed Attacker must record 0 entries when only Denchu is open");

    assert(sRightAttacker.through >= 180 && "Right-Shoot (Attacker open) must pass Through-Gate >= 180/256");
    assert(sRightAttacker.denchu == 0 && "Closed Denchu must record 0 entries when only Attacker is open");
    assert(sRightAttacker.attacker >= 150 && "Open Giant Right Attacker must capture >= 150/256 right-shot balls");

    std::cout << "[PASS] test1024BallBallisticsAndRightHighway\n";
}

}  // namespace

int main() {
    testRealWorldConstants();
    testResetBitExactDeterminism();
    testCcdPreventsPinAndBallTunneling();
    testDirectionalPocketRejectsUpwardBall();
    testGlassClearanceAnd3DBounce();
    testCenterStageAndLeftWarpToHeso();
    testRightHighwayStationsUnit();
    testNailLab01MmGroupAdjustment();
    test1024BallBallisticsAndRightHighway();
    std::cout << "All VZone C++20 physics & Right-Shooting Highway tests passed!\n";
    return 0;
}
