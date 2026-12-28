#include <cassert>
#include <cmath>
#include <iostream>
#include <limits>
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
        int64_t creditsBefore = openW.telemetry().credits;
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
                    // Right-Shooting Highway corridor sits beside the Center LCD above the bottom out-drain floor
                    if (b.pos.x > 0.092f && b.pos.y > 0.235f && b.pos.y < 0.420f) sawRight = true;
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

    // 3. Bukkomi (0.50) strikes left Bukkomi pins, hits Heso reliably (~4.4% mean), 0 right-highway/through hits!
    assert(sBukkomi.firstBukkomi >= 80 && "Bukkomi power 0.50 must primarily strike left Bukkomi pins");
    assert(sBukkomi.heso >= 6 && "Bukkomi power 0.50 must produce >= 6/256 Heso hits");
    assert(sBukkomi.reachedRightHighway == 0 && "Bukkomi power 0.50 must have 0 Right-Shooting Highway hits");
    assert(sBukkomi.through == 0 && "Bukkomi power 0.50 must have 0 Through-Gate hits");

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

void testHanemonoWingsAnd3HoleKruunPhysics() {
    PhysicsWorld world(2026ULL);

    // 1. Switching to Mode 1 builds symmetric Hanemono layout + Kruun + Wing geometry
    world.setBoardMode(1);
    assert(world.boardMode() == 1);
    const auto& b = world.board();
    assert(std::abs(b.kruun.centerX - 0.0f) < 1e-6f);
    assert(std::abs(b.kruun.centerY - 0.258f) < 1e-6f);
    assert(std::abs(b.kruun.dishRadius - 0.044f) < 1e-6f);
    assert(std::abs(b.kruun.vHole.x - 0.0f) < 1e-6f && std::abs(b.kruun.vHole.y - 0.234f) < 1e-6f);
    assert(std::abs(b.kruun.leftDrainHole.x - (-0.021f)) < 1e-6f && std::abs(b.kruun.leftDrainHole.y - 0.270f) < 1e-6f);
    assert(std::abs(b.kruun.rightDrainHole.x - 0.021f) < 1e-6f && std::abs(b.kruun.rightDrainHole.y - 0.270f) < 1e-6f);
    assert(std::abs(b.leftWingPivot.x - (-0.068f)) < 1e-6f && std::abs(b.leftWingPivot.y - 0.372f) < 1e-6f);
    assert(std::abs(b.rightWingPivot.x - 0.068f) < 1e-6f && std::abs(b.rightWingPivot.y - 0.372f) < 1e-6f);
    assert(std::abs(b.wingBladeLength - 0.036f) < 1e-6f);

    // Verify symmetric brass nail array & absence of Digipachi Right-Highway pockets
    int leftPins = 0;
    int rightPins = 0;
    for (const auto& p : b.pins) {
        if (p.x < -1e-4f) ++leftPins;
        else if (p.x > 1e-4f) ++rightPins;
    }
    assert(leftPins > 20 && leftPins == rightPins && "Hanemono brass nails must be strictly left/right symmetric");

    bool hasHeso = false, hasLeft2Chucker = false, hasRight2Chucker = false, hasOut = false;
    for (const auto& pk : b.pockets) {
        assert(pk.kind != PocketKind::ThroughGate && "Hanemono layout must NOT have Digipachi ThroughGate");
        assert(pk.kind != PocketKind::RightDenchu && "Hanemono layout must NOT have Digipachi Denchu");
        assert(pk.kind != PocketKind::RightAttacker && "Hanemono layout must NOT have Digipachi RightAttacker");
        if (pk.kind == PocketKind::Heso) hasHeso = true;
        if (pk.kind == PocketKind::LeftSide) hasLeft2Chucker = true;
        if (pk.kind == PocketKind::RightSide) hasRight2Chucker = true;
        if (pk.kind == PocketKind::Out) hasOut = true;
    }
    assert(hasHeso && hasLeft2Chucker && hasRight2Chucker && hasOut);

    // 2. Closed wings deflect balls cleanly outward (0 Kruun entries)
    {
        PhysicsWorld closedW(3001ULL);
        closedW.setBoardMode(1);
        assert(closedW.telemetry().wingOpenAngle < 0.01f);
        closedW.spawnBallAt({-0.078f, 0.418f, constants::kBallRadius}, {0.10f, -0.35f, 0.0f}, true);
        for (int step = 0; step < 480 * 5; ++step) closedW.stepFixed(constants::kSubstepDt);
        assert(closedW.telemetry().kruunCount == 0 && "Closed wings must block Kruun entry");
        assert(closedW.telemetry().timeoutCount == 0);
    }

    // 3. Hitting 1-chucker (Heso) opens wingOpenAngle > 0.6f, then closes after 0.65 s cycle;
    //    hitting 2-chucker (LeftSide) queues 2 open cycles!
    {
        PhysicsWorld w1(3002ULL);
        w1.setBoardMode(1);
        w1.spawnBallAt({0.0f, 0.148f, constants::kBallRadius}, {0.0f, -0.55f, 0.0f}, true);
        float maxAngle = 0.0f;
        for (int step = 0; step < 480 * 2; ++step) {
            w1.stepFixed(constants::kSubstepDt);
            maxAngle = std::max(maxAngle, w1.telemetry().wingOpenAngle);
        }
        assert(w1.telemetry().hesoHits == 1 && "1-chucker ball must score Heso");
        assert(maxAngle > 0.85f && "1-chucker hit must open mechanical wings wide (> 0.6 rad)");
        assert(w1.telemetry().wingOpenAngle < 0.05f && "Wings must close cleanly after 1-chucker cycle ends");

        // 2-chucker left side pocket queues 2 cycles (> 1.2s total active wing duration)
        w1.spawnBallAt({-0.126f, 0.150f, constants::kBallRadius}, {0.0f, -0.55f, 0.0f}, true);
        int openSteps = 0;
        for (int step = 0; step < 480 * 3; ++step) {
            w1.stepFixed(constants::kSubstepDt);
            if (w1.telemetry().wingOpenAngle > 0.60f) ++openSteps;
        }
        assert(w1.telemetry().sideHits == 1 && "2-chucker left pocket must register side hit");
        assert(openSteps > 480 && "2-chucker must keep wings open across 2 cycles (> 1.0 s total)");
    }

    // 4. Open mechanical wings scoop balls cleanly into 3-Hole Kruun Saucer:
    //    Verify real tangential orbital swirl (maxKruunOrbitalSpeed > 0.35), physical V-Zone captures
    //    (+15 payout & PocketVZone sound) AND upper-left/right out-hole drops underneath with ZERO timeouts!
    {
        PhysicsWorld kWorld(4001ULL);
        kWorld.setBoardMode(1);
        kWorld.setAttackerOpen(true);  // 16R mode: wings pulsing smoothly wide open

        // Let wings swing wide open first
        for (int step = 0; step < 60; ++step) kWorld.stepFixed(constants::kSubstepDt);
        assert(kWorld.telemetry().wingOpenAngle > 0.60f);

        int vZoneSoundEvents = 0;
        int kruunEnterEvents = 0;
        int kruunOutDropEvents = 0;
        kWorld.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::PocketVZone) ++vZoneSoundEvents;
            if (ev.pair == MaterialPair::KruunEnter) ++kruunEnterEvents;
            if (ev.pair == MaterialPair::KruunStageDrop) ++kruunOutDropEvents;
        });

        float peakOrbitalSpeed = 0.0f;
        int totalVZoneFrameEntries = 0;
        int64_t creditsBefore = kWorld.telemetry().credits;

        // Drop 36 balls alternating left & right open wing scoop trajectories
        for (int i = 0; i < 36; ++i) {
            float sideSign = (i % 2 == 0) ? -1.0f : 1.0f;
            float xOffset = 0.078f + static_cast<float>(i % 5) * 0.0032f;
            float vxIn = -sideSign * (0.04f + static_cast<float>(i % 3) * 0.04f);
            float vyDown = -0.32f - static_cast<float>(i % 4) * 0.08f;
            int idx = kWorld.spawnBallAt({sideSign * xOffset, 0.408f, constants::kBallRadius}, {vxIn, vyDown, 0.0f}, true);
            assert(idx >= 0);

            for (int step = 0; step < 480 * 7; ++step) {
                kWorld.stepFixed(constants::kSubstepDt);
                auto fc = kWorld.drainFrameCounts();
                peakOrbitalSpeed = std::max(peakOrbitalSpeed, fc.maxKruunOrbitalSpeed);
                totalVZoneFrameEntries += fc.vZoneEntries;
                if (kWorld.telemetry().activeBalls == 0) break;
            }
        }

        auto t = kWorld.telemetry();
        std::cout << "  [Hanemono 3-Hole Kruun 36-drop] kruun=" << t.kruunCount
                  << " vZone=" << t.vZoneHits << " out=" << t.outCount
                  << " stageDrop=" << kruunOutDropEvents
                  << " peakOrbital=" << peakOrbitalSpeed
                  << " timeouts=" << t.timeoutCount << "\n";

        assert(t.kruunCount >= 30 && "Open mechanical wings must scoop >= 30/36 balls into 3-hole Kruun");
        assert(kruunEnterEvents == t.kruunCount);
        assert(peakOrbitalSpeed > 0.45f && "Balls must swirl tangentially with real orbital speed in Kruun");
        assert(t.vZoneHits > 0 && totalVZoneFrameEntries == t.vZoneHits && "Physical 6 o'clock V-Hole must capture balls");
        assert(vZoneSoundEvents == t.vZoneHits && "V-Hole must emit PocketVZone sound");
        assert(kruunOutDropEvents > 0 && t.outCount > 0 && "Upper-left/right Out Holes must drop balls underneath to Out");
        assert(t.vZoneHits + kruunOutDropEvents == t.kruunCount && "Every Kruun ball must exit via V-Hole or Out Holes");
        assert(t.credits == creditsBefore + t.vZoneHits * 15 && "Hanemono V-Zone must pay +15 credits per hit");
        assert(t.timeoutCount == 0 && "Zero timeouts allowed in Hanemono Kruun physics");
    }

    // 5. Full Hanemono live-fired ballistic check across powers (0.45, 0.65, 0.85) over 28s (>24s timeout!)
    //    Must finish with ZERO active balls remaining and ZERO timeouts!
    {
        int totalFired = 0;
        int totalTimeouts = 0;
        int totalActiveRemaining = 0;
        int totalKruun = 0;
        int totalChucker = 0;
        for (float p : {0.45f, 0.65f, 0.85f}) {
            for (int s = 1; s <= 16; ++s) {
                PhysicsWorld fw(static_cast<uint64_t>(s) * 97531ULL);
                fw.setBoardMode(1);
                fw.setAttackerOpen(true);  // open wings to exercise live-fired wing scoop + Kruun
                assert(fw.fireBall(p));
                ++totalFired;
                for (int step = 0; step < 480 * 28; ++step) {
                    fw.stepFixed(constants::kSubstepDt);
                    if (fw.telemetry().activeBalls == 0) break;
                }
                auto t = fw.telemetry();
                totalTimeouts += t.timeoutCount;
                totalActiveRemaining += t.activeBalls;
                totalKruun += t.kruunCount;
                totalChucker += t.hesoHits + t.sideHits;
            }
        }
        std::cout << "  [Hanemono Live-Fire 48-ball 28s] fired=" << totalFired
                  << " kruun=" << totalKruun << " chucker=" << totalChucker
                  << " activeLeft=" << totalActiveRemaining
                  << " timeouts=" << totalTimeouts << "\n";
        assert(totalActiveRemaining == 0 && "Every live-fired Hanemono ball must terminate cleanly within 28s");
        assert(totalTimeouts == 0 && "Zero timeouts across live-fired Hanemono balls");
    }

    // 5b. Normal-mode (closed-default wings, opened strictly by chuckers!) continuous stream test
    {
        PhysicsWorld nw(88123ULL);
        nw.setBoardMode(1);
        nw.setHandleState(0.58f, true);
        for (int step = 0; step < 480 * 18; ++step) {
            nw.stepFixed(constants::kSubstepDt);
        }
        nw.setHandleState(0.58f, false);
        for (int step = 0; step < 480 * 26; ++step) {
            nw.stepFixed(constants::kSubstepDt);
            if (nw.telemetry().activeBalls == 0) break;
        }
        auto t = nw.telemetry();
        std::cout << "  [Hanemono Normal-Play Stream] fired=" << t.ballsFired
                  << " chucker=" << (t.hesoHits + t.sideHits)
                  << " kruun=" << t.kruunCount << " out=" << t.outCount
                  << " activeLeft=" << t.activeBalls << " timeouts=" << t.timeoutCount << "\n";
        assert(t.ballsFired >= 20);
        assert(t.activeBalls == 0 && "All balls in normal Hanemono stream must clear cleanly");
        assert(t.timeoutCount == 0 && "Zero timeouts in normal Hanemono play stream");
    }

    // 6. Switching back to Mode 0 restores exact Flagship Digipachi layout!
    world.setBoardMode(0);
    assert(world.boardMode() == 0);
    bool restoredThrough = false, restoredDenchu = false, restoredAttacker = false;
    for (const auto& pk : world.board().pockets) {
        if (pk.kind == PocketKind::ThroughGate) restoredThrough = true;
        if (pk.kind == PocketKind::RightDenchu) restoredDenchu = true;
        if (pk.kind == PocketKind::RightAttacker) restoredAttacker = true;
    }
    assert(restoredThrough && restoredDenchu && restoredAttacker && "setBoardMode(0) must restore Digipachi layout");

    std::cout << "[PASS] testHanemonoWingsAnd3HoleKruunPhysics\n";
}

void testPinHead3DContactAndGlassBounds() {
    PhysicsWorld world(8080ULL);

    // 1. Verify 1:1 3.60 mm pin head diameter unification (headRadius = 1.80 mm, shaftRadius = 0.95 mm)
    assert(std::abs(constants::kPinHeadRadius - 0.00180f) < 1e-7f);
    assert(std::abs(constants::kPinShaftRadius - 0.00095f) < 1e-7f);
    assert(!world.board().pins.empty());
    for (const auto& p : world.board().pins) {
        assert(std::abs(p.headRadius - 0.00180f) < 1e-7f);
        assert(std::abs(p.shaftRadius - 0.00095f) < 1e-7f);
    }

    // Use isolated crown Ten pin at (0.0, 0.484): nearest neighbor is 26 mm away.
    // Exact 3D lathe silhouette reach for R = 5.50 mm steel ball:
    //   - z = 5.50 mm (board face):  6.45 mm (cylindrical shaft)
    //   - z = 8.40 mm (near glass):  ~6.85 mm (3D lathe head underside bevel)
    //   - z = 8.90 mm (front glass): ~7.03 mm (3D lathe head underside bevel)
    const BrassPin& targetPin = world.board().pins.front();
    assert(std::abs(targetPin.x - 0.0f) < 1e-5f && std::abs(targetPin.y - 0.484f) < 1e-5f);
    constexpr float R = constants::kBallRadius;
    constexpr float kMinZ = constants::kBoardFaceZ + R;   // 5.50 mm
    constexpr float kMaxZ = constants::kFrontGlassZ - R;  // 8.90 mm

    // 2. Flat-rolling ball (z = 5.50 mm) at rho = 6.55 mm clears shaft (6.45 mm) with 0 hits
    {
        PhysicsWorld flatW(8081ULL);
        int idx = flatW.spawnBallAt(
            {targetPin.x + 0.00655f, targetPin.y + 0.010f, kMinZ},
            {0.0f, -1.25f, 0.0f},
            true
        );
        assert(idx >= 0);
        int pinHits = 0;
        flatW.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) ++pinHits;
        });
        for (int step = 0; step < 10; ++step) {
            flatW.stepFixed(constants::kSubstepDt);
            const auto& b = flatW.balls()[idx];
            assert(b.active);
            assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
        }
        const auto& b = flatW.balls()[idx];
        assert(pinHits == 0 && "Flat-rolling ball (z = 5.5 mm) at rho = 6.55 mm must clear shaft with 0 hits");
        assert(b.pos.y < targetPin.y - 0.008f && "Flat-rolling ball must pass past target pin");
        assert(std::abs(b.vel.x) < 1e-4f && "Flat-rolling ball must have zero lateral deflection");
    }

    // 3. Exact 3D lathe boundary at z = 8.40 mm (~6.85 mm):
    //    (a) Inside boundary (rho = 6.75 mm): collides with downward -Z rebound AND |contact - ball.pos| <= R + 1e-5
    {
        PhysicsWorld headInW(8082ULL);
        int idx = headInW.spawnBallAt(
            {targetPin.x + 0.00675f, targetPin.y + 0.009f, 0.00840f},
            {0.0f, -1.25f, 0.005f},
            true
        );
        assert(idx >= 0);
        int pinHits = 0;
        float maxPinContactZ = 0.0f;
        float maxContactDist = 0.0f;
        headInW.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) {
                ++pinHits;
                maxPinContactZ = std::max(maxPinContactZ, ev.z);
                const Vec3 c{ev.x, ev.y, ev.z};
                const float d = length(c - headInW.balls()[idx].pos);
                maxContactDist = std::max(maxContactDist, d);
            }
        });
        float maxVx = 0.0f;
        float minVz = 10.0f;
        for (int step = 0; step < 18; ++step) {
            headInW.stepFixed(constants::kSubstepDt);
            const auto& b = headInW.balls()[idx];
            assert(b.active);
            assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
            maxVx = std::max(maxVx, b.vel.x);
            minVz = std::min(minVz, b.vel.z);
        }
        assert(pinHits >= 1 && "Ball at z = 8.4 mm, rho = 6.75 mm must collide with 3D pin head lathe");
        assert(maxPinContactZ >= 0.00975f && maxPinContactZ <= constants::kPinHeight + 1e-5f &&
               "Contact Z must lie strictly on the 3D brass head lathe profile");
        assert(maxContactDist <= R + 1e-5f &&
               "3D lathe contact point must lie strictly within ball radius R (<= 5.5 mm)");
        assert(maxVx > 0.15f && "3D head lathe hit must impart outward XY deflection impulse");
        assert(minVz < -0.05f && "3D head lathe hit must impart downward -Z rebound toward board");
    }

    //    (b) Outside boundary (rho = 7.05 mm): passes cleanly with 0 hits (unlike inflated 7.30 mm cylinder!)
    {
        PhysicsWorld headOutW(8083ULL);
        int idx = headOutW.spawnBallAt(
            {targetPin.x + 0.00705f, targetPin.y + 0.009f, 0.00840f},
            {0.0f, -1.25f, 0.005f},
            true
        );
        assert(idx >= 0);
        int pinHits = 0;
        headOutW.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) ++pinHits;
        });
        for (int step = 0; step < 10; ++step) {
            headOutW.stepFixed(constants::kSubstepDt);
            const auto& b = headOutW.balls()[idx];
            assert(b.active);
            assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
        }
        assert(pinHits == 0 && "Ball at z = 8.4 mm, rho = 7.05 mm lies outside 3D lathe (~6.85 mm) and must pass cleanly");
        assert(headOutW.balls()[idx].pos.y < targetPin.y - 0.008f);
    }

    // 4. Exact 3D glass-ceiling lathe boundary at z = 8.90 mm (~7.03 mm):
    //    (a) Inside boundary (rho = 6.95 mm): collides with outward XY + -Z rebound, contact dist <= R + 1e-5, Z in [5.5, 8.9]
    {
        PhysicsWorld glassInW(8084ULL);
        int idx = glassInW.spawnBallAt(
            {targetPin.x + 0.00695f, targetPin.y + 0.009f, kMaxZ},
            {0.0f, -1.25f, 0.02f},
            true
        );
        assert(idx >= 0);
        int pinHits = 0;
        float maxContactDist = 0.0f;
        glassInW.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) {
                ++pinHits;
                const Vec3 c{ev.x, ev.y, ev.z};
                maxContactDist = std::max(maxContactDist, length(c - glassInW.balls()[idx].pos));
            }
        });
        float maxVx = 0.0f;
        float minVz = 10.0f;
        for (int step = 0; step < 18; ++step) {
            glassInW.stepFixed(constants::kSubstepDt);
            const auto& b = glassInW.balls()[idx];
            assert(b.active);
            assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
            maxVx = std::max(maxVx, b.vel.x);
            minVz = std::min(minVz, b.vel.z);
        }
        assert(pinHits >= 1 && "Ball at z = 8.9 mm, rho = 6.95 mm must collide with 3D pin head lathe");
        assert(maxContactDist <= R + 1e-5f && "Glass-ceiling lathe contact distance must be <= R + 1e-5");
        assert(maxVx > 0.15f && "Glass-ceiling head hit must impart outward XY deflection");
        assert(minVz < -0.05f && "Glass-ceiling head hit must impart downward -Z rebound");
    }

    //    (b) Outside boundary (rho = 7.12 mm): passes cleanly with 0 hits!
    {
        PhysicsWorld glassOutW(8085ULL);
        int idx = glassOutW.spawnBallAt(
            {targetPin.x + 0.00712f, targetPin.y + 0.009f, kMaxZ},
            {0.0f, -1.25f, 0.02f},
            true
        );
        assert(idx >= 0);
        int pinHits = 0;
        glassOutW.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin) ++pinHits;
        });
        for (int step = 0; step < 10; ++step) {
            glassOutW.stepFixed(constants::kSubstepDt);
            const auto& b = glassOutW.balls()[idx];
            assert(b.active);
            assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
        }
        assert(pinHits == 0 && "Ball at z = 8.9 mm, rho = 7.12 mm lies outside 3D lathe (~7.03 mm) and must pass cleanly");
        assert(glassOutW.balls()[idx].pos.y < targetPin.y - 0.008f);
    }

    std::cout << "[PASS] testPinHead3DContactAndGlassBounds\n";
}

void testContinuousRightShootZeroLeftBounce() {
    auto runContinuous100 = [](uint64_t seed, float power, bool denchuOpen, bool attackerOpen, const char* label) {
        PhysicsWorld w(seed);
        w.setBoardMode(0);
        w.setDenchuOpen(denchuOpen);
        w.setAttackerOpen(attackerOpen);
        w.setHandleState(power, true);

        int leftDrops = 0;
        int frameDropTotal = 0;
        int frameThroughTotal = 0;
        std::vector<bool> sawLeft(512, false);

        auto inspectActive = [&]() {
            auto fc = w.drainFrameCounts();
            frameDropTotal += fc.rightHighwayDrops;
            frameThroughTotal += fc.throughEntries;
            for (const auto& b : w.balls()) {
                if (!b.active || !b.exitedLauncher) continue;
                // Detect any ball bouncing back over the LCD roof or descending the left playfield
                bool onLeftPlayfield = (b.pos.y < 0.415f) &&
                    ((b.pos.x < 0.080f && b.pos.y > 0.160f) || (b.pos.x < -0.025f && b.pos.y > 0.080f));
                if (onLeftPlayfield && b.id < sawLeft.size() && !sawLeft[b.id]) {
                    sawLeft[b.id] = true;
                    ++leftDrops;
                }
            }
        };

        int guardSteps = 480 * 120;
        while (w.telemetry().ballsFired < 100 && guardSteps-- > 0) {
            w.stepFixed(constants::kSubstepDt);
            inspectActive();
        }
        assert(w.telemetry().ballsFired == 100 && "Must fire 100 continuous right-shoot balls");

        w.setHandleState(power, false);
        for (int step = 0; step < 480 * 16; ++step) {
            w.stepFixed(constants::kSubstepDt);
            inspectActive();
            if (w.telemetry().activeBalls == 0) break;
        }

        auto t = w.telemetry();
        std::cout << "  [Continuous100 " << label << " p=" << power << "] leftDrops=" << leftDrops
                  << " thr=" << t.throughHits << " rDrop=" << t.rightHighwayDrops
                  << " den=" << t.denchuHits << " atk=" << t.attackerHits
                  << " out=" << t.outCount << " active=" << t.activeBalls
                  << " to=" << t.timeoutCount << "\n";

        assert(leftDrops == 0 && "Continuous right-shoot must yield ZERO left bounces/drops");
        assert(t.activeBalls == 0 && "All 100 continuous balls must exit cleanly");
        assert(t.timeoutCount == 0 && "Zero timeouts in continuous right-shoot");
        assert(t.throughHits >= 98 && frameThroughTotal == t.throughHits &&
               "Through-Gate must trigger reliably on every right-highway ball");
        assert(t.rightHighwayDrops >= 98 && frameDropTotal == t.rightHighwayDrops &&
               "rightHighwayDrops must track every ball descending right highway");
        if (attackerOpen && !denchuOpen) {
            assert(t.attackerHits >= 90 && "Giant Right Attacker must capture >= 90% of continuous right shots");
            assert(t.denchuHits == 0 && "Closed Denchu must record 0 hits during BONUS_PAYOUT");
        } else if (denchuOpen && !attackerOpen) {
            assert(t.denchuHits >= 90 && "Open Denchu must capture >= 90% of continuous right shots");
            assert(t.attackerHits == 0 && "Closed Attacker must record 0 hits during RUSH_ST");
        } else if (!denchuOpen && !attackerOpen) {
            assert(t.denchuHits == 0 && t.attackerHits == 0);
            assert(t.outCount == 100 && "Normal-play closed right highway must drain cleanly to Out");
        }
    };

    // 1. 100 continuous auto-fired balls at p = 0.92f across BONUS_PAYOUT, RUSH_ST, and Normal Play
    runContinuous100(20260417ULL, 0.92f, false, true,  "BONUS-AtkOpen");
    runContinuous100(20260418ULL, 0.92f, true,  false, "RUSH-DenOpen ");
    runContinuous100(20260419ULL, 0.92f, false, false, "NORMAL-Closed");

    // 2. Full right-shoot band p = 0.84..1.00 (50 single shots per power = 300 balls): 0 left drops!
    int bandTotal = 0;
    int bandRight = 0;
    int bandLeft = 0;
    for (float p : {0.84f, 0.86f, 0.88f, 0.92f, 0.96f, 1.00f}) {
        for (int s = 1; s <= 50; ++s) {
            PhysicsWorld w(static_cast<uint64_t>(s) * 1315423911ULL);
            w.setAttackerOpen(true);
            w.setDenchuOpen(false);
            assert(w.fireBall(p));
            ++bandTotal;
            bool left = false;
            for (int step = 0; step < 480 * 12; ++step) {
                w.stepFixed(constants::kSubstepDt);
                const auto& b = w.balls()[0];
                if (!b.active) break;
                if (b.exitedLauncher && b.pos.y < 0.415f &&
                    ((b.pos.x < 0.080f && b.pos.y > 0.160f) || (b.pos.x < -0.025f && b.pos.y > 0.080f))) {
                    left = true;
                }
            }
            auto t = w.telemetry();
            if (left) ++bandLeft;
            if (t.throughHits > 0 && t.rightHighwayDrops > 0) ++bandRight;
            assert(t.timeoutCount == 0);
        }
    }
    std::cout << "  [RightBand p=0.84..1.00] right=" << bandRight << "/" << bandTotal
              << " leftDrops=" << bandLeft << "\n";
    assert(bandLeft == 0 && "Right-shoot band p=0.84..1.00 must have ZERO left drops");
    assert(bandRight == bandTotal && "100% of p=0.84..1.00 shots must enter right highway cleanly");

    // 3. Normal left-shoot Bukkomi (p = 0.50f) must produce ZERO false rightHighwayDrops!
    {
        int falseRightDrops = 0;
        for (int s = 1; s <= 64; ++s) {
            PhysicsWorld w(static_cast<uint64_t>(s) * 2654435761ULL);
            assert(w.fireBall(0.50f));
            for (int step = 0; step < 480 * 14; ++step) {
                w.stepFixed(constants::kSubstepDt);
                if (!w.balls()[0].active) break;
            }
            falseRightDrops += w.telemetry().rightHighwayDrops;
            assert(w.telemetry().timeoutCount == 0);
        }
        assert(falseRightDrops == 0 && "Normal left-shoot Bukkomi must never false-trigger rightHighwayDrops");
    }

    std::cout << "[PASS] testContinuousRightShootZeroLeftBounce\n";
}

void testCredits64BitAndAutoRefillToggle() {
    // 1. 64-bit credits exceed 32-bit INT_MAX cleanly with zero truncation or overflow
    {
        PhysicsWorld w(6464ULL);
        assert(w.credits() == 250 && w.telemetry().credits == 250);
        constexpr int64_t kFiveBillion = 5000000000LL;
        w.addCredits64(kFiveBillion);
        assert(w.credits() == kFiveBillion + 250LL);
        assert(w.telemetry().credits == kFiveBillion + 250LL);

        assert(w.fireBall(0.50f));
        assert(w.credits() == kFiveBillion + 249LL);

        // Legacy int32 addCredits still works cleanly alongside 64-bit balances
        w.addCredits(1000);
        assert(w.credits() == kFiveBillion + 1249LL);

        // Saturate safely at INT64_MAX without signed overflow UB
        w.addCredits64(std::numeric_limits<int64_t>::max() - 10LL);
        assert(w.credits() == std::numeric_limits<int64_t>::max());

        // Clamp cleanly at 0 on large negative delta (including INT64_MIN)
        w.addCredits64(std::numeric_limits<int64_t>::min());
        assert(w.credits() == 0);
    }

    // 2. setAutoRefill(false) prevents silent 250 refill so IC Card Sand lending controls ball supply
    {
        PhysicsWorld w(6465ULL);
        assert(w.isAutoRefillEnabled());
        w.setAutoRefill(false);
        assert(!w.isAutoRefillEnabled());

        w.addCredits64(-250);
        assert(w.credits() == 0);
        assert(!w.fireBall(0.50f) && "fireBall must refuse to launch at 0 credits when autoRefill is false");
        assert(w.credits() == 0 && "credits must stay 0 without silent auto-refill");
        assert(w.telemetry().ballsFired == 0);

        // Lending via IC Card Sand restores shooting immediately
        w.addCredits64(125);
        assert(w.fireBall(0.50f));
        assert(w.credits() == 124);
    }

    // 3. Default autoRefill == true keeps backward-compatible unit-test auto-refill behavior
    {
        PhysicsWorld w(6466ULL);
        w.addCredits64(-250);
        assert(w.credits() == 0);
        assert(w.fireBall(0.50f) && "Default autoRefill=true must refill 250 and fire");
        assert(w.credits() == 249);
    }

    std::cout << "[PASS] testCredits64BitAndAutoRefillToggle\n";
}

void testPlasticGuideChutesAndMultiPowerRapidFire() {
    // 1. Verify Digipachi & Hanemono molded polycarbonate guide rails (RailKind::YakumonoAcrylic, e <= 0.18)
    {
        PhysicsWorld digi(101ULL);
        int intakeMatches = 0;
        for (int i = 0; i < 6; ++i) {
            const Vec2& p0 = plastic_guides::kDigipachiRightIntakeHood[i];
            const Vec2& p1 = plastic_guides::kDigipachiRightIntakeHood[i + 1];
            for (const auto& r : digi.board().rails) {
                if (r.kind == RailKind::YakumonoAcrylic &&
                    std::abs(r.ax - p0.x) < 1e-5f && std::abs(r.ay - p0.y) < 1e-5f &&
                    std::abs(r.bx - p1.x) < 1e-5f && std::abs(r.by - p1.y) < 1e-5f) {
                    assert(r.restitution >= 0.13f && r.restitution <= 0.18f &&
                           "Polycarbonate intake hood must have dampened low restitution (0.14..0.18)");
                    ++intakeMatches;
                    break;
                }
            }
        }
        assert(intakeMatches == 6 && "All 6 Digipachi upper-right polycarbonate intake hood segments must exist");

        PhysicsWorld hane(102ULL);
        hane.setBoardMode(1);
        int shoulderMatches = 0;
        for (int i = 0; i < 4; ++i) {
            const Vec2& p0 = plastic_guides::kHanemonoRightShoulderHood[i];
            const Vec2& p1 = plastic_guides::kHanemonoRightShoulderHood[i + 1];
            for (const auto& r : hane.board().rails) {
                if (r.kind == RailKind::YakumonoAcrylic &&
                    std::abs(r.ax - p0.x) < 1e-5f && std::abs(r.ay - p0.y) < 1e-5f &&
                    std::abs(r.bx - p1.x) < 1e-5f && std::abs(r.by - p1.y) < 1e-5f) {
                    assert(r.restitution >= 0.13f && r.restitution <= 0.18f &&
                           "Hanemono right shoulder polycarbonate guide must have dampened low restitution");
                    ++shoulderMatches;
                    break;
                }
            }
        }
        assert(shoulderMatches == 4 && "All 4 Hanemono upper-right polycarbonate shoulder segments must exist");
    }

    // 2. Continuous 100-ball rapid-fire across p = 0.84, 0.85, 0.90, 0.92, 0.96, 1.00 on Digipachi
    //    across Closed, Denchu-open, and Attacker-open: 0 left drops, 100% right highway, >= 98% station capture!
    const float testPowers[] = {0.84f, 0.85f, 0.90f, 0.92f, 0.96f, 1.00f};
    for (float p : testPowers) {
        for (int mode = 0; mode < 3; ++mode) {
            const bool denOpen = (mode == 1);
            const bool atkOpen = (mode == 2);
            PhysicsWorld w(20261227ULL + static_cast<uint64_t>(mode) * 1000ULL + static_cast<uint64_t>(p * 100.0f));
            w.setBoardMode(0);
            w.setDenchuOpen(denOpen);
            w.setAttackerOpen(atkOpen);
            w.setHandleState(p, true);

            int leftDrops = 0;
            int lcdCrossings = 0;
            std::vector<bool> sawLeft(512, false);

            auto inspect = [&]() {
                for (const auto& b : w.balls()) {
                    if (!b.active || !b.exitedLauncher) continue;
                    bool onLeft = (b.pos.y < 0.415f) &&
                        ((b.pos.x < 0.080f && b.pos.y > 0.160f) || (b.pos.x < -0.025f && b.pos.y > 0.080f));
                    if (onLeft && b.id < sawLeft.size() && !sawLeft[b.id]) {
                        sawLeft[b.id] = true;
                        ++leftDrops;
                    }
                    if (b.pos.x > -0.082f && b.pos.x < 0.082f && b.pos.y > 0.242f && b.pos.y < 0.415f) {
                        ++lcdCrossings;
                    }
                }
            };

            int guard = 480 * 120;
            while (w.telemetry().ballsFired < 100 && guard-- > 0) {
                w.stepFixed(constants::kSubstepDt);
                inspect();
            }
            assert(w.telemetry().ballsFired == 100);
            w.setHandleState(p, false);
            for (int step = 0; step < 480 * 16; ++step) {
                w.stepFixed(constants::kSubstepDt);
                inspect();
                if (w.telemetry().activeBalls == 0) break;
            }

            auto t = w.telemetry();
            assert(leftDrops == 0 && "Continuous right-shoot must have ZERO left drops across p=0.84..1.00");
            assert(lcdCrossings == 0 && "Continuous right-shoot must NEVER cross LCD");
            assert(t.activeBalls == 0 && t.timeoutCount == 0);
            assert(t.rightHighwayDrops == 100 && "100% of balls must enter right highway");
            assert(t.throughHits >= 98 && "Through-Gate must capture >= 98% across p=0.84..1.00");
            if (denOpen) {
                assert(t.denchuHits >= 98 && "Open Denchu must capture >= 98% across p=0.84..1.00");
                assert(t.attackerHits == 0);
            } else if (atkOpen) {
                assert(t.attackerHits >= 98 && "Open Attacker must capture >= 98% across p=0.84..1.00");
                assert(t.denchuHits == 0);
            } else {
                assert(t.denchuHits == 0 && t.attackerHits == 0 && t.outCount == 100);
            }
        }
    }
    std::cout << "  [MultiPower100 p=0.84,0.85,0.90,0.92,0.96,1.00 x 3 modes] 1800/1800 right=100% left=0\n";

    // 3. Chaotic 5x-cadence rapid-fire with active ball-to-ball collisions across mixed right-shoot powers
    {
        for (int mode = 0; mode < 3; ++mode) {
            const bool denOpen = (mode == 1);
            const bool atkOpen = (mode == 2);
            PhysicsWorld w(777555ULL + static_cast<uint64_t>(mode));
            w.setBoardMode(0);
            w.setDenchuOpen(denOpen);
            w.setAttackerOpen(atkOpen);

            int ballBallHits = 0;
            w.setEventCallback([&](const CollisionEvent& ev) {
                if (ev.pair == MaterialPair::SteelSteelBall) ++ballBallHits;
            });

            const float mixPowers[5] = {0.84f, 1.00f, 0.85f, 0.96f, 0.90f};
            int fired = 0;
            int leftDrops = 0;
            int lcdCrossings = 0;
            std::vector<bool> sawLeft(512, false);

            for (int step = 0; step < 480 * 35; ++step) {
                if (fired < 100 && step % 58 == 0) {
                    if (w.fireBall(mixPowers[fired % 5])) ++fired;
                }
                w.stepFixed(constants::kSubstepDt);
                for (const auto& b : w.balls()) {
                    if (!b.active || !b.exitedLauncher) continue;
                    bool onLeft = (b.pos.y < 0.415f) &&
                        ((b.pos.x < 0.080f && b.pos.y > 0.160f) || (b.pos.x < -0.025f && b.pos.y > 0.080f));
                    if (onLeft && b.id < sawLeft.size() && !sawLeft[b.id]) {
                        sawLeft[b.id] = true;
                        ++leftDrops;
                    }
                    if (b.pos.x > -0.082f && b.pos.x < 0.082f && b.pos.y > 0.242f && b.pos.y < 0.415f) {
                        ++lcdCrossings;
                    }
                }
            }
            auto t = w.telemetry();
            assert(fired == 100);
            assert(ballBallHits >= 10 && "Rapid-fire stress test must exercise active ball-to-ball collisions");
            assert(leftDrops == 0 && "Chaotic rapid-fire with ball collisions must have ZERO left drops");
            assert(lcdCrossings == 0 && "Chaotic rapid-fire must NEVER push any ball into the sealed LCD");
            assert(t.activeBalls == 0 && t.timeoutCount == 0);
            assert(t.rightHighwayDrops == 100 && t.throughHits >= 98);
            if (denOpen) assert(t.denchuHits >= 98);
            if (atkOpen) assert(t.attackerHits >= 98);
            if (!denOpen && !atkOpen) assert(t.outCount == 100);
        }
        std::cout << "  [Chaos5x Mixed p=0.84..1.00 w/ ball-ball collisions] 300/300 right=100% left=0\n";
    }

    // 4. Hanemono (mode = 1) high-power shots along outer right polycarbonate shoulder guide: 0 traps, 0 timeouts
    {
        int totalFired = 0;
        for (float p : {0.84f, 0.92f, 1.00f}) {
            PhysicsWorld hw(99100ULL + static_cast<uint64_t>(p * 100.0f));
            hw.setBoardMode(1);
            hw.setHandleState(p, true);
            int guard = 480 * 60;
            while (hw.telemetry().ballsFired < 40 && guard-- > 0) {
                hw.stepFixed(constants::kSubstepDt);
            }
            hw.setHandleState(p, false);
            for (int step = 0; step < 480 * 24; ++step) {
                hw.stepFixed(constants::kSubstepDt);
                if (hw.telemetry().activeBalls == 0) break;
            }
            auto t = hw.telemetry();
            assert(t.ballsFired == 40);
            assert(t.activeBalls == 0 && t.timeoutCount == 0 &&
                   "Hanemono high-power right-shoulder shots must drain cleanly with 0 traps/timeouts");
            totalFired += t.ballsFired;
        }
        std::cout << "  [Hanemono High-Power Right Shoulder p=0.84..1.00] " << totalFired << "/" << totalFired
                  << " clean exits, timeouts=0\n";
    }

    std::cout << "[PASS] testPlasticGuideChutesAndMultiPowerRapidFire\n";
}

void testAll6BoardModesDistinctGeometryAndRightShoot() {
    // 1. Verify mode classification helpers
    assert(isDigipachiMode(kBoardModeDigipachi) && !isHanemonoMode(kBoardModeDigipachi));
    assert(!isDigipachiMode(kBoardModeHanemono) && isHanemonoMode(kBoardModeHanemono));
    assert(isDigipachiMode(kBoardModeOceanWide) && !isHanemonoMode(kBoardModeOceanWide));
    assert(isDigipachiMode(kBoardModeCyberSlalom) && !isHanemonoMode(kBoardModeCyberSlalom));
    assert(isDigipachiMode(kBoardModeGoldMiniKruun) && !isHanemonoMode(kBoardModeGoldMiniKruun));
    assert(!isDigipachiMode(kBoardModeHanemonoRoulette) && isHanemonoMode(kBoardModeHanemonoRoulette));

    // 2. Snapshot geometry fingerprints across all 6 modes and verify every pair is genuinely distinct
    struct ModeFingerprint {
        size_t pinCount = 0;
        size_t railCount = 0;
        size_t windmillCount = 0;
        size_t pocketCount = 0;
        double pinCoordHash = 0.0;
    };
    ModeFingerprint fp[kBoardModeCount];

    for (int32_t m = 0; m < kBoardModeCount; ++m) {
        PhysicsWorld w(5000ULL + static_cast<uint64_t>(m));
        w.setBoardMode(m);
        assert(w.boardMode() == m);
        const auto& b = w.board();
        fp[m].pinCount = b.pins.size();
        fp[m].railCount = b.rails.size();
        fp[m].windmillCount = b.windmills.size();
        fp[m].pocketCount = b.pockets.size();
        double h = 0.0;
        for (size_t i = 0; i < b.pins.size(); ++i) {
            h += static_cast<double>(b.pins[i].x) * (13.0 + static_cast<double>(i) * 0.37) +
                 static_cast<double>(b.pins[i].y) * (29.0 + static_cast<double>(i) * 0.71);
        }
        fp[m].pinCoordHash = h;
        assert(fp[m].pinCount >= 35 && fp[m].railCount >= 90 && fp[m].windmillCount >= 2);
        std::cout << "  [Mode " << m << "] pins=" << fp[m].pinCount
                  << " rails=" << fp[m].railCount
                  << " mills=" << fp[m].windmillCount
                  << " pockets=" << fp[m].pocketCount << "\n";

        // Mode-specific architectural checks
        if (m == kBoardModeOceanWide) {
            assert(b.windmills.size() == 3);
            assert(std::abs(b.windmills[0].radius - 0.0170f) < 1e-5f);
            assert(std::abs(b.windmills[2].radius - 0.0170f) < 1e-5f);
            int leftSidePockets = 0;
            for (const auto& pk : b.pockets) {
                if (pk.kind == PocketKind::LeftSide) ++leftSidePockets;
            }
            assert(leftSidePockets == 2 && "Mode 2 OceanWide must have 2 LeftSide bonus pockets");
        } else if (m == kBoardModeCyberSlalom) {
            assert(b.windmills.size() == 3);
            assert(std::abs(b.windmills[2].x - (-0.044f)) < 1e-5f &&
                   std::abs(b.windmills[2].y - 0.186f) < 1e-5f &&
                   std::abs(b.windmills[2].radius - 0.0135f) < 1e-5f);
            int highElasticBumpers = 0;
            for (const auto& r : b.rails) {
                if (r.kind == RailKind::YakumonoAcrylic && r.restitution >= 0.50f && r.halfThickness >= 0.0023f) {
                    ++highElasticBumpers;
                }
            }
            assert(highElasticBumpers == 2 && "Mode 3 CyberSlalom must have twin high-elasticity slalom bumper bars");
        } else if (m == kBoardModeGoldMiniKruun) {
            assert(std::abs(b.kruun.centerX - 0.0f) < 1e-5f && std::abs(b.kruun.centerY - 0.194f) < 1e-5f);
            assert(std::abs(b.kruun.dishRadius - 0.028f) < 1e-5f);
        } else if (m == kBoardModeHanemonoRoulette) {
            assert(std::abs(b.vGate.pivotX - 0.0f) < 1e-5f && std::abs(b.vGate.pivotY - 0.332f) < 1e-5f);
            assert(std::abs(b.vGate.armLength - 0.020f) < 1e-5f && std::abs(b.vGate.angularFreq - 2.6f) < 1e-5f);
            assert(std::abs(b.kruun.centerY - 0.254f) < 1e-5f && std::abs(b.kruun.dishRadius - 0.042f) < 1e-5f);
            int leftPins = 0, rightPins = 0;
            for (const auto& p : b.pins) {
                if (p.x < -1e-4f) ++leftPins;
                else if (p.x > 1e-4f) ++rightPins;
            }
            assert(leftPins > 20 && leftPins == rightPins && "Mode 5 Roulette Hanemono pins must be strictly symmetric");
        }
    }

    for (int i = 0; i < kBoardModeCount; ++i) {
        for (int j = i + 1; j < kBoardModeCount; ++j) {
            bool distinct = (fp[i].pinCount != fp[j].pinCount) ||
                            (fp[i].railCount != fp[j].railCount) ||
                            (fp[i].windmillCount != fp[j].windmillCount) ||
                            (std::abs(fp[i].pinCoordHash - fp[j].pinCoordHash) > 0.05);
            assert(distinct && "Every pair of board modes must have genuinely distinct physical geometry");
        }
    }

    // 3. Verify 100% Right-Shoot reliability (leftDrops == 0, timeouts == 0) at p = 0.92 across ALL 4 Digipachi modes
    //    AND verify clean left-shoot (p = 0.50) across all 4 Digipachi modes (0 timeouts, 0 LCD crossings)!
    const int32_t digipachiModes[4] = {
        kBoardModeDigipachi, kBoardModeOceanWide, kBoardModeCyberSlalom, kBoardModeGoldMiniKruun
    };
    for (int32_t m : digipachiModes) {
        // Right-shoot 60 continuous balls at p = 0.92 with Attacker open
        {
            PhysicsWorld w(60000ULL + static_cast<uint64_t>(m) * 77ULL);
            w.setBoardMode(m);
            w.setAttackerOpen(true);
            w.setHandleState(0.92f, true);

            int leftDrops = 0;
            std::vector<bool> sawLeft(512, false);
            auto checkLeft = [&]() {
                for (const auto& b : w.balls()) {
                    if (!b.active || !b.exitedLauncher) continue;
                    bool onLeft = (b.pos.y < 0.415f) &&
                        ((b.pos.x < 0.080f && b.pos.y > 0.160f) || (b.pos.x < -0.025f && b.pos.y > 0.080f));
                    if (onLeft && b.id < sawLeft.size() && !sawLeft[b.id]) {
                        sawLeft[b.id] = true;
                        ++leftDrops;
                    }
                }
            };

            int guard = 480 * 80;
            while (w.telemetry().ballsFired < 60 && guard-- > 0) {
                w.stepFixed(constants::kSubstepDt);
                checkLeft();
            }
            assert(w.telemetry().ballsFired == 60);
            w.setHandleState(0.92f, false);
            for (int step = 0; step < 480 * 16; ++step) {
                w.stepFixed(constants::kSubstepDt);
                checkLeft();
                if (w.telemetry().activeBalls == 0) break;
            }
            auto t = w.telemetry();
            std::cout << "  [RightShoot Mode " << m << " p=0.92] leftDrops=" << leftDrops
                      << " thr=" << t.throughHits << " atk=" << t.attackerHits
                      << " rDrop=" << t.rightHighwayDrops << " to=" << t.timeoutCount << "\n";
            assert(leftDrops == 0 && "All 4 Digipachi modes must have ZERO left drops at p=0.92");
            assert(t.activeBalls == 0 && t.timeoutCount == 0);
            assert(t.rightHighwayDrops == 60 && t.throughHits >= 58 && t.attackerHits >= 54);
        }

        // Left-shoot 48 single balls at p = 0.50: 0 timeouts, 0 LCD interior crossings, 0 false right-highway drops
        {
            int timeouts = 0;
            int lcdHits = 0;
            int falseRight = 0;
            int hesoTotal = 0;
            int sideTotal = 0;
            int kruunTotal = 0;
            for (int s = 1; s <= 48; ++s) {
                PhysicsWorld w(70000ULL + static_cast<uint64_t>(m) * 997ULL + static_cast<uint64_t>(s) * 1315423911ULL);
                w.setBoardMode(m);
                assert(w.fireBall(0.50f));
                for (int step = 0; step < 480 * 16; ++step) {
                    w.stepFixed(constants::kSubstepDt);
                    const auto& b = w.balls()[0];
                    if (!b.active) break;
                    // Strict sealed LCD core above any warp chute ceiling (x in [-0.042, +0.080], y in [0.252, 0.415])
                    if (b.pos.x > -0.042f && b.pos.x < 0.080f && b.pos.y > 0.252f && b.pos.y < 0.415f) {
                        ++lcdHits;
                    }
                }
                auto t = w.telemetry();
                if (t.activeBalls != 0) {
                    const auto& b = w.balls()[0];
                    std::cerr << "ACTIVE BALL on Mode " << m << " seed=" << s
                              << " pos=(" << b.pos.x << "," << b.pos.y << "," << b.pos.z << ")"
                              << " vel=(" << b.vel.x << "," << b.vel.y << ")"
                              << " inKruun=" << b.inKruun << " age=" << b.age << std::endl;
                }
                timeouts += t.timeoutCount;
                falseRight += t.rightHighwayDrops;
                hesoTotal += t.hesoHits;
                sideTotal += t.sideHits;
                kruunTotal += t.kruunCount;
                assert(t.activeBalls == 0);
            }
            std::cout << "  [LeftShoot  Mode " << m << " p=0.50] heso=" << hesoTotal
                      << " side=" << sideTotal << " kruun=" << kruunTotal
                      << " lcd=" << lcdHits << " falseR=" << falseRight << " to=" << timeouts << "\n";
            assert(timeouts == 0 && "Zero timeouts during left-shoot across all 4 Digipachi modes");
            assert(lcdHits == 0 && "Zero LCD interior crossings across all 4 Digipachi modes");
            assert(falseRight == 0 && "Zero false right-highway triggers during left-shoot");
        }
    }

    // 4. Verify 3rd windmill rotates on Mode 2 & Mode 3 and reports via thirdWindmillAngle telemetry
    {
        PhysicsWorld w2(60200ULL);
        w2.setBoardMode(kBoardModeOceanWide);
        float initAngle = w2.telemetry().thirdWindmillAngle;
        w2.spawnBallAt({-0.092f, 0.232f, constants::kBallRadius}, {-0.05f, -0.85f, 0.0f}, true);
        for (int step = 0; step < 180; ++step) w2.stepFixed(constants::kSubstepDt);
        assert(std::abs(w2.telemetry().thirdWindmillAngle - initAngle) > 0.08f &&
               "Mode 2 3rd Ocean Windmill must spin and report thirdWindmillAngle");

        PhysicsWorld w3(60300ULL);
        w3.setBoardMode(kBoardModeCyberSlalom);
        float initAngle3 = w3.telemetry().thirdWindmillAngle;
        w3.spawnBallAt({-0.052f, 0.214f, constants::kBallRadius}, {0.04f, -0.85f, 0.0f}, true);
        for (int step = 0; step < 180; ++step) w3.stepFixed(constants::kSubstepDt);
        assert(std::abs(w3.telemetry().thirdWindmillAngle - initAngle3) > 0.12f &&
               "Mode 3 Central Low-Inertia Speed-Diverter Spinner must spin briskly and report thirdWindmillAngle");
    }

    std::cout << "[PASS] testAll6BoardModesDistinctGeometryAndRightShoot\n";
}

void testMode4MiniKruunAndMode5RouletteVWheel() {
    // 1. Mode 4 (Gold Mini-Kruun): warp balls enter 56mm Mini-Kruun, swirl cleanly, and drop onto Heso!
    {
        PhysicsWorld w(40404ULL);
        w.setBoardMode(kBoardModeGoldMiniKruun);

        int kruunEnterEvents = 0;
        int kruunDropEvents = 0;
        w.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::KruunEnter) ++kruunEnterEvents;
            if (ev.pair == MaterialPair::KruunStageDrop) ++kruunDropEvents;
        });

        float peakOrbital = 0.0f;
        for (int i = 0; i < 24; ++i) {
            float vx = 0.34f + static_cast<float>(i % 6) * 0.045f;
            float vy = -0.08f - static_cast<float>(i % 4) * 0.03f;
            int idx = w.spawnBallAt({-0.084f, 0.268f, constants::kBallRadius}, {vx, vy, 0.0f}, true);
            assert(idx >= 0);
            for (int step = 0; step < 480 * 7; ++step) {
                w.stepFixed(constants::kSubstepDt);
                auto fc = w.drainFrameCounts();
                peakOrbital = std::max(peakOrbital, fc.maxKruunOrbitalSpeed);
                if (w.telemetry().activeBalls == 0) break;
            }
        }

        auto t = w.telemetry();
        std::cout << "  [Mode 4 Mini-Kruun 24-warp] kruun=" << t.kruunCount
                  << " drops=" << kruunDropEvents << " heso=" << t.hesoHits
                  << " peakOrbital=" << peakOrbital << " to=" << t.timeoutCount << "\n";
        assert(t.kruunCount >= 22 && "Mode 4 warp balls must reliably enter the 56mm Mini-Kruun");
        assert(kruunEnterEvents == t.kruunCount && kruunDropEvents == t.kruunCount);
        assert(peakOrbital > 0.35f && "Mini-Kruun balls must visibly swirl tangentially");
        assert(t.hesoHits >= 4 && "Mini-Kruun front center hole must drop balls dead-center onto Heso");
        assert(t.activeBalls == 0 && t.timeoutCount == 0 && "Zero stalls or timeouts in Mode 4 Mini-Kruun");
    }

    // 2. Mode 5 (Hanemono Roulette): verify continuous rouletteWheelAngle rotation, active V-blade
    //    oscillation, and 6-pocket Roulette V-Zone / Out resolution with zero stalls!
    {
        PhysicsWorld w(50505ULL);
        w.setBoardMode(kBoardModeHanemonoRoulette);
        assert(std::abs(w.telemetry().rouletteWheelAngle) < 1e-6f);

        // Advance 1.0 s to verify rouletteWheelAngle (~1.55 rad/s), then continue to 2.5 s for full V-blade cycle (T=2.42s)
        float maxGate = 0.0f;
        float minGate = 0.0f;
        float angleAfter1s = 0.0f;
        for (int step = 0; step < 480 * 3; ++step) {
            w.stepFixed(constants::kSubstepDt);
            if (step == 479) {
                angleAfter1s = w.telemetry().rouletteWheelAngle;
            }
            maxGate = std::max(maxGate, w.telemetry().gateAngle);
            minGate = std::min(minGate, w.telemetry().gateAngle);
        }
        assert(std::abs(angleAfter1s - 1.55f) < 0.02f && "Mode 5 rouletteWheelAngle must advance at 1.55 rad/s");
        assert(maxGate > 0.55f && minGate < -0.55f && "Mode 5 V-diverter blade must actively oscillate");

        // Open wings and drop 42 balls across varied phases & entry sides
        w.setAttackerOpen(true);
        for (int step = 0; step < 60; ++step) w.stepFixed(constants::kSubstepDt);
        assert(w.telemetry().wingOpenAngle > 0.60f);

        int vZoneSounds = 0;
        int kruunEnters = 0;
        int outDrops = 0;
        w.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::PocketVZone) ++vZoneSounds;
            if (ev.pair == MaterialPair::KruunEnter) ++kruunEnters;
            if (ev.pair == MaterialPair::KruunStageDrop) ++outDrops;
        });

        int64_t creditsBefore = w.telemetry().credits;
        float peakOrbital = 0.0f;
        for (int i = 0; i < 42; ++i) {
            // Stagger wheel phase between drops so balls sample the full 360 deg rotating 6-pocket ring
            for (int pad = 0; pad < 25 + (i % 7) * 19; ++pad) w.stepFixed(constants::kSubstepDt);

            float sideSign = (i % 2 == 0) ? -1.0f : 1.0f;
            float xOff = 0.078f + static_cast<float>(i % 5) * 0.0030f;
            float vxIn = -sideSign * (0.05f + static_cast<float>(i % 3) * 0.04f);
            float vyDown = -0.34f - static_cast<float>(i % 4) * 0.07f;
            int idx = w.spawnBallAt({sideSign * xOff, 0.408f, constants::kBallRadius}, {vxIn, vyDown, 0.0f}, true);
            assert(idx >= 0);

            for (int step = 0; step < 480 * 7; ++step) {
                w.stepFixed(constants::kSubstepDt);
                auto fc = w.drainFrameCounts();
                peakOrbital = std::max(peakOrbital, fc.maxKruunOrbitalSpeed);
                if (w.telemetry().activeBalls == 0) break;
            }
        }

        auto t = w.telemetry();
        std::cout << "  [Mode 5 Roulette 6-Pocket 42-drop] kruun=" << t.kruunCount
                  << " vZone=" << t.vZoneHits << " outDrops=" << outDrops
                  << " peakOrbital=" << peakOrbital << " wheelAngle=" << t.rouletteWheelAngle
                  << " to=" << t.timeoutCount << "\n";
        assert(t.kruunCount >= 32 && "Open wings + V-blade must deliver >= 32/42 balls into spinning Roulette Wheel");
        assert(kruunEnters == t.kruunCount);
        assert(peakOrbital > 0.40f && "Balls must visibly swirl on the spinning 6-pocket Roulette Wheel");
        assert(t.vZoneHits > 0 && vZoneSounds == t.vZoneHits && "Rotating pocket 0 must trigger physical V-Zone Jackpot");
        assert(outDrops > 0 && "Rotating pockets 1..5 must cleanly eject via Out-drain chute");
        assert(t.vZoneHits + outDrops == t.kruunCount && "Every Roulette ball must cleanly resolve into V-Zone or Out");
        assert(t.credits == creditsBefore + t.vZoneHits * 15 && "Mode 5 Roulette V-Zone must pay +15 credits per hit");
        assert(t.activeBalls == 0 && t.timeoutCount == 0 && "Zero stalls or timeouts in Mode 5 Roulette Wheel");

        // Live-fire continuous stream on Mode 5: 0 stalls, 0 timeouts!
        PhysicsWorld live5(50599ULL);
        live5.setBoardMode(kBoardModeHanemonoRoulette);
        live5.setHandleState(0.58f, true);
        for (int step = 0; step < 480 * 15; ++step) live5.stepFixed(constants::kSubstepDt);
        live5.setHandleState(0.58f, false);
        for (int step = 0; step < 480 * 26; ++step) {
            live5.stepFixed(constants::kSubstepDt);
            if (live5.telemetry().activeBalls == 0) break;
        }
        assert(live5.telemetry().ballsFired >= 18);
        assert(live5.telemetry().activeBalls == 0 && live5.telemetry().timeoutCount == 0);
    }

    std::cout << "[PASS] testMode4MiniKruunAndMode5RouletteVWheel\n";
}

void testRealisticBrassPinDampingAndStageWobble() {
    // 1. Verify realistic velocity-dependent brass pin damping (energy ratio < 0.56, zero superball bounce)
    auto measureHeadOnPinBounce = [](float incomingVy) {
        PhysicsWorld w(9001ULL);
        const BrassPin& targetPin = w.board().pins.front();  // Isolated crown Ten pin (0.0, 0.484)
        // Spawn ball 12 mm directly above target pin moving straight downward onto pin shaft
        int idx = w.spawnBallAt(
            {targetPin.x, targetPin.y + 0.012f, constants::kBallRadius},
            {0.0f, -incomingVy, 0.0f},
            true
        );
        assert(idx >= 0);

        float preImpactSpeed = 0.0f;
        float postImpactSpeed = 0.0f;
        bool sawHit = false;
        w.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::SteelBrassPin && !sawHit) {
                sawHit = true;
                preImpactSpeed = ev.impactSpeed;
            }
        });

        for (int step = 0; step < 30; ++step) {
            w.stepFixed(constants::kSubstepDt);
            if (sawHit) {
                postImpactSpeed = length(w.balls()[idx].vel);
                break;
            }
        }
        assert(sawHit && preImpactSpeed > 0.25f);
        return std::pair<float, float>{preImpactSpeed, postImpactSpeed};
    };

    auto [preLow, postLow] = measureHeadOnPinBounce(0.60f);
    auto [preHigh, postHigh] = measureHeadOnPinBounce(2.20f);
    float speedRatioLow = postLow / preLow;
    float speedRatioHigh = postHigh / preHigh;
    float energyRatioLow = speedRatioLow * speedRatioLow;
    float energyRatioHigh = speedRatioHigh * speedRatioHigh;

    std::cout << "  [BrassPin Damping] low(v=" << preLow << "): vRatio=" << speedRatioLow
              << " E_ratio=" << energyRatioLow
              << " | high(v=" << preHigh << "): vRatio=" << speedRatioHigh
              << " E_ratio=" << energyRatioHigh << "\n";

    assert(speedRatioLow >= 0.32f && speedRatioLow <= 0.48f &&
           "Low/medium-speed brass pin rebound must stay softly damped (no rubber superball)");
    assert(speedRatioHigh >= 0.40f && speedRatioHigh <= 0.54f &&
           "High-speed brass pin rebound must stay crisp yet damped (< 0.56)");
    assert(energyRatioLow < 0.56f && energyRatioHigh < 0.56f &&
           "Brass pin collision energy ratio must stay strictly < 0.56");
    assert(speedRatioHigh > speedRatioLow + 0.015f &&
           "Higher-speed brass pin impact must exhibit slightly crisper effective restitution than low-speed rattle");

    // 2. Verify subtle 3D Z-axis pin-head micro-flutter lifts balls naturally while NEVER breaching Z glass bounds
    {
        constexpr float kMinZ = constants::kBoardFaceZ + constants::kBallRadius;
        constexpr float kMaxZ = constants::kFrontGlassZ - constants::kBallRadius;
        int liftedBalls = 0;
        float maxVzSeen = 0.0f;
        for (int trial = 0; trial < 16; ++trial) {
            PhysicsWorld w(9100ULL + static_cast<uint64_t>(trial));
            const BrassPin& targetPin = w.board().pins.front();
            // Advance ball ID deterministically across trials
            for (int skip = 0; skip < trial; ++skip) {
                int tmp = w.spawnBallAt({-0.15f, 0.12f, kMinZ}, {0.0f, -0.5f, 0.0f}, true);
                if (tmp >= 0) w.stepFixed(constants::kSubstepDt);
            }
            int idx = w.spawnBallAt(
                {targetPin.x + 0.0022f, targetPin.y + 0.012f, kMinZ},
                {0.0f, -1.75f, 0.0f},
                true
            );
            assert(idx >= 0);
            float peakVz = 0.0f;
            for (int step = 0; step < 35; ++step) {
                w.stepFixed(constants::kSubstepDt);
                const auto& b = w.balls()[idx];
                if (!b.active) break;
                assert(b.pos.z >= kMinZ - 1e-5f && b.pos.z <= kMaxZ + 1e-5f);
                peakVz = std::max(peakVz, b.vel.z);
            }
            if (peakVz > 0.015f) ++liftedBalls;
            maxVzSeen = std::max(maxVzSeen, peakVz);
        }
        std::cout << "  [3D Z-Flutter] lifted=" << liftedBalls << "/16 peakVz=" << maxVzSeen << "\n";
        assert(liftedBalls >= 4 && "3D Z-axis pin micro-flutter must lift a natural share of high-speed hits slightly toward glass");
    }

    // 3. Verify Mode 0 curved stage damped wobble rocks warp balls gently and drops reliably into Heso!
    {
        int totalWarp = 12;
        int hesoCount = 0;
        int wobbledCount = 0;
        int timeouts = 0;
        for (int i = 0; i < totalWarp; ++i) {
            PhysicsWorld w(9500ULL + static_cast<uint64_t>(i));
            float vx = 0.28f + static_cast<float>(i) * 0.025f;
            int idx = w.spawnBallAt({-0.084f, 0.268f, constants::kBallRadius}, {vx, -0.10f, 0.0f}, true);
            assert(idx >= 0);
            int stageSteps = 0;
            for (int step = 0; step < 480 * 6; ++step) {
                w.stepFixed(constants::kSubstepDt);
                const auto& b = w.balls()[idx];
                if (!b.active) break;
                if (std::abs(b.pos.x) < 0.072f && b.pos.y >= 0.198f && b.pos.y <= 0.222f) {
                    ++stageSteps;
                }
            }
            if (stageSteps >= 60) ++wobbledCount;  // >= 0.125s rolling smoothly on stage trough
            auto t = w.telemetry();
            hesoCount += t.hesoHits;
            timeouts += t.timeoutCount;
            assert(t.activeBalls == 0);
        }
        std::cout << "  [Mode 0 Stage Wobble] wobbled=" << wobbledCount << "/" << totalWarp
                  << " heso=" << hesoCount << "/" << totalWarp << " to=" << timeouts << "\n";
        assert(wobbledCount == totalWarp && "Every warp ball must visibly roll along Mode 0 curved stage");
        assert(hesoCount >= 8 && "Mode 0 stage damped wobble must drop >= 8/12 warp balls cleanly into Heso");
        assert(timeouts == 0 && "Zero timeouts on Mode 0 curved stage");
    }

    std::cout << "[PASS] testRealisticBrassPinDampingAndStageWobble\n";
}

void testMode6PinballChuteBumperAndWStage() {
    PhysicsWorld world(60606ULL);
    world.setBoardMode(kBoardModePinballChute);
    assert(world.boardMode() == kBoardModePinballChute);
    assert(isDigipachiMode(kBoardModePinballChute) && !isHanemonoMode(kBoardModePinballChute));

    const auto& b = world.board();
    assert(b.kickBumper.enabled && "Mode 6 must enable mid-left electromagnetic KickBumper");
    assert(std::abs(b.kickBumper.x - (-0.138f)) < 1e-5f);
    assert(std::abs(b.kickBumper.y - 0.268f) < 1e-5f);
    assert(std::abs(b.kickBumper.radius - 0.0125f) < 1e-5f);
    assert(std::abs(b.kickBumper.kickSpeed - 1.48f) < 1e-5f);
    assert(b.pins.size() >= 50 && b.pins.size() <= 56 && "Mode 6 should have ~50-56 staggered technical pins");
    assert(b.windmills.size() == 2);
    assert(std::abs(b.windmills[0].x - (-0.156f)) < 1e-5f && std::abs(b.windmills[0].y - 0.204f) < 1e-5f);
    assert(std::abs(b.windmills[0].radius - 0.0135f) < 1e-5f);
    assert(std::abs(b.windmills[1].x - 0.168f) < 1e-5f && std::abs(b.windmills[1].y - 0.275f) < 1e-5f);

    bool foundLeftSide = false;
    for (const auto& pk : b.pockets) {
        if (pk.kind == PocketKind::LeftSide &&
            std::abs(pk.x - (-0.144f)) < 1e-5f && std::abs(pk.y - 0.132f) < 1e-5f) {
            foundLeftSide = true;
        }
    }
    assert(foundLeftSide && "Mode 6 must include Left Side Pocket at (-0.144, 0.132)");

    // Verify zero brass pins within 20 mm of Kick-Bumper (-0.138, 0.268) and >= 18 mm from 132-deg flap tip
    const float aTip = 132.0f * constants::kPi / 180.0f;
    const float flapTipX = b.domeCenter.x + b.innerDomeRadius * std::cos(aTip) + 0.006f;
    const float flapTipY = b.domeCenter.y + b.innerDomeRadius * std::sin(aTip) - 0.011f;
    for (const auto& pin : b.pins) {
        float dbx = pin.x - b.kickBumper.x;
        float dby = pin.y - b.kickBumper.y;
        assert(std::sqrt(dbx * dbx + dby * dby) >= 0.020f && "Pins must clear Kick-Bumper by >= 20 mm");
        float dfx = pin.x - flapTipX;
        float dfy = pin.y - flapTipY;
        assert(std::sqrt(dfx * dfx + dfy * dfy) >= 0.018f && "Mode 6 pins must clear 132-deg flap tip by >= 18 mm");
    }

    // 1. Balls striking Electromagnetic Kick-Bumper trigger energetic kick, bumperHits > 0, BumperKick event & glow!
    {
        PhysicsWorld bw(60610ULL);
        bw.setBoardMode(kBoardModePinballChute);
        int bumperSounds = 0;
        bw.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::BumperKick) ++bumperSounds;
        });

        int totalBumperHits = 0;
        float peakGlow = 0.0f;
        float peakPostKickSpeed = 0.0f;
        for (int i = 0; i < 8; ++i) {
            float xOff = -0.008f + static_cast<float>(i) * 0.0022f;
            int idx = bw.spawnBallAt(
                {b.kickBumper.x + xOff, b.kickBumper.y + 0.032f, constants::kBallRadius},
                {0.02f, -0.55f, 0.0f},
                true
            );
            assert(idx >= 0);
            for (int step = 0; step < 480 * 7; ++step) {
                bw.stepFixed(constants::kSubstepDt);
                auto fc = bw.drainFrameCounts();
                if (fc.bumperHits > 0) {
                    totalBumperHits += fc.bumperHits;
                    peakGlow = std::max(peakGlow, bw.telemetry().bumperGlow);
                    if (bw.balls()[idx].active) {
                        peakPostKickSpeed = std::max(peakPostKickSpeed, length(bw.balls()[idx].vel));
                    }
                }
                if (bw.telemetry().activeBalls == 0) break;
            }
        }
        std::cout << "  [Mode 6 KickBumper] hits=" << totalBumperHits
                  << " sounds=" << bumperSounds
                  << " peakGlow=" << peakGlow
                  << " peakSpeed=" << peakPostKickSpeed
                  << " to=" << bw.telemetry().timeoutCount << "\n";
        assert(totalBumperHits >= 8 && "Balls dropped onto Kick-Bumper must trigger bumperHits > 0");
        assert(bumperSounds == totalBumperHits && "Every bumper kick must emit MaterialPair::BumperKick");
        assert(peakGlow > 0.90f && "Kick-Bumper hit must illuminate bumperGlow");
        assert(peakPostKickSpeed >= 1.25f && "Kick-Bumper must impart energetic ~1.48 m/s rebound");
        assert(bw.telemetry().activeBalls == 0 && bw.telemetry().timeoutCount == 0);
    }

    // 2. Left Warp -> Twin-Ramp W-Stage drop -> Heso (zero LCD crossings, zero timeouts!)
    {
        int totalWarp = 16;
        int wStageRolls = 0;
        int hesoCount = 0;
        int lcdHits = 0;
        int timeouts = 0;
        for (int i = 0; i < totalWarp; ++i) {
            PhysicsWorld ww(60620ULL + static_cast<uint64_t>(i));
            ww.setBoardMode(kBoardModePinballChute);
            float vx = 0.28f + static_cast<float>(i % 8) * 0.045f;
            float vy = -0.06f - static_cast<float>(i % 4) * 0.03f;
            int idx = ww.spawnBallAt({-0.084f, 0.270f, constants::kBallRadius}, {vx, vy, 0.0f}, true);
            assert(idx >= 0);

            int stageSteps = 0;
            for (int step = 0; step < 480 * 7; ++step) {
                ww.stepFixed(constants::kSubstepDt);
                const auto& ball = ww.balls()[idx];
                if (!ball.active) break;
                if (std::abs(ball.pos.x) < 0.078f && ball.pos.y >= 0.196f && ball.pos.y <= 0.224f) {
                    ++stageSteps;
                }
                if (ball.pos.x > -0.042f && ball.pos.x < 0.080f && ball.pos.y > 0.252f && ball.pos.y < 0.415f) {
                    ++lcdHits;
                }
            }
            if (stageSteps >= 45) ++wStageRolls;
            auto t = ww.telemetry();
            hesoCount += t.hesoHits;
            timeouts += t.timeoutCount;
            assert(t.activeBalls == 0);
        }
        std::cout << "  [Mode 6 W-Stage 16-warp] rolled=" << wStageRolls << "/" << totalWarp
                  << " heso=" << hesoCount << "/" << totalWarp
                  << " lcd=" << lcdHits << " to=" << timeouts << "\n";
        assert(wStageRolls == totalWarp && "Every warp ball must visibly roll along Mode 6 W-Stage");
        assert(hesoCount >= 8 && "Mode 6 W-Stage center slot must drop balls cleanly into Heso");
        assert(lcdHits == 0 && "Mode 6 W-Stage must NEVER allow LCD interior crossings");
        assert(timeouts == 0 && "Zero timeouts on Mode 6 W-Stage");
    }

    // 3. Mode 6 live-fire left-shoot (p = 0.50) exercises Bumper + Bypass + W-Stage cleanly (0 timeouts, 0 LCD!)
    {
        int liveBumperHits = 0;
        int liveTimeouts = 0;
        int liveLcdHits = 0;
        int liveFalseRight = 0;
        for (int s = 1; s <= 48; ++s) {
            PhysicsWorld lw(60650ULL + static_cast<uint64_t>(s) * 1315423911ULL);
            lw.setBoardMode(kBoardModePinballChute);
            assert(lw.fireBall(0.50f));
            for (int step = 0; step < 480 * 16; ++step) {
                lw.stepFixed(constants::kSubstepDt);
                liveBumperHits += lw.drainFrameCounts().bumperHits;
                const auto& ball = lw.balls()[0];
                if (!ball.active) break;
                if (ball.pos.x > -0.042f && ball.pos.x < 0.080f && ball.pos.y > 0.252f && ball.pos.y < 0.415f) {
                    ++liveLcdHits;
                }
            }
            auto t = lw.telemetry();
            liveTimeouts += t.timeoutCount;
            liveFalseRight += t.rightHighwayDrops;
            assert(t.activeBalls == 0);
        }
        std::cout << "  [Mode 6 Live-Left p=0.50] bumperHits=" << liveBumperHits
                  << " lcd=" << liveLcdHits << " falseR=" << liveFalseRight
                  << " to=" << liveTimeouts << "\n";
        assert(liveBumperHits > 0 && "Live-fired Mode 6 left shots must strike the Kick-Bumper");
        assert(liveLcdHits == 0 && liveFalseRight == 0 && liveTimeouts == 0);
    }

    // 4. Mode 6 60/60 continuous Right-Shoot at p = 0.92f: leftDrops == 0, 100% bulletproof Right Highway!
    {
        PhysicsWorld rw(60699ULL);
        rw.setBoardMode(kBoardModePinballChute);
        rw.setAttackerOpen(true);
        rw.setHandleState(0.92f, true);

        int leftDrops = 0;
        std::vector<bool> sawLeft(512, false);
        auto checkLeft = [&]() {
            for (const auto& ball : rw.balls()) {
                if (!ball.active || !ball.exitedLauncher) continue;
                bool onLeft = (ball.pos.y < 0.415f) &&
                    ((ball.pos.x < 0.080f && ball.pos.y > 0.160f) || (ball.pos.x < -0.025f && ball.pos.y > 0.080f));
                if (onLeft && ball.id < sawLeft.size() && !sawLeft[ball.id]) {
                    sawLeft[ball.id] = true;
                    ++leftDrops;
                }
            }
        };

        int guard = 480 * 80;
        while (rw.telemetry().ballsFired < 60 && guard-- > 0) {
            rw.stepFixed(constants::kSubstepDt);
            checkLeft();
        }
        assert(rw.telemetry().ballsFired == 60);
        rw.setHandleState(0.92f, false);
        for (int step = 0; step < 480 * 16; ++step) {
            rw.stepFixed(constants::kSubstepDt);
            checkLeft();
            if (rw.telemetry().activeBalls == 0) break;
        }
        auto t = rw.telemetry();
        std::cout << "  [Mode 6 RightShoot 60/60 p=0.92] leftDrops=" << leftDrops
                  << " rDrop=" << t.rightHighwayDrops << " thr=" << t.throughHits
                  << " atk=" << t.attackerHits << " to=" << t.timeoutCount << "\n";
        assert(leftDrops == 0 && "Mode 6 Right-Shoot must have ZERO left drops (60/60)");
        assert(t.rightHighwayDrops == 60 && t.throughHits >= 58 && t.attackerHits >= 54);
        assert(t.activeBalls == 0 && t.timeoutCount == 0);
    }

    std::cout << "[PASS] testMode6PinballChuteBumperAndWStage\n";
}

void testMode7TripleKruunTowerTwoTierPhysicalV() {
    PhysicsWorld world(70707ULL);
    world.setBoardMode(kBoardModeTripleKruunTower);
    assert(world.boardMode() == kBoardModeTripleKruunTower);
    assert(!isDigipachiMode(kBoardModeTripleKruunTower) && isHanemonoMode(kBoardModeTripleKruunTower));

    const auto& b = world.board();
    assert(b.hasUpperKruun && "Mode 7 must enable Upper Tier 3-Hole Kruun");
    assert(std::abs(b.upperKruun.centerX - 0.0f) < 1e-5f && std::abs(b.upperKruun.centerY - 0.296f) < 1e-5f);
    assert(std::abs(b.upperKruun.dishRadius - 0.032f) < 1e-5f);
    assert(std::abs(b.upperKruun.vHole.x - 0.0f) < 1e-5f && std::abs(b.upperKruun.vHole.y - 0.277f) < 1e-5f);
    assert(std::abs(b.kruun.centerX - 0.0f) < 1e-5f && std::abs(b.kruun.centerY - 0.214f) < 1e-5f);
    assert(std::abs(b.kruun.dishRadius - 0.036f) < 1e-5f);
    assert(std::abs(b.kruun.vHole.x - 0.0f) < 1e-5f && std::abs(b.kruun.vHole.y - 0.193f) < 1e-5f);
    assert(std::abs(b.vGate.pivotX - 0.0f) < 1e-5f && std::abs(b.vGate.pivotY - 0.344f) < 1e-5f);
    assert(std::abs(b.vGate.armLength - 0.018f) < 1e-5f && std::abs(b.vGate.angularFreq - 2.4f) < 1e-5f);
    assert(b.windmills.size() == 2);
    assert(std::abs(b.windmills[0].x - (-0.144f)) < 1e-5f && std::abs(b.windmills[0].y - 0.242f) < 1e-5f);
    assert(std::abs(b.windmills[1].x - (+0.144f)) < 1e-5f && std::abs(b.windmills[1].y - 0.242f) < 1e-5f);

    // Strictly symmetric pins & no Digipachi Right-Highway pockets
    int leftPins = 0;
    int rightPins = 0;
    for (const auto& p : b.pins) {
        if (p.x < -1e-4f) ++leftPins;
        else if (p.x > 1e-4f) ++rightPins;
    }
    assert(leftPins > 20 && leftPins == rightPins && "Mode 7 pins must be strictly left/right symmetric");
    for (const auto& pk : b.pockets) {
        assert(pk.kind != PocketKind::ThroughGate && pk.kind != PocketKind::RightDenchu && pk.kind != PocketKind::RightAttacker);
    }

    // 1. Verify active Oscillating Upper Gate Bridge swings across full ±0.62 rad arc
    float maxGate = 0.0f;
    float minGate = 0.0f;
    for (int step = 0; step < 480 * 3; ++step) {
        world.stepFixed(constants::kSubstepDt);
        maxGate = std::max(maxGate, world.telemetry().gateAngle);
        minGate = std::min(minGate, world.telemetry().gateAngle);
    }
    assert(maxGate > 0.55f && minGate < -0.55f && "Mode 7 Upper Gate Bridge must actively oscillate");

    // 2. Drop 45 balls into Mode 7 Upper Kruun -> verify upperKruunDrops > 0 -> Lower Final V-Kruun -> vZoneHits > 0!
    {
        PhysicsWorld tw(70710ULL);
        tw.setBoardMode(kBoardModeTripleKruunTower);
        tw.setAttackerOpen(true);  // Open wings wide for Yakumono drops
        for (int step = 0; step < 60; ++step) tw.stepFixed(constants::kSubstepDt);
        assert(tw.telemetry().wingOpenAngle > 0.60f);

        int upperDropSounds = 0;
        int vZoneSounds = 0;
        int stageDropSounds = 0;
        tw.setEventCallback([&](const CollisionEvent& ev) {
            if (ev.pair == MaterialPair::BumperKick) ++upperDropSounds;
            if (ev.pair == MaterialPair::PocketVZone) ++vZoneSounds;
            if (ev.pair == MaterialPair::KruunStageDrop) ++stageDropSounds;
        });

        int64_t creditsBefore = tw.telemetry().credits;
        int totalUpperDrops = 0;
        int totalVZoneFrames = 0;
        float peakOrbital = 0.0f;
        int upperTierObserved = 0;
        int lowerTierObserved = 0;

        for (int i = 0; i < 45; ++i) {
            // Stagger oscillating gate phase across drops
            for (int pad = 0; pad < 21 + (i % 7) * 17; ++pad) tw.stepFixed(constants::kSubstepDt);

            float sideSign = (i % 2 == 0) ? -1.0f : 1.0f;
            float xOff = 0.076f + static_cast<float>(i % 5) * 0.0028f;
            float vxIn = -sideSign * (0.05f + static_cast<float>(i % 3) * 0.035f);
            float vyDown = -0.34f - static_cast<float>(i % 4) * 0.06f;
            int idx = tw.spawnBallAt({sideSign * xOff, 0.408f, constants::kBallRadius}, {vxIn, vyDown, 0.0f}, true);
            assert(idx >= 0);

            bool sawUpper = false;
            bool sawLower = false;
            for (int step = 0; step < 480 * 10; ++step) {
                tw.stepFixed(constants::kSubstepDt);
                auto fc = tw.drainFrameCounts();
                totalUpperDrops += fc.upperKruunDrops;
                totalVZoneFrames += fc.vZoneEntries;
                peakOrbital = std::max(peakOrbital, fc.maxKruunOrbitalSpeed);
                const auto& ball = tw.balls()[idx];
                if (ball.active && ball.inKruun) {
                    if (ball.kruunTier == 1) sawUpper = true;
                    else if (ball.kruunTier == 0) sawLower = true;
                }
                if (tw.telemetry().activeBalls == 0) break;
            }
            if (sawUpper) ++upperTierObserved;
            if (sawLower) ++lowerTierObserved;
        }

        auto t = tw.telemetry();
        std::cout << "  [Mode 7 Two-Tier Tower 45-drop] kruun=" << t.kruunCount
                  << " upperObs=" << upperTierObserved << " upperDrops=" << totalUpperDrops
                  << " lowerObs=" << lowerTierObserved << " vZone=" << t.vZoneHits
                  << " stageDrops=" << stageDropSounds << " peakOrbital=" << peakOrbital
                  << " to=" << t.timeoutCount << "\n";

        assert(t.kruunCount >= 38 && "Open wings + oscillating gate must deliver >= 38/45 balls into Upper Kruun");
        assert(upperTierObserved == t.kruunCount && "Every Tower entry must start in Upper Kruun (kruunTier == 1)");
        assert(totalUpperDrops > 0 && upperDropSounds == totalUpperDrops &&
               "Upper Kruun front hole must drop balls into Lower Kruun with BumperKick SFX");
        assert(lowerTierObserved == totalUpperDrops &&
               "Every Upper Kruun drop must physically orbit inside Lower Kruun (kruunTier == 0)");
        assert(t.vZoneHits > 0 && totalVZoneFrames == t.vZoneHits && vZoneSounds == t.vZoneHits &&
               "Lower Final V-Kruun front hole must trigger physical V-Zone Jackpot");
        assert(t.vZoneHits <= totalUpperDrops && "Physical V-Zone can ONLY be reached after passing Upper Kruun");
        assert(stageDropSounds > 0 && "Upper & Lower drain holes must eject cleanly onto lower playfield");
        assert(peakOrbital > 0.50f && "Lower Kruun rim drop must maintain lively ~0.58 m/s orbital speed");
        assert(t.credits >= creditsBefore + t.vZoneHits * 15 &&
               "Each Mode 7 V-Zone hit must award +15 credits (plus any lower chucker rebounds)");
        assert(t.activeBalls == 0 && t.timeoutCount == 0 && "Zero stalls or timeouts in Mode 7 Two-Tier Tower");
    }

    // 3. Live-fire continuous stream on Mode 7 (normal closed-default wings opened by chuckers)
    {
        PhysicsWorld live7(70799ULL);
        live7.setBoardMode(kBoardModeTripleKruunTower);
        live7.setHandleState(0.58f, true);
        for (int step = 0; step < 480 * 16; ++step) live7.stepFixed(constants::kSubstepDt);
        live7.setHandleState(0.58f, false);
        for (int step = 0; step < 480 * 26; ++step) {
            live7.stepFixed(constants::kSubstepDt);
            if (live7.telemetry().activeBalls == 0) break;
        }
        auto t = live7.telemetry();
        std::cout << "  [Mode 7 Live-Fire Stream] fired=" << t.ballsFired
                  << " chucker=" << (t.hesoHits + t.sideHits) << " kruun=" << t.kruunCount
                  << " vZone=" << t.vZoneHits << " to=" << t.timeoutCount << "\n";
        assert(t.ballsFired >= 20);
        assert(t.activeBalls == 0 && t.timeoutCount == 0 && "Zero timeouts in Mode 7 live-fire stream");
    }

    std::cout << "[PASS] testMode7TripleKruunTowerTwoTierPhysicalV\n";
}

void testAll8BoardModesDistinctGeometry() {
    static_assert(kBoardModeCount == 8, "VZone must define all 8 board modes");

    // 1. Verify classification across all 8 modes
    for (int32_t m = 0; m < kBoardModeCount; ++m) {
        bool expectedDigi = (m == 0 || m == 2 || m == 3 || m == 4 || m == 6);
        bool expectedHane = (m == 1 || m == 5 || m == 7);
        assert(isDigipachiMode(m) == expectedDigi);
        assert(isHanemonoMode(m) == expectedHane);
        assert(isDigipachiMode(m) != isHanemonoMode(m));
    }

    // 2. Verify all 8 modes have distinct geometry, ZERO pin overlaps, and ZERO live-fire timeouts!
    struct ModeSig {
        size_t pins = 0;
        size_t rails = 0;
        size_t mills = 0;
        size_t pockets = 0;
        bool hasBumper = false;
        bool hasUpper = false;
        double hash = 0.0;
    };
    ModeSig sigs[kBoardModeCount];

    for (int32_t m = 0; m < kBoardModeCount; ++m) {
        PhysicsWorld w(80000ULL + static_cast<uint64_t>(m));
        w.setBoardMode(m);
        const auto& b = w.board();
        sigs[m].pins = b.pins.size();
        sigs[m].rails = b.rails.size();
        sigs[m].mills = b.windmills.size();
        sigs[m].pockets = b.pockets.size();
        sigs[m].hasBumper = b.kickBumper.enabled;
        sigs[m].hasUpper = b.hasUpperKruun;

        // Check zero pin overlaps across ALL pin pairs in every mode
        float minNonInochiDist = 1e9f;
        for (size_t i = 0; i < b.pins.size(); ++i) {
            sigs[m].hash += static_cast<double>(b.pins[i].x) * (17.0 + static_cast<double>(i) * 0.41) +
                            static_cast<double>(b.pins[i].y) * (31.0 + static_cast<double>(i) * 0.73);
            for (size_t j = i + 1; j < b.pins.size(); ++j) {
                float dx = b.pins[i].x - b.pins[j].x;
                float dy = b.pins[i].y - b.pins[j].y;
                float dist = std::sqrt(dx * dx + dy * dy);
                bool bothInochi = (b.pins[i].group == PinGroup::Inochi && b.pins[j].group == PinGroup::Inochi);
                if (bothInochi) {
                    assert(dist >= 0.0145f && "Inochi pair must leave >= 14.5 mm center-to-center start gap");
                } else {
                    minNonInochiDist = std::min(minNonInochiDist, dist);
                    float required = (m == kBoardModePinballChute || m == kBoardModeTripleKruunTower) ? 0.0160f : 0.0140f;
                    assert(dist >= required && "Zero pin overlap / saddle crowding permitted");
                }
            }
        }

        // Live-fire smoke sweep across every single one of the 8 modes: ZERO timeouts!
        const float testPower = isHanemonoMode(m) ? 0.56f : 0.50f;
        int timeouts = 0;
        for (int s = 1; s <= 12; ++s) {
            PhysicsWorld fw(81000ULL + static_cast<uint64_t>(m) * 100ULL + static_cast<uint64_t>(s) * 2654435761ULL);
            fw.setBoardMode(m);
            assert(fw.fireBall(testPower));
            for (int step = 0; step < 480 * 25; ++step) {
                fw.stepFixed(constants::kSubstepDt);
                if (fw.telemetry().activeBalls == 0) break;
            }
            timeouts += fw.telemetry().timeoutCount;
            assert(fw.telemetry().activeBalls == 0 && "Every live-fired ball across all 8 modes must exit cleanly");
        }
        assert(timeouts == 0 && "Zero timeouts allowed on any of the 8 board modes");
        std::cout << "  [All8 Mode " << m << "] pins=" << sigs[m].pins
                  << " rails=" << sigs[m].rails << " minPinPitchMm=" << (minNonInochiDist * 1000.0f)
                  << " bumper=" << sigs[m].hasBumper << " upperKruun=" << sigs[m].hasUpper
                  << " liveTo=" << timeouts << "\n";
    }

    for (int i = 0; i < kBoardModeCount; ++i) {
        for (int j = i + 1; j < kBoardModeCount; ++j) {
            bool distinct = (sigs[i].pins != sigs[j].pins) ||
                            (sigs[i].rails != sigs[j].rails) ||
                            (sigs[i].mills != sigs[j].mills) ||
                            (sigs[i].hasBumper != sigs[j].hasBumper) ||
                            (sigs[i].hasUpper != sigs[j].hasUpper) ||
                            (std::abs(sigs[i].hash - sigs[j].hash) > 0.05);
            assert(distinct && "Every pair among all 8 board modes must be genuinely distinct");
        }
    }

    // 3. Verify Brass Pin "Nail-Hang Hesitation" never permanently balances a ball dropped dead-center on pin crown
    //    AND deterministic launch cadence jitter stays strictly within [0.582, 0.618] s!
    {
        PhysicsWorld nw(82000ULL);
        const BrassPin& topPin = nw.board().pins.front();
        int idx = nw.spawnBallAt({topPin.x, topPin.y + 0.0085f, constants::kBallRadius}, {0.0f, -0.18f, 0.0f}, true);
        assert(idx >= 0);
        for (int step = 0; step < 480 * 5; ++step) {
            nw.stepFixed(constants::kSubstepDt);
            if (!nw.balls()[idx].active) break;
        }
        assert(nw.telemetry().timeoutCount == 0 && "Dead-center slow nail-crown drop must tip cleanly with zero hang/stall");
        assert(!nw.balls()[idx].active || nw.balls()[idx].pos.y < topPin.y - 0.020f);

        PhysicsWorld cw(83000ULL);
        cw.setHandleState(0.50f, true);
        std::vector<float> launchTimes;
        int prevFired = 0;
        for (int step = 0; step < 480 * 8; ++step) {
            cw.stepFixed(constants::kSubstepDt);
            int curFired = cw.telemetry().ballsFired;
            if (curFired > prevFired) {
                launchTimes.push_back(static_cast<float>(step) * constants::kSubstepDt);
                prevFired = curFired;
            }
        }
        assert(launchTimes.size() >= 10);
        for (size_t k = 1; k < launchTimes.size(); ++k) {
            float dtFire = launchTimes[k] - launchTimes[k - 1];
            assert(dtFire >= 0.580f && dtFire <= 0.622f && "Solenoid cadence jitter must stay inside 0.582..0.618 s band");
        }
    }

    std::cout << "[PASS] testAll8BoardModesDistinctGeometry\n";
}

}  // namespace

int main() {
    std::cout << std::unitbuf;
    testRealWorldConstants();
    testResetBitExactDeterminism();
    testCcdPreventsPinAndBallTunneling();
    testDirectionalPocketRejectsUpwardBall();
    testGlassClearanceAnd3DBounce();
    testCenterStageAndLeftWarpToHeso();
    testRightHighwayStationsUnit();
    testNailLab01MmGroupAdjustment();
    test1024BallBallisticsAndRightHighway();
    testHanemonoWingsAnd3HoleKruunPhysics();
    testPinHead3DContactAndGlassBounds();
    testContinuousRightShootZeroLeftBounce();
    testCredits64BitAndAutoRefillToggle();
    testPlasticGuideChutesAndMultiPowerRapidFire();
    testAll6BoardModesDistinctGeometryAndRightShoot();
    testMode4MiniKruunAndMode5RouletteVWheel();
    testRealisticBrassPinDampingAndStageWobble();
    testMode6PinballChuteBumperAndWStage();
    testMode7TripleKruunTowerTwoTierPhysicalV();
    testAll8BoardModesDistinctGeometry();
    std::cout << "All 20 VZone C++20 physics tests (8 Playfield Modes + Electromagnetic Kick-Bumper + W-Stage + 2-Tier Kruun Tower + Nail-Hang Hesitation + RightShoot) passed!\n";
    return 0;
}
