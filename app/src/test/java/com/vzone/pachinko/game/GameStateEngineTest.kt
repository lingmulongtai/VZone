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

        // Advancing time consumes reserves cleanly
        repeat(350) { engine.update(0.02f) }
        assertTrue(engine.state.reserveCount < GameStateEngine.MAX_RESERVES)
    }

    @Test
    fun vZoneDirectEntryTriggersImmediateFeverAndStacksCombo() {
        val engine = GameStateEngine(Random(42))
        val trig1 = engine.onVZoneDirectEntry()
        assertTrue(trig1.jackpotWon)
        assertTrue(engine.state.isFeverActive)
        assertEquals(SpinPhase.JACKPOT_FEVER, engine.state.phase)
        assertEquals(1, engine.state.feverCombo)
        assertEquals(Triple(7, 7, 7), engine.state.reelDigits)

        val trig2 = engine.onVZoneDirectEntry()
        assertTrue(trig2.jackpotWon)
        assertEquals(2, engine.state.feverCombo)
        assertTrue(engine.state.bannerText.contains("RUSH x2"))

        // Fever expires cleanly after duration
        repeat(800) { engine.update(0.02f) }
        assertFalse(engine.state.isFeverActive)
        assertEquals(SpinPhase.IDLE, engine.state.phase)
    }
}
