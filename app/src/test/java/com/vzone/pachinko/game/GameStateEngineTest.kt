package com.vzone.pachinko.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameStateEngineTest {

    @Test
    fun hesoEntryQueuesUpToMaxReservesAndConsumesAutomatically() {
        val engine = GameStateEngine(Random(1234))
        assertEquals(SpinPhase.IDLE, engine.state.phase)

        // First Heso starts spinning immediately
        engine.onHesoEntry()
        assertEquals(SpinPhase.SPINNING, engine.state.phase)
        assertEquals(0, engine.state.reserveCount)

        // Next 5 Heso entries cap at MAX_RESERVES (4)
        repeat(5) { engine.onHesoEntry() }
        assertEquals(GameStateEngine.MAX_RESERVES, engine.state.reserveCount)
        assertEquals(GameStateEngine.MAX_RESERVES, engine.state.reserveGrades.size)

        // Advancing time consumes reserves cleanly
        repeat(450) { engine.update(0.02f) }
        assertTrue(engine.state.reserveCount < GameStateEngine.MAX_RESERVES)
    }

    @Test
    fun vZoneDirectEntryTriggersGiantGimmickCrashBonusAndRush() {
        val engine = GameStateEngine(Random(42))
        val trig1 = engine.onVZoneDirectEntry()
        assertTrue(trig1.gimmickCrashed)
        assertTrue(trig1.jackpotWon)
        assertTrue(engine.state.isFeverActive)
        assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
        assertEquals(1, engine.state.feverCombo)
        assertEquals(Triple(7, 7, 7), engine.state.reelDigits)
        assertTrue(engine.state.attackerOpen)
        assertTrue(engine.state.rightShootGuided)
        assertTrue(engine.state.bonusTargetBalls >= 3000)

        // Advance past 1.25s gimmick crash -> enters BONUS_PAYOUT
        repeat(75) { engine.update(0.02f) }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        assertTrue(engine.state.attackerOpen)

        // Feeding Right Attacker completes BONUS and enters RUSH_ST (ST 144)
        var guard = 0
        while (engine.state.phase == SpinPhase.BONUS_PAYOUT && guard++ < 25) {
            engine.onAttackerEntry(1)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertEquals(GameStateEngine.RUSH_ST_SPINS, engine.state.rushSpinsLeft)
        assertTrue(engine.state.isFeverActive)

        // Direct V entry during RUSH stacks combo and awards 6000 BONUS!
        val trig2 = engine.onVZoneDirectEntry()
        assertTrue(trig2.gimmickCrashed)
        assertEquals(2, engine.state.feverCombo)
        assertEquals(6000, engine.state.bonusTargetBalls)
        assertTrue(engine.state.bonusTypeLabel.contains("6000"))
        assertTrue(engine.state.vLampLit)
    }

    @Test
    fun throughGateOpensDenchuAndDrivesRightShootingRush() {
        val engine = GameStateEngine(Random(99))
        assertFalse(engine.state.denchuOpen)
        engine.onThroughGatePass(1)
        assertTrue(engine.state.denchuOpen)
        assertTrue(engine.state.denchuOpenTimer > 1.0f)
    }

    @Test
    fun reachPushClimaxAndLotteryWinFlowWorksEndToEnd() {
        var sawReach = false
        var sawPushPrompt = false
        var sawJackpotCrash = false

        for (seed in 1..120) {
            val engine = GameStateEngine(Random(seed))
            engine.settings = GameCustomSettings(specMode = MachineSpecMode.PRACTICE)
            engine.onHesoEntry()
            for (step in 0 until 320) {
                val trig = engine.update(0.02f)
                if (trig.reachStarted) {
                    assertTrue(engine.state.bannerText.isNotEmpty())
                    assertTrue(engine.state.bannerTimer > 1.0f)
                    sawReach = true
                }
                if (trig.pushPromptStarted) {
                    assertEquals(SpinPhase.PUSH_CLIMAX, engine.state.phase)
                    assertTrue(engine.state.pushPromptActive)
                    sawPushPrompt = true
                    // Player slams physical PUSH button!
                    val pushRes = engine.onPushButtonPressed()
                    if (pushRes.jackpotWon) {
                        assertTrue(pushRes.gimmickCrashed)
                        assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
                        assertTrue(engine.state.bannerText.contains("BONUS"))
                        sawJackpotCrash = true
                    }
                    break
                }
            }
            if (sawReach && sawPushPrompt && sawJackpotCrash) break
        }
        assertTrue("Must observe SP Reach", sawReach)
        assertTrue("Must observe PUSH_CLIMAX prompt", sawPushPrompt)
        assertTrue("Must observe PUSH -> GIMMICK_CRASH win", sawJackpotCrash)
    }

    @Test
    fun dataLampAndNailLabStateComputeExpectedValues() {
        val tracker = DataLampTracker()
        tracker.record(credits = 350, ballsFired = 250, hesoHits = 20, vZoneHits = 2, kruunEntries = 5, currentRushChain = 3)
        assertEquals(20.0f, tracker.snapshot.spinsPer1k, 0.01f)
        assertEquals(100, tracker.snapshot.netBalanceBalls)
        assertEquals(3, tracker.snapshot.maxRushChain)
        assertTrue(tracker.snapshot.slumpHistory.size >= 2)

        var lab = NailLabState()
        lab = lab.nudge(NailLabGroup.INOCHI, 0.1f).nudge(NailLabGroup.INOCHI, 0.3f)
        assertEquals(0.4f, lab.inochiDeltaMm, 0.001f)
        lab = lab.applyPreset(NailPreset.AMAI)
        assertEquals(NailPreset.AMAI.inochiMm, lab.inochiDeltaMm, 0.001f)
    }
}
