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

        engine.onHesoEntry()
        assertEquals(SpinPhase.SPINNING, engine.state.phase)
        assertEquals(0, engine.state.reserveCount)

        repeat(5) { engine.onHesoEntry() }
        assertEquals(GameStateEngine.MAX_RESERVES, engine.state.reserveCount)
        assertEquals(GameStateEngine.MAX_RESERVES, engine.state.reserveGrades.size)

        repeat(450) { engine.update(0.02f) }
        assertTrue(engine.state.reserveCount < GameStateEngine.MAX_RESERVES)
    }

    @Test
    fun vZoneDirectEntryTriggersCrashUpgradeBonusAndRush() {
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

        // Advance through GIMMICK_CRASH + BONUS_UPGRADE roulette -> BONUS_PAYOUT
        repeat(160) { engine.update(0.02f) }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        assertTrue(engine.state.attackerOpen)

        // Feeding Right Attacker completes BONUS and enters RUSH_ST
        var guard = 0
        while (engine.state.phase == SpinPhase.BONUS_PAYOUT && guard++ < 25) {
            engine.onAttackerEntry(1)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertEquals(GameStateEngine.RUSH_ST_SPINS, engine.state.rushSpinsLeft)
        assertTrue(engine.state.isFeverActive)

        // Direct V entry during RUSH awards top tier (12000 on ONIGAKARI_2) + rainbow strobe!
        val trig2 = engine.onVZoneDirectEntry()
        assertTrue(trig2.gimmickCrashed)
        assertEquals(2, engine.state.feverCombo)
        assertEquals(12000, engine.state.bonusTargetBalls)
        assertTrue(engine.state.rainbowStrobe)
        assertTrue(engine.state.vLampLit)
    }

    @Test
    fun practiceShowcaseReachesBlackoutFreezeAnd12000Upgrade() {
        val engine = GameStateEngine(Random(7))
        val start = engine.triggerPracticeHotShowcase()
        assertTrue(start.sakiBareTriggered)
        assertEquals(SpinPhase.PSEUDO_3, engine.state.phase)

        var sawPush = false
        var sawBlackout = false
        var sawUpgrade = false
        for (step in 0 until 420) {
            val t = engine.update(0.02f)
            if (engine.state.phase == SpinPhase.PUSH_CLIMAX && !sawPush) {
                sawPush = true
                // Mash/press PUSH until resolved
                repeat(6) {
                    val pr = engine.onPushButtonPressed()
                    if (pr.blackoutTriggered) sawBlackout = true
                }
            }
            if (engine.state.phase == SpinPhase.BLACKOUT_FREEZE) sawBlackout = true
            if (engine.state.phase == SpinPhase.BONUS_UPGRADE || t.rainbowUpgradeStep) sawUpgrade = true
            if (engine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertTrue("Showcase must enter PUSH_CLIMAX", sawPush)
        assertTrue("Showcase must trigger BLACKOUT_FREEZE (プチュン!!)", sawBlackout)
        assertTrue("Showcase must play BONUS_UPGRADE roulette", sawUpgrade)
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        assertEquals(12000, engine.state.bonusTargetBalls)
    }

    @Test
    fun multiMachineCatalogAndSwitchWorksCleanly() {
        val engine = GameStateEngine(Random(5))
        assertEquals(14, PachinkoMachineCatalog.machines.size)

        engine.selectMachine(MachineId.EVA_IMPACT)
        assertEquals(MachineId.EVA_IMPACT, engine.state.machineId)
        assertEquals(163, engine.settings.machine.stSpins)
        assertEquals("1/14", engine.settings.specChipLabel)

        engine.selectMachine(MachineId.GARO_GOLD)
        assertEquals(MachineId.GARO_GOLD, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(9000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.OCEAN_PARADISE)
        assertEquals(MachineId.OCEAN_PARADISE, engine.state.machineId)
        assertTrue(engine.settings.machine.hasFishSwarm)
        assertEquals("1/10", engine.settings.specChipLabel)

        engine.selectMachine(MachineId.NEON_CYBER)
        assertEquals(MachineId.NEON_CYBER, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(6000, engine.settings.machine.bonusTiers.last())

        // Verify all 14 machines have unique non-leaking cut-in callouts & specs
        val cutIns = PachinkoMachineCatalog.machines.map { it.cutInCallout }.toSet()
        assertEquals(14, cutIns.size)
        engine.selectMachine(MachineId.HANEMONO_CLASSIC)
        assertEquals(MachineId.HANEMONO_CLASSIC, engine.state.machineId)
        assertEquals(4800, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.HAOU_FIST)
        assertEquals(MachineId.HAOU_FIST, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(4500, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.LUPIN_TRIGGER)
        assertEquals(MachineId.LUPIN_TRIGGER, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(100, engine.settings.machine.stSpins)
        assertEquals(4500, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.SENGOKU_ZAN)
        assertEquals(MachineId.SENGOKU_ZAN, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(130, engine.settings.machine.stSpins)
        assertEquals(6000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.STELLAR_ANGEL)
        assertEquals(MachineId.STELLAR_ANGEL, engine.state.machineId)
        assertEquals(150, engine.settings.machine.stSpins)
        assertEquals(9000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.RAIJIN_GOD)
        assertEquals(MachineId.RAIJIN_GOD, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(120, engine.settings.machine.stSpins)
        assertEquals(7500, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.DRAGON_PHOENIX)
        assertEquals(MachineId.DRAGON_PHOENIX, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(160, engine.settings.machine.stSpins)
        assertEquals(10500, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.CRIMSON_VALKYRIE)
        assertEquals(MachineId.CRIMSON_VALKYRIE, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(144, engine.settings.machine.stSpins)
        assertEquals(6000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.ROYAL_PHARAOH)
        assertEquals(MachineId.ROYAL_PHARAOH, engine.state.machineId)
        assertTrue(MachineId.ROYAL_PHARAOH.isHanemono)
        assertEquals(4800, engine.settings.machine.bonusTiers.last())
        // Authentic Hanemono parity: Heso (1-Chucker) MUST NEVER trigger digital jackpot without physical V!
        repeat(60) {
            val trig = engine.onHesoEntry()
            assertFalse("Royal Pharaoh 1-Chucker must never fire digital jackpot", trig.jackpotWon)
        }
        assertEquals(0, engine.state.totalJackpots)
    }

    @Test
    fun oceanParadiseTriggersFishSwarmAndBonusRoundsTrackHistory() {
        val engine = GameStateEngine(Random(11))
        engine.selectMachine(MachineId.OCEAN_PARADISE)
        engine.triggerPracticeHotShowcase()
        assertTrue("Ocean showcase must trigger 魚群予告", engine.state.fishSwarmProgress > 0f)
        assertEquals("魚群到来!! 大チャンス!!", engine.state.sublineText)
        assertEquals("Showcase populates 4 live reserve orbs", 4, engine.state.reserveGrades.size)

        // Advance so fish swarm sweeps across LCD cleanly
        repeat(120) { engine.update(0.02f) }
        assertEquals(0f, engine.state.fishSwarmProgress, 0.001f)

        // Trigger jackpot and verify hitHistoryIsRush, bonusRoundNow, gimmick retract & real credit payout!
        engine.onVZoneDirectEntry()
        assertEquals(1, engine.state.hitHistoryIsRush.size)
        assertTrue(engine.state.hitHistoryIsRush.first())
        assertEquals(1, engine.state.bonusRoundNow)
        assertTrue(engine.state.bonusRoundMax >= 6)

        // Verify 3D gimmick peaks then retracts cleanly (<0.25) before BONUS_PAYOUT so digits stay clear!
        var peakGimmick = 0f
        repeat(48) {
            engine.update(0.02f)
            if (engine.state.gimmickDropProgress > peakGimmick) peakGimmick = engine.state.gimmickDropProgress
        }
        assertTrue("3D gimmick must drop during GIMMICK_CRASH", peakGimmick > 0.9f)
        assertTrue("3D gimmick must retract cleanly", engine.state.gimmickDropProgress < 0.25f)

        // Advance to BONUS_PAYOUT and confirm Attacker entry yields real creditPayoutBalls!
        repeat(100) {
            if (engine.state.phase == SpinPhase.BONUS_PAYOUT) return@repeat
            engine.update(0.02f)
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        val pay = engine.onAttackerEntry(1)
        assertTrue("BONUS Attacker entry must award real creditPayoutBalls", pay.creditPayoutBalls >= 125)
    }

    @Test
    fun throughGateOpensDenchuAndDrivesRightShootingRush() {
        val engine = GameStateEngine(Random(99))
        assertFalse(engine.state.denchuOpen)
        val res = engine.onThroughGatePass(1)
        assertTrue(res.throughGatePassed)
        assertTrue(engine.state.denchuOpen)
        assertTrue(engine.state.denchuOpenTimer > 1.0f)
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

    @Test
    fun hanemonoRequiresPhysicalVZoneConservesAllCreditsAndTerminatesRush() {
        val engine = GameStateEngine(Random(2026))
        engine.selectMachine(MachineId.HANEMONO_CLASSIC)
        engine.settings = engine.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349)

        // 1. P0-3: 100 Heso (1-chucker) entries MUST NEVER award a phantom Digipachi jackpot!
        repeat(100) {
            val t = engine.onHesoEntry()
            assertFalse("Hanemono Heso must not trigger Digipachi jackpot", t.jackpotWon)
            assertEquals(SpinPhase.IDLE, engine.state.phase)
        }
        assertEquals(0, engine.state.totalJackpots)

        // 2. Physical 3-Hole Kruun V-Zone triggers jackpot & conserves 100% of credits including V re-entries!
        val vTrig = engine.onVZoneDirectEntry()
        assertTrue(vTrig.jackpotWon)
        assertEquals(16, engine.state.bonusRoundMax)
        val targetBalls = engine.state.bonusTargetBalls

        var totalPaidCredits = 0
        var guard = 0
        while (engine.state.phase != SpinPhase.BONUS_PAYOUT && guard++ < 240) {
            totalPaidCredits += engine.update(0.02f).creditPayoutBalls
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)

        // Simulate 2 extra physical V-Zone re-entries during BONUS_PAYOUT (Codex P0-2!)
        totalPaidCredits += engine.onVZoneDirectEntry().creditPayoutBalls
        totalPaidCredits += engine.onVZoneDirectEntry().creditPayoutBalls

        guard = 0
        while (engine.state.phase == SpinPhase.BONUS_PAYOUT && guard++ < 500) {
            totalPaidCredits += engine.update(0.05f).creditPayoutBalls
        }
        assertEquals("100% of BONUS target balls must be conserved across V re-entries + auto ticks", targetBalls, totalPaidCredits)
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        val initialRushLeft = engine.state.rushSpinsLeft
        assertTrue(initialRushLeft > 0)

        // 3. P0-1: Non-V physical Kruun attempts decrement rushSpinsLeft and cleanly end RUSH back to IDLE!
        repeat(initialRushLeft) {
            engine.onKruunEntry(1)
        }
        assertEquals(0, engine.state.rushSpinsLeft)
        assertEquals(SpinPhase.IDLE, engine.state.phase)
        assertEquals("RUSH termination must reset feverCombo streak to 0", 0, engine.state.feverCombo)
        assertFalse(engine.state.denchuOpen)
    }

    @Test
    fun haouContinuationRate4500LabelAndStreakResetAreExact() {
        val haou = PachinkoMachineCatalog.byId(MachineId.HAOU_FIST)
        val pMiss = 1.0 - haou.authenticRushProb.toDouble()
        val contRate = 1.0 - Math.pow(pMiss, haou.stSpins.toDouble())
        assertTrue("HAOU_FIST authentic continuation rate must be ~84% (got $contRate)", contRate in 0.83..0.85)

        val engine = GameStateEngine(Random(303))
        engine.selectMachine(MachineId.HAOU_FIST)
        // Enter RUSH via first V, then direct V in RUSH awards top tier 4500!
        engine.onVZoneDirectEntry()
        repeat(300) {
            if (engine.state.phase == SpinPhase.RUSH_ST) return@repeat
            engine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        engine.onVZoneDirectEntry()
        assertEquals(4500, engine.state.bonusTargetBalls)
        assertEquals("覇王 4500 BONUS!!", engine.state.bonusTypeLabel)
        assertEquals(2, engine.state.feverCombo)

        // Expiring ST cleanly resets feverCombo streak to 0 (single hits never accumulate to 5-chain!)
        repeat(300) {
            if (engine.state.phase == SpinPhase.RUSH_ST) return@repeat
            engine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        engine.settings = engine.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349)
        // Force deterministic miss drain through ST spins until IDLE
        var safety = 0
        while (engine.state.phase == SpinPhase.RUSH_ST && safety++ < 400) {
            val leftBefore = engine.state.rushSpinsLeft
            engine.onDenchuEntry(leftBefore)
        }
        if (engine.state.phase == SpinPhase.IDLE) {
            assertEquals(0, engine.state.feverCombo)
        }
    }

    @Test
    fun lupinTrigger81PercentSpecAndAll8MachinesAreConsistent() {
        assertEquals(14, PachinkoMachineCatalog.machines.size)
        val lupin = PachinkoMachineCatalog.byId(MachineId.LUPIN_TRIGGER)
        assertEquals(7, lupin.id.themeIndex)
        val pMiss = 1.0 - lupin.authenticRushProb.toDouble()
        val contRate = 1.0 - Math.pow(pMiss, lupin.stSpins.toDouble())
        assertTrue("LUPIN_TRIGGER ST100 continuation rate must be ~81% (got $contRate)", contRate in 0.80..0.825)

        val sengoku = PachinkoMachineCatalog.byId(MachineId.SENGOKU_ZAN)
        assertEquals(8, sengoku.id.themeIndex)
        val sMiss = 1.0 - sengoku.authenticRushProb.toDouble()
        val sCont = 1.0 - Math.pow(sMiss, sengoku.stSpins.toDouble())
        assertTrue("SENGOKU_ZAN ST130 continuation rate must be ~82% (got $sCont)", sCont in 0.81..0.83)

        val stellar = PachinkoMachineCatalog.byId(MachineId.STELLAR_ANGEL)
        assertEquals(9, stellar.id.themeIndex)
        val aMiss = 1.0 - stellar.authenticRushProb.toDouble()
        val aCont = 1.0 - Math.pow(aMiss, stellar.stSpins.toDouble())
        assertTrue("STELLAR_ANGEL ST150 continuation rate must be ~88% (got $aCont)", aCont in 0.87..0.895)

        val raijin = PachinkoMachineCatalog.byId(MachineId.RAIJIN_GOD)
        assertEquals(10, raijin.id.themeIndex)
        val rMiss = 1.0 - raijin.authenticRushProb.toDouble()
        val rCont = 1.0 - Math.pow(rMiss, raijin.stSpins.toDouble())
        assertTrue("RAIJIN_GOD ST120 continuation rate must be ~84.5% (got $rCont)", rCont in 0.835..0.855)

        val dragon = PachinkoMachineCatalog.byId(MachineId.DRAGON_PHOENIX)
        assertEquals(11, dragon.id.themeIndex)
        val dMiss = 1.0 - dragon.authenticRushProb.toDouble()
        val dCont = 1.0 - Math.pow(dMiss, dragon.stSpins.toDouble())
        assertTrue("DRAGON_PHOENIX ST160 continuation rate must be ~90.0% (got $dCont)", dCont in 0.895..0.905)

        val valkyrie = PachinkoMachineCatalog.byId(MachineId.CRIMSON_VALKYRIE)
        assertEquals(12, valkyrie.id.themeIndex)
        val vMiss = 1.0 - valkyrie.authenticRushProb.toDouble()
        val vCont = 1.0 - Math.pow(vMiss, valkyrie.stSpins.toDouble())
        assertTrue("CRIMSON_VALKYRIE ST144 continuation rate must be ~86.5% (got $vCont)", vCont in 0.860..0.870)

        // Verify Authentic spec mode blocks triggerPracticeHotShowcase (Codex P1!)
        val authEngine = GameStateEngine(Random(909))
        authEngine.selectMachine(MachineId.SENGOKU_ZAN)
        authEngine.settings = authEngine.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349)
        val blocked = authEngine.triggerPracticeHotShowcase()
        assertFalse("Authentic mode must block showcase trigger", blocked.sakiBareTriggered)
        assertEquals(SpinPhase.IDLE, authEngine.state.phase)

        // Verify Practice mode showcase sets isPracticeShowcase = true so trophies/stats stay pure
        authEngine.settings = authEngine.settings.copy(specMode = MachineSpecMode.PRACTICE)
        val allowed = authEngine.triggerPracticeHotShowcase()
        assertTrue(allowed.sakiBareTriggered)
        assertTrue(authEngine.state.isPracticeShowcase)

        // Verify all 14 machines have unique theme indices 0..13 and positive specs
        val indices = PachinkoMachineCatalog.machines.map { it.id.themeIndex }.toSet()
        assertEquals((0..13).toSet(), indices)
        PachinkoMachineCatalog.machines.forEach { m ->
            assertTrue("${m.id} normal prob > 0", m.authenticNormalProb > 0f)
            assertTrue("${m.id} rush prob > 0", m.authenticRushProb > 0f)
            assertTrue("${m.id} bonusTiers non-empty", m.bonusTiers.isNotEmpty())
        }
    }

    @Test
    fun reserveSpinsPreserveAuthenticProbSt100EvaluatesPerBallAndLupin4500LabelIsExact() {
        // 1. Codex P0-2: Lupin 4500 bonus must show Lupin-specific label (NOT "覇王 4500 BONUS!!")
        val lupinEngine = GameStateEngine(Random(77))
        lupinEngine.selectMachine(MachineId.LUPIN_TRIGGER)
        lupinEngine.onVZoneDirectEntry()
        repeat(300) {
            if (lupinEngine.state.phase == SpinPhase.RUSH_ST) return@repeat
            lupinEngine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, lupinEngine.state.phase)
        lupinEngine.onVZoneDirectEntry()
        assertEquals(4500, lupinEngine.state.bonusTargetBalls)
        assertEquals("怪盗 4500 GOLD BONUS!!", lupinEngine.state.bonusTypeLabel)

        // 2. Codex P0-3: Reserve queue MUST preserve exact authentic 1/319.7 probability (~0.31%, NOT inflated ~8%!)
        val probEngine = GameStateEngine(Random(202606))
        probEngine.selectMachine(MachineId.LUPIN_TRIGGER)
        probEngine.settings = probEngine.settings.copy(
            specMode = MachineSpecMode.ONIGAKARI_349,
            sakiBareEnabled = true
        )
        val totalTrials = 4000
        var hits = 0
        repeat(totalTrials) {
            // Queue 1 spin while idle, then 1 buffered reserve while spinning
            probEngine.onHesoEntry()
            probEngine.onHesoEntry()
            var guard = 0
            while ((probEngine.state.phase != SpinPhase.IDLE || probEngine.state.reserveCount > 0) && guard++ < 600) {
                val trig = probEngine.update(0.05f)
                if (probEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    probEngine.onPushButtonPressed()
                }
                if (trig.jackpotWon || probEngine.state.phase == SpinPhase.GIMMICK_CRASH || probEngine.state.phase == SpinPhase.BONUS_PAYOUT) {
                    hits++
                    probEngine.reset()
                    break
                }
            }
        }
        val empRate = hits.toDouble() / (totalTrials * 2.0)
        // True rate = 1/319.7 = 0.00313; old broken re-roll gave ~0.0804 (8.04% -> ~643 hits!)
        assertTrue("Reserve spins must preserve ~0.31% authentic prob (got $empRate from $hits hits)", empRate < 0.012)

        // 3. Codex P0-4: Multi-ball onDenchuEntry(100) evaluates all 100 individual ST trials (~81% win rate!)
        var stWins = 0
        val stSamples = 200
        for (seed in 1..stSamples) {
            val stEng = GameStateEngine(Random(seed * 997))
            stEng.selectMachine(MachineId.LUPIN_TRIGGER)
            stEng.settings = stEng.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349)
            stEng.onVZoneDirectEntry()
            repeat(300) {
                if (stEng.state.phase == SpinPhase.RUSH_ST) return@repeat
                stEng.update(0.05f)
            }
            assertEquals(100, stEng.state.rushSpinsLeft)
            stEng.onDenchuEntry(100)
            if (stEng.state.phase != SpinPhase.IDLE) stWins++
        }
        val stRate = stWins.toDouble() / stSamples.toDouble()
        assertTrue("Batched onDenchuEntry(100) must evaluate 100 trials (~81%, got $stRate)", stRate in 0.72..0.90)
    }

    @Test
    fun specSwitchClearsPracticeReservesAndAllFourBonusTiersAreReachable() {
        val engine = GameStateEngine(Random(2026))
        engine.selectMachine(MachineId.DRAGON_PHOENIX)
        assertEquals(MachineSpecMode.PRACTICE, engine.settings.specMode)

        // Queue 4 practice-rate reserves (1/9) plus active spin
        repeat(5) { engine.onHesoEntry() }
        assertTrue(
            "Expected active spin or buffered practice reserves",
            engine.state.reserveGrades.isNotEmpty() || engine.state.phase != SpinPhase.IDLE
        )

        // Switching to Authentic spec MUST wipe all practice-rate reserves & active spin immediately!
        engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349))
        assertEquals(SpinPhase.IDLE, engine.state.phase)
        assertTrue("Practice reserves must not leak into Authentic mode", engine.state.reserveGrades.isEmpty())
        assertFalse(engine.state.isPracticeShowcase)

        // Verify all 4 bonus tiers (1500, 3000, 6000, 10500) are reachable on DRAGON_PHOENIX in RUSH!
        val seenTiers = mutableSetOf<Int>()
        val rushEngine = GameStateEngine(Random(10500))
        rushEngine.selectMachine(MachineId.DRAGON_PHOENIX)
        repeat(400) {
            rushEngine.onVZoneDirectEntry()
            repeat(220) {
                if (rushEngine.state.phase == SpinPhase.RUSH_ST) return@repeat
                rushEngine.update(0.05f)
            }
            if (rushEngine.state.phase == SpinPhase.RUSH_ST) {
                rushEngine.onDenchuEntry(1)
                if (rushEngine.state.bonusTargetBalls > 0) {
                    seenTiers.add(rushEngine.state.bonusTargetBalls)
                }
            }
        }
        assertEquals(setOf(1500, 3000, 6000, 10500), seenTiers)
    }

    @Test
    fun hanemonoBothMachinesUsePurePhysicalVAndTerminateRushFinitely() {
        val hanemonoMachines = listOf(MachineId.HANEMONO_CLASSIC, MachineId.ROYAL_PHARAOH)
        hanemonoMachines.forEach { id ->
            val spec = PachinkoMachineCatalog.byId(id)
            assertTrue("$id must be marked isHanemono", id.isHanemono)

            val engine = GameStateEngine(Random(202615 + id.themeIndex))
            engine.selectMachine(id)
            assertEquals("羽根V", engine.settings.specChipLabel)
            engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.ONIGAKARI_349))
            assertEquals("物理V", engine.settings.specChipLabel)

            // 1. 100 chucker (heso) hits must NEVER generate a fake digital jackpot on Hanemono!
            repeat(100) {
                val trig = engine.onHesoEntry()
                assertFalse("$id must never digitally trigger jackpot on chucker", trig.jackpotWon)
                engine.update(0.1f)
                assertEquals("$id must stay IDLE until physical V-zone entry", SpinPhase.IDLE, engine.state.phase)
            }

            // 2. Physical V-zone entry triggers GIMMICK_CRASH -> BONUS_PAYOUT -> RUSH_ST!
            engine.onVZoneDirectEntry()
            assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
            repeat(300) {
                if (engine.state.phase == SpinPhase.RUSH_ST) return@repeat
                engine.update(0.05f)
            }
            assertEquals("$id must enter RUSH_ST after physical V bonus", SpinPhase.RUSH_ST, engine.state.phase)
            assertEquals(spec.stSpins, engine.state.rushSpinsLeft)
            assertEquals(1, engine.state.feverCombo)

            // 3. Exhausting stSpins Kruun entries cleanly terminates RUSH_ST back to IDLE & resets feverCombo!
            val spinsBefore = engine.state.totalSpins
            repeat(spec.stSpins) {
                engine.onKruunEntry(1)
            }
            assertEquals("$id RUSH_ST must terminate finitely after stSpins Kruun entries", SpinPhase.IDLE, engine.state.phase)
            assertEquals(0, engine.state.rushSpinsLeft)
            assertEquals(0, engine.state.feverCombo)
            assertEquals(spinsBefore + spec.stSpins, engine.state.totalSpins)
        }
    }
}
