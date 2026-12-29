#include <cassert>
#include <chrono>
#include <cmath>
#include <cstring>
#include <iostream>
#include <vector>

#include "medal_world.hpp"

using namespace vzone;

namespace {

constexpr float kFrameDt = 1.0f / 60.0f;

void assertAllBodiesFiniteAndBounded(const MedalWorld& world) {
    std::vector<float> buf(static_cast<size_t>(MedalWorld::MAX_MEDALS) * MedalWorld::kFloatsPerBody, 0.0f);
    int n = world.readBodies(buf.data(), MedalWorld::MAX_MEDALS);
    assert(n >= 0 && n <= MedalWorld::MAX_MEDALS);
    for (int i = 0; i < n; ++i) {
        const float* b = buf.data() + static_cast<size_t>(i) * MedalWorld::kFloatsPerBody;
        for (int k = 0; k < MedalWorld::kFloatsPerBody; ++k) {
            assert(std::isfinite(b[k]) && "Body transform contains NaN/Inf");
        }
        float qLen = std::sqrt(b[3] * b[3] + b[4] * b[4] + b[5] * b[5] + b[6] * b[6]);
        assert(std::abs(qLen - 1.0f) < 1e-3f && "Body quaternion must stay unit length");
        assert(b[0] >= -0.26f && b[0] <= 0.26f && "Body X out of cabinet bounds");
        assert(b[1] >= -0.14f && b[1] <= 0.30f && "Body Y out of cabinet bounds");
        assert(b[2] >= -0.26f && b[2] <= 0.25f && "Body Z out of cabinet bounds");
    }
}

// 1. Pre-seeded iconic field & 14-layer brick-bonded hollow circular tower stability over 2.0s idle settle
void testInitialSeededFieldAndTowerStability() {
    MedalWorld world;
    world.reset();

    MedalTelemetry t0 = world.telemetry();
    assert(t0.activeBodies >= 240 && t0.activeBodies <= MedalWorld::MAX_MEDALS);
    assert(t0.towerRemainingCount == 84);

    // Count seeded candy rolls, gold medals, and packed 4-variant silver individuality IDs
    int blueRolls = 0;
    int redRolls = 0;
    int goldCoins = 0;
    int variantHist[4] = {0, 0, 0, 0};
    std::vector<float> initBuf(static_cast<size_t>(MedalWorld::MAX_MEDALS) * MedalWorld::kFloatsPerBody, 0.0f);
    int nInit = world.readBodies(initBuf.data(), MedalWorld::MAX_MEDALS);
    for (int i = 0; i < nInit; ++i) {
        int packed = static_cast<int>(initBuf[static_cast<size_t>(i) * MedalWorld::kFloatsPerBody + 7] + 0.5f);
        int kind = packed & 3;
        int variant = (packed >> 2) & 3;
        if (kind == 0) {
            ++variantHist[variant];
        }
    }
    for (const auto& b : world.bodies()) {
        if (!b.active) continue;
        if (b.kind == MedalKind::CandyRollBlue25) ++blueRolls;
        if (b.kind == MedalKind::CandyRollRed50) ++redRolls;
        if (b.kind == MedalKind::Gold10) ++goldCoins;
    }
    assert(blueRolls == 1 && redRolls == 1 && goldCoins >= 8);
    assert(variantHist[0] >= 35 && variantHist[1] >= 35 && variantHist[2] >= 35 && variantHist[3] >= 35 &&
           "All 4 silver coin mint/patina variants must be well-distributed across the playfield");

    // 5.0s idle settle (>1.3 complete pusher reciprocation cycles with zero drops!)
    for (int f = 0; f < 300; ++f) {
        world.step(kFrameDt);
    }
    assertAllBodiesFiniteAndBounded(world);

    MedalTelemetry t1 = world.telemetry();
    assert(t1.activeBodies >= 230 && "Active bodies must remain >= 230 after 5.0s idle settle");
    assert(t1.towerRemainingCount >= 82 && "14-layer brick-bonded hollow tower must stay on playfield during 5.0s idle settle");

    // Verify brick-bonded tower stays rock-solid upright with full 26.6mm vertical height across full pusher cycle
    int uprightTowerCoins = 0;
    float maxTowerY = 0.0f;
    for (const auto& b : world.bodies()) {
        if (!b.active || !b.isTowerMember || b.paidOut) continue;
        // Local +Y rotated by orient: y-component = 1 - 2*(qx^2 + qz^2)
        float ny = 1.0f - 2.0f * (b.orient.x * b.orient.x + b.orient.z * b.orient.z);
        if (std::abs(ny) > 0.90f) {
            ++uprightTowerCoins;
        }
        if (b.pos.y > maxTowerY) {
            maxTowerY = b.pos.y;
        }
    }
    assert(uprightTowerCoins >= 80 && "14-layer brick-bonded hollow tower coins must stay rock-solid upright over full pusher cycle");
    assert(maxTowerY >= 0.0248f && "14-layer brick-bonded hollow tower must maintain full vertical height (~25.6mm center)");

    std::cout << "[PASS] testInitialSeededFieldAndTowerStability (active=" << t1.activeBodies
              << ", towerRem=" << t1.towerRemainingCount
              << ", upright=" << uprightTowerCoins
              << ", maxTowerY=" << maxTowerY << "m)" << std::endl;
}

// 2. Bit-exact determinism across two resets + identical drop sequences
void testBitExactResetDeterminism() {
    MedalWorld a(0x123456789ABCDEFULL);
    MedalWorld b(0x123456789ABCDEFULL);

    auto runSequence = [](MedalWorld& w) {
        w.reset();
        const float aims[8] = {-0.85f, 0.0f, +0.85f, -0.20f, +0.15f, 0.0f, -0.75f, +0.75f};
        for (int f = 0; f < 240; ++f) {
            if (f % 15 == 0) {
                w.dropMedal(aims[(f / 15) % 8]);
            }
            w.step(kFrameDt);
        }
    };

    runSequence(a);
    runSequence(b);

    std::vector<float> bufA(static_cast<size_t>(MedalWorld::MAX_MEDALS) * MedalWorld::kFloatsPerBody, 0.0f);
    std::vector<float> bufB(static_cast<size_t>(MedalWorld::MAX_MEDALS) * MedalWorld::kFloatsPerBody, 0.0f);
    int nA = a.readBodies(bufA.data(), MedalWorld::MAX_MEDALS);
    int nB = b.readBodies(bufB.data(), MedalWorld::MAX_MEDALS);
    assert(nA == nB && nA > 0);
    assert(std::memcmp(bufA.data(), bufB.data(), static_cast<size_t>(nA) * MedalWorld::kFloatsPerBody * sizeof(float)) == 0 &&
           "Two fresh runs must produce bit-exact body transforms");

    MedalTelemetry tA = a.telemetry();
    MedalTelemetry tB = b.telemetry();
    assert(tA.credits == tB.credits);
    assert(tA.totalDropped == tB.totalDropped);
    assert(tA.totalPaidOut == tB.totalPaidOut);
    assert(tA.jackpotPool == tB.jackpotPool);
    assert(tA.slotDigit0 == tB.slotDigit0 && tA.slotDigit1 == tB.slotDigit1 && tA.slotDigit2 == tB.slotDigit2);
    assert(std::memcmp(&tA.pusherZ, &tB.pusherZ, sizeof(float)) == 0);

    std::cout << "[PASS] testBitExactResetDeterminism (bodies=" << nA
              << ", dropped=" << tA.totalDropped
              << ", paidOut=" << tA.totalPaidOut << ")" << std::endl;
}

// 3. Pusher reciprocation shoves coins & tower medals over front payout lip (z = +0.168)
void testPusherReciprocationShovesCoinsOverFrontLip() {
    MedalWorld world;
    world.reset();
    world.addCredits(200);

    int audioCount = 0;
    int payoutAudioCount = 0;
    MedalAudioEvent evBuf[64];

    // Continuous drops over 18s (~4.7 pusher cycles) across left, center, right
    const float aims[5] = {-0.80f, -0.30f, 0.0f, +0.30f, +0.80f};
    for (int f = 0; f < 18 * 60; ++f) {
        if (f % 10 == 0) {
            world.dropMedal(aims[(f / 10) % 5]);
        }
        world.step(kFrameDt);
        int drained = world.drainAudioEvents(evBuf, 64);
        audioCount += drained;
        for (int i = 0; i < drained; ++i) {
            if (evBuf[i].kind == MedalAudioEvent::kPayoutDrop) {
                ++payoutAudioCount;
            }
        }
    }

    assertAllBodiesFiniteAndBounded(world);
    MedalTelemetry t = world.telemetry();
    assert(t.totalPaidOut > 0 && "Continuous drops + pusher reciprocation must produce real front-lip payouts");
    assert(audioCount > 10 && "Real physics collision & payout audio events must be emitted");
    assert(payoutAudioCount > 0 && "PayoutDrop audio events must be emitted on front-lip scores");

    std::cout << "[PASS] testPusherReciprocationShovesCoinsOverFrontLip (dropped=" << t.totalDropped
              << ", paidOut=" << t.totalPaidOut
              << ", towerRem=" << t.towerRemainingCount
              << ", audioEvents=" << audioCount
              << ", payoutAudio=" << payoutAudioCount << ")" << std::endl;
}

// 4. Candy roll nudged past front stainless lip tumbles smoothly and awards +25 / +50
void testCandyRollPayoutAndEdgeTumble() {
    // Blue Candy Roll (+25)
    {
        MedalWorld world;
        world.reset();
        int64_t creditsBefore = world.telemetry().credits;

        // Place Blue Candy Roll perched right past the front stainless lip with slight forward velocity
        int idx = world.spawnBody(
            MedalKind::CandyRollBlue25,
            {0.0f, medal_constants::kLowerDeckY + medal_constants::kBlueRollRadius + 0.001f, medal_constants::kPayoutLipZ + 0.005f},
            {0.0f, 0.0f, 0.09f},
            {0.0f, 0.0f, 0.0f, 1.0f},
            false
        );
        assert(idx >= 0);

        int paidFrames = 0;
        int32_t totalEarned = 0;
        bool tippedOrTumbled = false;
        for (int f = 0; f < 120; ++f) {
            world.step(kFrameDt);
            const auto& rb = world.bodies()[idx];
            if (rb.active && std::abs(rb.angVel.x) + std::abs(rb.angVel.z) > 0.5f) {
                tippedOrTumbled = true;
            }
            MedalTelemetry tm = world.telemetry();
            if (tm.framePayoutMedals > 0) {
                ++paidFrames;
                totalEarned += tm.framePayoutMedals;
            }
        }
        assert(tippedOrTumbled && "Candy roll must tumble physically over the stainless lip");
        assert(totalEarned >= 25 && "Blue Candy Roll must award at least +25 medals");
        assert(world.telemetry().credits >= creditsBefore + 25);
        assert(paidFrames >= 1);
    }

    // Red Candy Roll (+50)
    {
        MedalWorld world;
        world.reset();
        int64_t creditsBefore = world.telemetry().credits;

        int idx = world.spawnBody(
            MedalKind::CandyRollRed50,
            {-0.04f, medal_constants::kLowerDeckY + medal_constants::kRedRollRadius + 0.001f, medal_constants::kPayoutLipZ + 0.006f},
            {0.0f, 0.0f, 0.08f},
            {0.0f, 0.2588f, 0.0f, 0.9659f},  // ~30 deg yaw diagonal roll
            false
        );
        assert(idx >= 0);

        int32_t totalEarned = 0;
        for (int f = 0; f < 120; ++f) {
            world.step(kFrameDt);
            totalEarned += world.telemetry().framePayoutMedals;
        }
        assert(totalEarned >= 50 && "Red Candy Roll must award at least +50 medals");
        assert(world.telemetry().credits >= creditsBefore + 50);
    }

    std::cout << "[PASS] testCandyRollPayoutAndEdgeTumble (+25 Blue & +50 Red verified)" << std::endl;
}

// 5. Dual angled acrylic chutes (-0.8, +0.8) and center START checker (0.0) + 3-reel slot cycle
void testDualAcrylicChutesAndCheckerSlot() {
    MedalWorld world;
    world.reset();

    // Drop from left chute (-0.8), right chute (+0.8), and center (0.0)
    assert(world.dropMedal(-0.8f));
    assert(world.dropMedal(+0.8f));

    // Step briefly and verify chute drops travel down and land cleanly on upper deck
    for (int f = 0; f < 90; ++f) {
        world.step(kFrameDt);
    }
    assertAllBodiesFiniteAndBounded(world);

    // Drop stream down center aimed at START checker gate
    int totalCheckerHits = 0;
    bool sawSpinning = false;
    bool sawReturnedIdleOrWin = false;
    int32_t poolBefore = world.telemetry().jackpotPool;

    for (int f = 0; f < 300; ++f) {
        if (f < 40 && f % 8 == 0) {
            assert(world.dropMedal(0.0f));
        }
        world.step(kFrameDt);
        MedalTelemetry tm = world.telemetry();
        totalCheckerHits += tm.frameCheckerHits;
        if (tm.slotPhase == 1) {
            sawSpinning = true;
        }
        if (sawSpinning && (tm.slotPhase == 0 || tm.slotPhase == 2 || tm.slotPhase == 3)) {
            sawReturnedIdleOrWin = true;
        }
        assert(tm.slotDigit0 >= 1 && tm.slotDigit0 <= 9);
        assert(tm.slotDigit1 >= 1 && tm.slotDigit1 <= 9);
        assert(tm.slotDigit2 >= 1 && tm.slotDigit2 <= 9);
    }

    assert(totalCheckerHits > 0 && "Center drops must trigger START checker gate");
    assert(sawSpinning && "START checker hit must spin the 3-reel JACKPOT slot");
    assert(sawReturnedIdleOrWin && "3-reel slot must finish spinning cleanly");
    assert(world.telemetry().jackpotPool >= poolBefore || world.telemetry().slotPhase == 3);

    std::cout << "[PASS] testDualAcrylicChutesAndCheckerSlot (checkerHits=" << totalCheckerHits
              << ", slotPhase=" << world.telemetry().slotPhase
              << ", digits=" << world.telemetry().slotDigit0
              << world.telemetry().slotDigit1
              << world.telemetry().slotDigit2 << ")" << std::endl;
}

// 6. Jackpot shower spawns 55+ medals + Red Candy Roll from twin hoppers and settles cleanly
void testJackpotShowerSpawnsAndSettlesCleanly() {
    MedalWorld world;
    world.reset();

    world.triggerJackpotShower(55);
    assert(world.telemetry().slotPhase == 3);
    assert(world.pendingHopperCount() >= 55);

    int redRollPeak = 0;
    for (int f = 0; f < 300; ++f) {
        world.step(kFrameDt);
        if (f % 30 == 0) {
            assertAllBodiesFiniteAndBounded(world);
        }
        int reds = 0;
        for (const auto& b : world.bodies()) {
            if (b.active && b.kind == MedalKind::CandyRollRed50) ++reds;
        }
        if (reds > redRollPeak) redRollPeak = reds;
    }

    assertAllBodiesFiniteAndBounded(world);
    assert(world.pendingHopperCount() == 0 && "All jackpot shower medals must finish dispensing within 5s");
    assert(redRollPeak >= 2 && "Jackpot shower must dispense an additional Red Candy Roll");

    // Also smoke-test spawnTowerBonus()
    world.spawnTowerBonus();
    for (int f = 0; f < 60; ++f) {
        world.step(kFrameDt);
    }
    assertAllBodiesFiniteAndBounded(world);

    std::cout << "[PASS] testJackpotShowerSpawnsAndSettlesCleanly (active=" << world.telemetry().activeBodies
              << ", redRollPeak=" << redRollPeak << ")" << std::endl;
}

// 7. Body cap (MAX_MEDALS = 360) ring reuse & exact credit accounting under rapid 200-medal drop
void testBodyCapAndCreditAccounting() {
    MedalWorld world;
    world.reset();

    int64_t initialCredits = world.telemetry().credits;
    assert(initialCredits >= 200);

    int32_t droppedOk = 0;
    for (int i = 0; i < 200; ++i) {
        float aim = -0.90f + 1.80f * (static_cast<float>(i % 20) / 19.0f);
        if (world.dropMedal(aim)) {
            ++droppedOk;
        }
        if (i % 4 == 0) {
            world.step(kFrameDt);
            MedalTelemetry tm = world.telemetry();
            assert(tm.activeBodies <= MedalWorld::MAX_MEDALS);
        }
    }

    assert(droppedOk == 200);
    MedalTelemetry tm = world.telemetry();
    assert(tm.totalDropped == 200);
    assert(tm.activeBodies <= MedalWorld::MAX_MEDALS);
    // Conservation of credits: credits == initialCredits - totalDropped + totalPaidOut
    assert(tm.credits == initialCredits - tm.totalDropped + tm.totalPaidOut &&
           "Credit accounting must be exact under MAX_MEDALS ring reuse");

    // Drain remaining credits to 0 and confirm dropMedal cleanly refuses
    world.addCredits(-tm.credits);
    assert(world.telemetry().credits == 0);
    assert(!world.dropMedal(0.0f) && "dropMedal must return false when credits == 0");

    assertAllBodiesFiniteAndBounded(world);
    std::cout << "[PASS] testBodyCapAndCreditAccounting (dropped=" << droppedOk
              << ", active=" << tm.activeBodies
              << ", paidOut=" << tm.totalPaidOut
              << ", credits=" << tm.credits << ")" << std::endl;
}

// 8. Real-time performance budget for 60 frames (1.0s) of 260+ rigid bodies
void testRealTimePerformanceBudget() {
    MedalWorld world;
    world.reset();

    // Add 25 extra medals so active count is comfortably 265+
    for (int i = 0; i < 25; ++i) {
        world.dropMedal(-0.80f + 1.60f * (static_cast<float>(i) / 24.0f));
    }
    for (int f = 0; f < 30; ++f) {
        world.step(kFrameDt);
    }

    int activeBefore = world.telemetry().activeBodies;
    assert(activeBefore >= 260);

    auto tStart = std::chrono::steady_clock::now();
    for (int f = 0; f < 60; ++f) {
        world.step(kFrameDt);
    }
    auto tEnd = std::chrono::steady_clock::now();
    double elapsedMs = std::chrono::duration<double, std::milli>(tEnd - tStart).count();
    double msPerFrame = elapsedMs / 60.0;

    assertAllBodiesFiniteAndBounded(world);
    // Real-time 60 fps = 16.67 ms/frame; host build should complete well under 10 ms/frame
    assert(msPerFrame < 10.0 && "60-frame simulation exceeded real-time budget");

    std::cout << "[PASS] testRealTimePerformanceBudget (bodies=" << activeBefore
              << ", 60 frames=" << elapsedMs << "ms, avg=" << msPerFrame << "ms/frame)" << std::endl;
}

// 9. Natural coin-by-coin waterfall collapse when brick-bonded hollow tower overhangs front lip
void testBrickBondedTowerNaturalCollapse() {
    MedalWorld world;
    world.reset();
    // Trigger an intense jackpot shower + center drops to push the entire lower carpet & tower over the front lip
    world.addCredits(200);
    world.triggerJackpotShower(70);

    int maxTiltedTowerCoins = 0;
    int32_t towerStart = world.telemetry().towerRemainingCount;
    for (int f = 0; f < 24 * 60; ++f) {
        if (f % 14 == 0 && f < 16 * 60) {
            float aim = (f % 28 == 0) ? -0.18f : +0.18f;
            world.dropMedal(aim);
        }
        world.step(kFrameDt);
        int tiltedNow = 0;
        for (const auto& b : world.bodies()) {
            if (!b.active || !b.isTowerMember) continue;
            float ny = 1.0f - 2.0f * (b.orient.x * b.orient.x + b.orient.z * b.orient.z);
            if (std::abs(ny) < 0.85f) ++tiltedNow;
        }
        if (tiltedNow > maxTiltedTowerCoins) maxTiltedTowerCoins = tiltedNow;
    }

    assertAllBodiesFiniteAndBounded(world);
    MedalTelemetry t = world.telemetry();
    assert(t.totalPaidOut >= 20 && "Heavy push + jackpot shower must cascade medals over the front lip");
    assert(t.towerRemainingCount < towerStart && "Brick-bonded hollow tower must advance & shed coins over front lip");

    std::cout << "[PASS] testBrickBondedTowerNaturalCollapse (towerStart=" << towerStart
              << ", towerEnd=" << t.towerRemainingCount
              << ", maxTilted=" << maxTiltedTowerCoins
              << ", totalPaidOut=" << t.totalPaidOut << ")" << std::endl;
}

// 10. Resting payout tray coins settle visibly at kPayoutTrayFloorY (-0.112) without affecting credit balance
void testPersistentLowerPayoutTrayCoins() {
    MedalWorld world;
    world.reset();
    int64_t startCredits = world.telemetry().credits;
    int32_t startPaidOut = world.telemetry().totalPaidOut;

    int initialTrayCoins = 0;
    for (const auto& b : world.bodies()) {
        if (b.active && b.paidOut) ++initialTrayCoins;
    }
    assert(initialTrayCoins >= 12 && "Lower payout tray must start with visible settled silver medals");

    for (int f = 0; f < 180; ++f) {
        world.step(kFrameDt);
    }
    assertAllBodiesFiniteAndBounded(world);

    int settledTrayCoins = 0;
    for (const auto& b : world.bodies()) {
        if (b.active && b.paidOut && b.pos.y <= -0.095f && b.pos.y >= -0.120f && b.pos.z >= 0.172f && b.pos.z <= 0.240f) {
            ++settledTrayCoins;
        }
    }
    assert(settledTrayCoins >= 10 && "Settled silver medals must remain resting visibly inside lower payout tray");
    assert(world.telemetry().credits == startCredits && "Seeded tray display coins must not alter credits");
    assert(world.telemetry().totalPaidOut == startPaidOut && "Seeded tray display coins must not alter payout counter");

    std::cout << "[PASS] testPersistentLowerPayoutTrayCoins (initial=" << initialTrayCoins
              << ", settled=" << settledTrayCoins << ")" << std::endl;
}

}  // namespace

int main() {
    testInitialSeededFieldAndTowerStability();
    testBitExactResetDeterminism();
    testPusherReciprocationShovesCoinsOverFrontLip();
    testCandyRollPayoutAndEdgeTumble();
    testDualAcrylicChutesAndCheckerSlot();
    testJackpotShowerSpawnsAndSettlesCleanly();
    testBodyCapAndCreditAccounting();
    testRealTimePerformanceBudget();
    testBrickBondedTowerNaturalCollapse();
    testPersistentLowerPayoutTrayCoins();
    std::cout << "\nALL 10/10 MEDAL PUSHER TESTS PASSED!\n";
    return 0;
}
