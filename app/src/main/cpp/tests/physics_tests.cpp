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
        int creditsBefore = kWorld.telemetry().credits;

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
    testHanemonoWingsAnd3HoleKruunPhysics();
    std::cout << "All 10 VZone C++20 physics tests (Digipachi + Hanemono) passed!\n";
    return 0;
}
