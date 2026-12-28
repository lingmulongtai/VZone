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

        // Advance through GIMMICK_CRASH (2.35s) + BONUS_UPGRADE roulette (2 * 1.15s) -> BONUS_PAYOUT
        var advanceGuard = 0
        while (engine.state.phase != SpinPhase.BONUS_PAYOUT && advanceGuard++ < 320) {
            engine.update(0.02f)
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        assertTrue(engine.state.attackerOpen)
        assertFalse("Denchu must stay CLOSED during BONUS_PAYOUT", engine.state.denchuOpen)

        // Feeding Right Attacker advances 10C rounds accurately and completes BONUS -> RUSH_ST
        var guard = 0
        var totalPaid = 0
        while (engine.state.phase == SpinPhase.BONUS_PAYOUT && guard++ < 120) {
            totalPaid += engine.onAttackerEntry(1).creditPayoutBalls
        }
        assertEquals(3000, totalPaid)
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertEquals(GameStateEngine.RUSH_ST_SPINS, engine.state.rushSpinsLeft)
        assertTrue(engine.state.denchuOpen)
        assertFalse(engine.state.attackerOpen)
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
        engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.PRACTICE))
        val start = engine.triggerPracticeHotShowcase()
        assertTrue(start.sakiBareTriggered)
        assertEquals(SpinPhase.PSEUDO_3, engine.state.phase)

        var sawPush = false
        var sawBlackout = false
        var sawUpgrade = false
        for (step in 0 until 950) {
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
        assertEquals(22, MachineId.entries.size)
        assertEquals(22, PachinkoMachineCatalog.machines.size)

        engine.selectMachine(MachineId.EVA_IMPACT)
        assertEquals(MachineId.EVA_IMPACT, engine.state.machineId)
        assertEquals(163, engine.settings.machine.stSpins)
        assertEquals("実機", engine.settings.specChipLabel)
        engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.PRACTICE))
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

        // Verify all 22 machines have unique non-leaking cut-in callouts & specs
        val cutIns = PachinkoMachineCatalog.machines.map { it.cutInCallout }.toSet()
        assertEquals(22, cutIns.size)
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

        engine.selectMachine(MachineId.PRISM_AURORA)
        assertEquals(MachineId.PRISM_AURORA, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(136, engine.settings.machine.stSpins)
        assertEquals(12000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.ABYSSAL_TIDE)
        assertEquals(MachineId.ABYSSAL_TIDE, engine.state.machineId)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(125, engine.settings.machine.stSpins)
        assertEquals(9000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.SOLAR_EMPEROR)
        assertEquals(MachineId.SOLAR_EMPEROR, engine.state.machineId)
        assertFalse(engine.settings.machine.prefersMashPush)
        assertEquals(155, engine.settings.machine.stSpins)
        assertEquals(12000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.CYBER_KRUUN)
        assertEquals(MachineId.CYBER_KRUUN, engine.state.machineId)
        assertTrue(MachineId.CYBER_KRUUN.isHanemono)
        assertEquals(32, engine.settings.machine.stSpins)
        assertEquals(4800, engine.settings.machine.bonusTiers.last())
        repeat(60) {
            val trig = engine.onHesoEntry()
            assertFalse("Cyber Kruun 1-Chucker must never fire digital jackpot", trig.jackpotWon)
        }
        assertEquals(0, engine.state.totalJackpots)

        engine.selectMachine(MachineId.COSMIC_LEVIATHAN)
        assertEquals(MachineId.COSMIC_LEVIATHAN, engine.state.machineId)
        assertFalse(MachineId.COSMIC_LEVIATHAN.isHanemono)
        assertFalse(engine.settings.machine.prefersMashPush)
        assertEquals(180, engine.settings.machine.stSpins)
        assertEquals(12000, engine.settings.machine.bonusTiers.last())

        engine.selectMachine(MachineId.MIDNIGHT_JAZZ_CASINO)
        assertEquals(MachineId.MIDNIGHT_JAZZ_CASINO, engine.state.machineId)
        assertFalse(MachineId.MIDNIGHT_JAZZ_CASINO.isHanemono)
        assertTrue(engine.settings.machine.prefersMashPush)
        assertEquals(100, engine.settings.machine.stSpins)
        assertEquals(6000, engine.settings.machine.bonusTiers.last())
    }

    @Test
    fun oceanParadiseTriggersFishSwarmAndBonusRoundsTrackHistory() {
        val engine = GameStateEngine(Random(11))
        engine.updateSettings(engine.settings.copy(machineId = MachineId.OCEAN_PARADISE, specMode = MachineSpecMode.PRACTICE))
        engine.triggerPracticeHotShowcase()
        assertTrue("Ocean showcase must trigger 輝魚群", engine.state.fishSwarmProgress > 0f)
        assertEquals("輝魚群到来!! 大チャンス!!", engine.state.sublineText)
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
        repeat(114) {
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
        assertEquals("BONUS Attacker entry awards real 15-ball payout per ball on 1500/10R", 15, pay.creditPayoutBalls)
        assertEquals(1, engine.state.attackerBallCountInRound)
    }

    @Test
    fun throughGateDeniesDenchuInNormalPlayAndOpensInRush() {
        val engine = GameStateEngine(Random(99))
        assertFalse(engine.state.denchuOpen)

        // Normal play (IDLE): Through-Gate MUST NOT open Denchu and MUST trigger Left-Shoot warning!
        val normalRes = engine.onThroughGatePass(1)
        assertTrue(normalRes.throughGatePassed)
        assertTrue(normalRes.leftShootWarningTriggered)
        assertFalse(engine.state.denchuOpen)
        assertTrue(engine.state.leftShootWarningActive)

        // Enter RUSH_ST -> Through-Gate refreshes open Denchu without warning!
        engine.onVZoneDirectEntry()
        repeat(420) {
            if (engine.state.phase == SpinPhase.RUSH_ST) return@repeat
            engine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertFalse(engine.state.leftShootWarningActive)
        val rushRes = engine.onThroughGatePass(1)
        assertTrue(rushRes.throughGatePassed)
        assertFalse(rushRes.leftShootWarningTriggered)
        assertTrue(engine.state.denchuOpen)
        assertTrue(engine.state.denchuOpenTimer >= 4.5f)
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
        while (engine.state.phase != SpinPhase.BONUS_PAYOUT && guard++ < 320) {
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
        repeat(420) {
            if (engine.state.phase == SpinPhase.RUSH_ST) return@repeat
            engine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        engine.onVZoneDirectEntry()
        assertEquals(4500, engine.state.bonusTargetBalls)
        assertEquals("覇王 4500 BONUS!!", engine.state.bonusTypeLabel)
        assertEquals(2, engine.state.feverCombo)

        // Expiring ST cleanly resets feverCombo streak to 0 (single hits never accumulate to 5-chain!)
        repeat(420) {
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
    fun phantomTrigger81PercentSpecAndAll16MachinesAreConsistent() {
        assertEquals(22, MachineId.entries.size)
        assertEquals(22, PachinkoMachineCatalog.machines.size)
        val phantom = PachinkoMachineCatalog.byId(MachineId.LUPIN_TRIGGER)
        assertEquals(7, phantom.id.themeIndex)
        val pMiss = 1.0 - phantom.authenticRushProb.toDouble()
        val contRate = 1.0 - Math.pow(pMiss, phantom.stSpins.toDouble())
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

        val prism = PachinkoMachineCatalog.byId(MachineId.PRISM_AURORA)
        assertEquals(14, prism.id.themeIndex)
        assertFalse(prism.id.isHanemono)
        assertEquals(1f / 319.7f, prism.authenticNormalProb, 1e-6f)
        val pPrismMiss = 1.0 - prism.authenticRushProb.toDouble()
        val pPrismCont = 1.0 - Math.pow(pPrismMiss, prism.stSpins.toDouble())
        assertTrue("PRISM_AURORA ST136 continuation rate must be ~87.0% (got $pPrismCont)", pPrismCont in 0.865..0.875)

        val abyssal = PachinkoMachineCatalog.byId(MachineId.ABYSSAL_TIDE)
        assertEquals(15, abyssal.id.themeIndex)
        assertFalse(abyssal.id.isHanemono)
        assertEquals(1f / 399.9f, abyssal.authenticNormalProb, 1e-6f)
        val pAbyssalMiss = 1.0 - abyssal.authenticRushProb.toDouble()
        val pAbyssalCont = 1.0 - Math.pow(pAbyssalMiss, abyssal.stSpins.toDouble())
        assertTrue("ABYSSAL_TIDE ST125 continuation rate must be ~85.0% (got $pAbyssalCont)", pAbyssalCont in 0.845..0.855)

        val solar = PachinkoMachineCatalog.byId(MachineId.SOLAR_EMPEROR)
        assertEquals(16, solar.id.themeIndex)
        assertFalse(solar.id.isHanemono)
        assertEquals(1f / 319.7f, solar.authenticNormalProb, 1e-6f)
        assertEquals(155, solar.stSpins)
        assertEquals(0.70f, solar.rushEntryRate, 1e-6f)
        assertTrue(
            "SOLAR_EMPEROR ST155 continuation rate must be ~89.0% ± 0.5% (got ${solar.authenticContinuationRate})",
            solar.authenticContinuationRate in 0.885f..0.895f
        )

        val cyber = PachinkoMachineCatalog.byId(MachineId.CYBER_KRUUN)
        assertEquals(17, cyber.id.themeIndex)
        assertTrue(cyber.id.isHanemono)
        assertEquals(1f / 22.0f, cyber.authenticNormalProb, 1e-6f)
        assertEquals(32, cyber.stSpins)
        assertEquals(0.84f, cyber.rushEntryRate, 1e-6f)

        val cosmic = PachinkoMachineCatalog.byId(MachineId.COSMIC_LEVIATHAN)
        assertEquals(18, cosmic.id.themeIndex)
        assertFalse(cosmic.id.isHanemono)
        assertEquals(1f / 349.9f, cosmic.authenticNormalProb, 1e-6f)
        assertEquals(180, cosmic.stSpins)
        assertEquals(0.65f, cosmic.rushEntryRate, 1e-6f)
        assertEquals(listOf(1500, 3000, 6000, 12000), cosmic.bonusTiers)
        assertTrue(
            "COSMIC_LEVIATHAN ST180 continuation rate must be ~91.1% ± 0.4% (got ${cosmic.authenticContinuationRate})",
            cosmic.authenticContinuationRate in 0.908f..0.915f
        )

        val casino = PachinkoMachineCatalog.byId(MachineId.MIDNIGHT_JAZZ_CASINO)
        assertEquals(19, casino.id.themeIndex)
        assertFalse(casino.id.isHanemono)
        assertEquals(1f / 99.9f, casino.authenticNormalProb, 1e-6f)
        assertEquals(100, casino.stSpins)
        assertEquals(0.72f, casino.rushEntryRate, 1e-6f)
        assertEquals(listOf(1000, 1500, 3000, 6000), casino.bonusTiers)
        assertTrue(
            "MIDNIGHT_JAZZ_CASINO ST100 continuation rate must be ~82.0% ± 0.5% (got ${casino.authenticContinuationRate})",
            casino.authenticContinuationRate in 0.815f..0.825f
        )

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

        // Verify all 22 machines have unique theme indices 0..21 and positive specs
        val indices = PachinkoMachineCatalog.machines.map { it.id.themeIndex }.toSet()
        assertEquals((0..21).toSet(), indices)
        PachinkoMachineCatalog.machines.forEach { m ->
            assertTrue("${m.id} normal prob > 0", m.authenticNormalProb > 0f)
            assertTrue("${m.id} rush prob > 0", m.authenticRushProb > 0f)
            assertTrue("${m.id} bonusTiers non-empty", m.bonusTiers.isNotEmpty())
        }
    }

    @Test
    fun reserveSpinsPreserveAuthenticProbSt100EvaluatesPerBallAndPhantom4500LabelIsExact() {
        // 1. P0-2: Phantom Trigger 4500 bonus must show Phantom-specific label (NOT "覇王 4500 BONUS!!")
        val phantomEngine = GameStateEngine(Random(77))
        phantomEngine.selectMachine(MachineId.LUPIN_TRIGGER)
        phantomEngine.onVZoneDirectEntry()
        repeat(420) {
            if (phantomEngine.state.phase == SpinPhase.RUSH_ST) return@repeat
            phantomEngine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, phantomEngine.state.phase)
        phantomEngine.onVZoneDirectEntry()
        assertEquals(4500, phantomEngine.state.bonusTargetBalls)
        assertEquals("怪盗 4500 GOLD BONUS!!", phantomEngine.state.bonusTypeLabel)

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
            while ((probEngine.state.phase != SpinPhase.IDLE || probEngine.state.reserveCount > 0) && guard++ < 900) {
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
            repeat(420) {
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
        assertEquals(MachineSpecMode.ONIGAKARI_349, engine.settings.specMode)

        // Switch to PRACTICE mode and queue 4 practice-rate reserves (1/9) plus active spin
        engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.PRACTICE))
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
        rushEngine.updateSettings(
            rushEngine.settings.copy(machineId = MachineId.DRAGON_PHOENIX, specMode = MachineSpecMode.PRACTICE)
        )
        repeat(400) {
            rushEngine.onVZoneDirectEntry()
            repeat(450) {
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
        val hanemonoMachines = listOf(MachineId.HANEMONO_CLASSIC, MachineId.ROYAL_PHARAOH, MachineId.CYBER_KRUUN)
        hanemonoMachines.forEach { id ->
            val spec = PachinkoMachineCatalog.byId(id)
            assertTrue("$id must be marked isHanemono", id.isHanemono)

            val engine = GameStateEngine(Random(202615 + id.themeIndex))
            engine.selectMachine(id)
            assertEquals("物理V", engine.settings.specChipLabel)
            engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.PRACTICE))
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
            repeat(420) {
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

    @Test
    fun defaultSpecIsAuthenticAndAllDigipachiContinuationRatesMatchRealMachines() {
        val defaults = GameCustomSettings()
        assertEquals(MachineSpecMode.ONIGAKARI_349, defaults.specMode)
        assertEquals("実機", defaults.specChipLabel)

        val engine = GameStateEngine(Random(202607))
        assertEquals(MachineSpecMode.ONIGAKARI_349, engine.settings.specMode)
        assertEquals(1f / 349.9f, engine.settings.normalWinProb, 1e-6f)

        // All 17 Digipachi machines must have mathematically authentic ST continuation rates (74%..92%, never 98%+)
        PachinkoMachineCatalog.machines.filterNot { it.id.isHanemono }.forEach { m ->
            val rate = m.authenticContinuationRate
            assertTrue(
                "${m.id} authentic continuation rate must be 0.74..0.92 (got $rate)",
                rate in 0.74f..0.92f
            )
        }
    }

    @Test
    fun prismAuroraAndAbyssalTideBonusAndUpgradeLabelsAreExact() {
        // 1. PRISM_AURORA: Practice showcase reaches 12000 top tier -> BONUS_UPGRADE labels & crash label
        val prismEngine = GameStateEngine(Random(202614))
        prismEngine.updateSettings(
            prismEngine.settings.copy(machineId = MachineId.PRISM_AURORA, specMode = MachineSpecMode.PRACTICE)
        )
        prismEngine.triggerPracticeHotShowcase()
        val seenPrismUpgradeHeadlines = mutableListOf<String>()
        for (step in 0 until 950) {
            prismEngine.update(0.02f)
            if (prismEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                repeat(6) { prismEngine.onPushButtonPressed() }
            }
            if (prismEngine.state.phase == SpinPhase.BONUS_UPGRADE &&
                prismEngine.state.headlineText !in seenPrismUpgradeHeadlines
            ) {
                seenPrismUpgradeHeadlines.add(prismEngine.state.headlineText)
            }
            if (prismEngine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, prismEngine.state.phase)
        assertEquals(12000, prismEngine.state.bonusTargetBalls)
        assertEquals("プリズム∞ 12000 AURORA BONUS!!", prismEngine.state.bonusTypeLabel)
        assertTrue(seenPrismUpgradeHeadlines.contains("プリズム∞ 昇格!! 3000!!"))
        assertTrue(seenPrismUpgradeHeadlines.contains("プリズム∞ 超昇格!! 6000!!"))
        assertTrue(seenPrismUpgradeHeadlines.contains("プリズム∞ 超昇格!! 12000!!"))

        // 2. ABYSSAL_TIDE: Practice showcase reaches 9000 top tier -> BONUS_UPGRADE labels & crash label
        val abyssalEngine = GameStateEngine(Random(202615))
        abyssalEngine.updateSettings(
            abyssalEngine.settings.copy(machineId = MachineId.ABYSSAL_TIDE, specMode = MachineSpecMode.PRACTICE)
        )
        abyssalEngine.triggerPracticeHotShowcase()
        val seenAbyssalUpgradeHeadlines = mutableListOf<String>()
        for (step in 0 until 950) {
            abyssalEngine.update(0.02f)
            if (abyssalEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                repeat(6) { abyssalEngine.onPushButtonPressed() }
            }
            if (abyssalEngine.state.phase == SpinPhase.BONUS_UPGRADE &&
                abyssalEngine.state.headlineText !in seenAbyssalUpgradeHeadlines
            ) {
                seenAbyssalUpgradeHeadlines.add(abyssalEngine.state.headlineText)
            }
            if (abyssalEngine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, abyssalEngine.state.phase)
        assertEquals(9000, abyssalEngine.state.bonusTargetBalls)
        assertEquals("深淵海皇 9000 ABYSSAL BONUS!!", abyssalEngine.state.bonusTypeLabel)
        assertTrue(seenAbyssalUpgradeHeadlines.contains("深淵海皇 昇格!! 3000!!"))
        assertTrue(seenAbyssalUpgradeHeadlines.contains("深淵海皇 昇格!! 4500!!"))
        assertTrue(seenAbyssalUpgradeHeadlines.contains("深淵海皇 超昇格!! 9000!!"))
        assertEquals("全22機種制覇", ParlorTrophy.ALL_7_MACHINES.title)
        assertEquals("全22機種すべてに着席", ParlorTrophy.ALL_7_MACHINES.desc)
    }

    @Test
    fun normalPlayRightShootWarnsWithThrottleDecaysAndClearsOnBonus() {
        val engine = GameStateEngine(Random(5150))
        assertFalse(engine.state.leftShootWarningActive)

        // 1. First right-shoot detection in IDLE fires trigger + starts 2.6s warning timer
        val first = engine.onRightShootDetectedInNormalPlay()
        assertTrue(first.leftShootWarningTriggered)
        assertTrue(engine.state.leftShootWarningActive)
        assertEquals(GameStateEngine.LEFT_SHOOT_WARNING_DURATION_SEC, engine.state.leftShootWarningTimer, 0.001f)

        // 2. Repeated detection while warning is active refreshes timer WITHOUT re-chiming!
        engine.update(0.5f)
        val second = engine.onRightShootDetectedInNormalPlay()
        assertFalse("Warning trigger must be throttled while active", second.leftShootWarningTriggered)
        assertTrue(engine.state.leftShootWarningActive)
        assertEquals(GameStateEngine.LEFT_SHOOT_WARNING_DURATION_SEC, engine.state.leftShootWarningTimer, 0.001f)

        // 3. Denchu entry during normal play also triggers warning and never opens Denchu or spins Heso
        val denchuNormal = engine.onDenchuEntry(1)
        assertFalse(denchuNormal.leftShootWarningTriggered)
        assertFalse(engine.state.denchuOpen)
        assertEquals(0, engine.state.totalSpins)

        // 4. Timer decays cleanly back to 0 and clears active flag
        repeat(30) { engine.update(0.1f) }
        assertFalse(engine.state.leftShootWarningActive)
        assertEquals(0f, engine.state.leftShootWarningTimer, 0.001f)

        // 5. After clearing, another right-shoot fires trigger again, and entering BONUS clears it immediately
        val third = engine.onRightShootDetectedInNormalPlay()
        assertTrue(third.leftShootWarningTriggered)
        assertTrue(engine.state.leftShootWarningActive)

        engine.onVZoneDirectEntry()
        assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
        assertFalse("Entering GIMMICK_CRASH must immediately clear left-shoot warning", engine.state.leftShootWarningActive)
        assertFalse(engine.onRightShootDetectedInNormalPlay().leftShootWarningTriggered)

        // 6. Hanemono machines never trigger Digipachi left-shoot warnings
        engine.selectMachine(MachineId.HANEMONO_CLASSIC)
        val hanemonoWarn = engine.onRightShootDetectedInNormalPlay()
        assertFalse(hanemonoWarn.leftShootWarningTriggered)
        assertFalse(engine.state.leftShootWarningActive)
    }

    @Test
    fun bonusPayoutKeepsDenchuClosedAttackerOpenAndAdvances10CountRounds() {
        val engine = GameStateEngine(Random(777))
        engine.onVZoneDirectEntry()
        repeat(320) {
            if (engine.state.phase == SpinPhase.BONUS_PAYOUT) return@repeat
            engine.update(0.02f)
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
        assertEquals(3000, engine.state.bonusTargetBalls)
        assertEquals(10, engine.state.bonusRoundMax)
        assertFalse("Denchu must be closed during BONUS_PAYOUT", engine.state.denchuOpen)
        assertTrue("Attacker must be open during BONUS_PAYOUT", engine.state.attackerOpen)

        // Passing Through-Gate during BONUS_PAYOUT must NOT open Denchu or trigger left-shoot warning
        val gate = engine.onThroughGatePass(2)
        assertTrue(gate.throughGatePassed)
        assertFalse(gate.leftShootWarningTriggered)
        assertFalse("Through-Gate must NOT open Denchu during BONUS_PAYOUT", engine.state.denchuOpen)
        assertTrue(engine.state.attackerOpen)

        // Feed 9 balls into Attacker -> Round 1 at 9/10C, 30 balls per entry on 3000/10R
        var paidSum = 0
        repeat(9) { idx ->
            val trig = engine.onAttackerEntry(1)
            paidSum += trig.creditPayoutBalls
            assertEquals(30, trig.creditPayoutBalls)
            assertEquals(1, engine.state.bonusRoundNow)
            assertEquals(idx + 1, engine.state.attackerBallCountInRound)
        }
        assertEquals(270, paidSum)

        // 10th ball completes Round 1 -> advances cleanly to Round 2 (0/10C)
        val tenth = engine.onAttackerEntry(1)
        paidSum += tenth.creditPayoutBalls
        assertEquals(30, tenth.creditPayoutBalls)
        assertEquals(2, engine.state.bonusRoundNow)
        assertEquals(0, engine.state.attackerBallCountInRound)
        assertEquals(300, engine.state.bonusPaidBalls)

        // Remaining 90 balls complete all 10 rounds with exact 3000 conservation -> enters RUSH_ST!
        repeat(90) {
            paidSum += engine.onAttackerEntry(1).creditPayoutBalls
        }
        assertEquals(3000, paidSum)
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertTrue("RUSH_ST opens Denchu", engine.state.denchuOpen)
        assertFalse("RUSH_ST closes Attacker", engine.state.attackerOpen)
    }

    @Test
    fun reserveSpeedupShortensNormalMissSpinsWhenThreeOrMoreReservesQueued() {
        // Measure normal-miss spin duration with 0 reserves vs 4 reserves in Authentic mode
        val slowEngine = GameStateEngine(Random(9001))
        slowEngine.updateSettings(slowEngine.settings.copy(sakiBareEnabled = false))
        // Pick a deterministic seed spin that is a plain normal miss
        var slowElapsed = 0f
        slowEngine.onHesoEntry()
        assertEquals(SpinPhase.SPINNING, slowEngine.state.phase)
        while (slowEngine.state.phase == SpinPhase.SPINNING && slowElapsed < 2.2f) {
            slowEngine.update(0.02f)
            slowElapsed += 0.02f
        }
        assertTrue("0-reserve normal spin must run full ~1.45s (got $slowElapsed)", slowElapsed >= 1.40f)

        val fastEngine = GameStateEngine(Random(9001))
        fastEngine.updateSettings(fastEngine.settings.copy(sakiBareEnabled = false))
        // Queue 1 active spin + 4 full reserves (保4)
        repeat(5) { fastEngine.onHesoEntry() }
        assertEquals(GameStateEngine.MAX_RESERVES, fastEngine.state.reserveCount)

        // Complete the first spin (which drains to IDLE then pops reserve #1 with reservesAtStart = 4)
        var guard = 0
        while (fastEngine.state.reserveCount == GameStateEngine.MAX_RESERVES && guard++ < 400) {
            fastEngine.update(0.02f)
            if (fastEngine.state.phase == SpinPhase.PUSH_CLIMAX) fastEngine.onPushButtonPressed()
        }
        assertEquals(3, fastEngine.state.reserveCount)
        assertEquals(SpinPhase.SPINNING, fastEngine.state.phase)

        var fastElapsed = 0f
        while (fastEngine.state.phase == SpinPhase.SPINNING && fastElapsed < 2.0f) {
            fastEngine.update(0.02f)
            fastElapsed += 0.02f
        }
        assertTrue("保3/保4 normal miss must shorten dramatically (< 0.60s, got $fastElapsed)", fastElapsed < 0.60f)
        assertTrue("Shortened spin must be strictly faster than 0-reserve spin", fastElapsed < slowElapsed - 0.40f)
    }

    @Test
    fun solarEmperor12000BonusLabelAndCyberKruunHanemonoRulesAreExact() {
        val solarSpec = PachinkoMachineCatalog.byId(MachineId.SOLAR_EMPEROR)
        assertEquals("天照777", solarSpec.shortTitle)
        assertEquals(listOf(1500, 3000, 6000, 12000), solarSpec.bonusTiers)
        assertTrue(
            "SOLAR_EMPEROR authenticContinuationRate must be ~89.0% ± 0.5% (got ${solarSpec.authenticContinuationRate})",
            solarSpec.authenticContinuationRate in 0.885f..0.895f
        )

        // SOLAR_EMPEROR Practice showcase -> 12000 bonus label must be machine-specific (zero cross-machine leaks!)
        val solarEngine = GameStateEngine(Random(202616))
        solarEngine.updateSettings(
            solarEngine.settings.copy(machineId = MachineId.SOLAR_EMPEROR, specMode = MachineSpecMode.PRACTICE)
        )
        solarEngine.triggerPracticeHotShowcase()
        val seenSolarUpgradeHeadlines = mutableListOf<String>()
        for (step in 0 until 950) {
            solarEngine.update(0.02f)
            if (solarEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                repeat(6) { solarEngine.onPushButtonPressed() }
            }
            if (solarEngine.state.phase == SpinPhase.BONUS_UPGRADE &&
                solarEngine.state.headlineText !in seenSolarUpgradeHeadlines
            ) {
                seenSolarUpgradeHeadlines.add(solarEngine.state.headlineText)
            }
            if (solarEngine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, solarEngine.state.phase)
        assertEquals(12000, solarEngine.state.bonusTargetBalls)
        assertEquals("天照 12000 SOLAR BONUS!!", solarEngine.state.bonusTypeLabel)
        assertTrue(seenSolarUpgradeHeadlines.contains("天照777 昇格!! 3000!!"))
        assertTrue(seenSolarUpgradeHeadlines.contains("天照777 超昇格!! 6000!!"))
        assertTrue(seenSolarUpgradeHeadlines.contains("天照777 超昇格!! 12000!!"))

        // CYBER_KRUUN follows exact Hanemono physical-V rules and awards machine-specific 4800 label in RUSH
        val cyberEngine = GameStateEngine(Random(202617))
        cyberEngine.selectMachine(MachineId.CYBER_KRUUN)
        assertTrue(MachineId.CYBER_KRUUN.isHanemono)
        assertEquals("物理V", cyberEngine.settings.specChipLabel)
        repeat(100) {
            val trig = cyberEngine.onHesoEntry()
            assertFalse("CYBER_KRUUN chucker must never digitally win", trig.jackpotWon)
        }
        assertEquals(0, cyberEngine.state.totalJackpots)

        cyberEngine.onVZoneDirectEntry()
        repeat(420) {
            if (cyberEngine.state.phase == SpinPhase.RUSH_ST) return@repeat
            cyberEngine.update(0.05f)
        }
        assertEquals(SpinPhase.RUSH_ST, cyberEngine.state.phase)
        assertEquals(32, cyberEngine.state.rushSpinsLeft)
        cyberEngine.onVZoneDirectEntry()
        assertEquals(4800, cyberEngine.state.bonusTargetBalls)
        assertEquals("電脳16R 4800 CYBER BONUS!!", cyberEngine.state.bonusTypeLabel)
    }

    @Test
    fun sakiBareCertain100HasZeroFalsePositivesAndPreservesBaseWinRate() {
        assertEquals(SakiBareReliability.STANDARD_40, GameCustomSettings().sakiBareReliability)
        assertEquals(3, SakiBareReliability.entries.size)
        assertEquals(0.40f, SakiBareReliability.STANDARD_40.targetReliability, 1e-6f)
        assertEquals(0.90f, SakiBareReliability.HOT_90.targetReliability, 1e-6f)
        assertEquals(1.00f, SakiBareReliability.CERTAIN_100.targetReliability, 1e-6f)

        fun runSpins(
            specMode: MachineSpecMode,
            reliability: SakiBareReliability,
            trials: Int,
            seed: Int
        ): Triple<Int, Int, Int> {
            val engine = GameStateEngine(Random(seed))
            engine.updateSettings(
                engine.settings.copy(
                    machineId = MachineId.SOLAR_EMPEROR,
                    specMode = specMode,
                    sakiBareEnabled = true,
                    sakiBareReliability = reliability
                )
            )
            var totalWins = 0
            var sakiBareCount = 0
            var sakiBareWins = 0
            repeat(trials) {
                val entry = engine.onHesoEntry()
                val fired = entry.sakiBareTriggered
                if (fired) sakiBareCount++
                var won = false
                var guard = 0
                while (engine.state.phase != SpinPhase.IDLE && guard++ < 180) {
                    val trig = engine.update(0.15f)
                    if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                        val pushTrig = engine.onPushButtonPressed()
                        if (pushTrig.jackpotWon || pushTrig.blackoutTriggered || pushTrig.zenkaitenTriggered) {
                            won = true
                            break
                        }
                    }
                    if (trig.jackpotWon ||
                        engine.state.phase == SpinPhase.BLACKOUT_FREEZE ||
                        engine.state.phase == SpinPhase.ZENKAITEN_FREEZE ||
                        engine.state.phase == SpinPhase.GIMMICK_CRASH ||
                        engine.state.phase == SpinPhase.BONUS_PAYOUT
                    ) {
                        won = true
                        break
                    }
                }
                if (won) {
                    totalWins++
                    if (fired) sakiBareWins++
                    engine.reset()
                }
            }
            return Triple(totalWins, sakiBareCount, sakiBareWins)
        }

        // 1. CERTAIN_100 across 5,000 Practice spins (normalWinProb = 1/10 = 0.10): 0% false positives & invariant base win rate!
        val (practiceWins100, practiceSaki100, practiceSakiWins100) = runSpins(
            specMode = MachineSpecMode.PRACTICE,
            reliability = SakiBareReliability.CERTAIN_100,
            trials = 5000,
            seed = 2026100
        )
        val practiceFalsePositives100 = practiceSaki100 - practiceSakiWins100
        assertEquals("CERTAIN_100 must have ZERO false positives across 5,000 practice spins", 0, practiceFalsePositives100)
        assertTrue("CERTAIN_100 must fire on winning spins (~96% TP, got $practiceSaki100)", practiceSaki100 >= 380)
        val practiceWinRate100 = practiceWins100 / 5000.0
        assertTrue(
            "CERTAIN_100 base win rate must match 1/10 without inflation (got $practiceWinRate100)",
            practiceWinRate100 in 0.082..0.118
        )

        // 2. CERTAIN_100 across 5,000 Authentic spins (normalWinProb = 1/319.7 ≈ 0.00313): 0% false positives & zero inflation!
        val (authWins100, authSaki100, authSakiWins100) = runSpins(
            specMode = MachineSpecMode.ONIGAKARI_349,
            reliability = SakiBareReliability.CERTAIN_100,
            trials = 5000,
            seed = 2026319
        )
        assertEquals(
            "CERTAIN_100 must have ZERO false positives across 5,000 authentic spins",
            0,
            authSaki100 - authSakiWins100
        )
        val authWinRate = authWins100 / 5000.0
        assertTrue("Authentic base win rate must remain ~0.31% (got $authWinRate)", authWinRate < 0.010)

        // 3. STANDARD_40 and HOT_90 preserve base win rate (~10%) and match Bayesian conditional reliability!
        val (wins40, saki40, sakiWins40) = runSpins(
            specMode = MachineSpecMode.PRACTICE,
            reliability = SakiBareReliability.STANDARD_40,
            trials = 5000,
            seed = 2026040
        )
        assertTrue("STANDARD_40 base win rate invariant (got ${wins40 / 5000.0})", (wins40 / 5000.0) in 0.082..0.118)
        val rel40 = sakiWins40.toDouble() / saki40.coerceAtLeast(1)
        assertTrue("STANDARD_40 conditional reliability must be ~40% (got $rel40)", rel40 in 0.34..0.46)

        val (wins90, saki90, sakiWins90) = runSpins(
            specMode = MachineSpecMode.PRACTICE,
            reliability = SakiBareReliability.HOT_90,
            trials = 5000,
            seed = 2026090
        )
        assertTrue("HOT_90 base win rate invariant (got ${wins90 / 5000.0})", (wins90 / 5000.0) in 0.082..0.118)
        val rel90 = sakiWins90.toDouble() / saki90.coerceAtLeast(1)
        assertTrue("HOT_90 conditional reliability must be ~90% (got $rel90)", rel90 in 0.85..0.95)
    }

    @Test
    fun midSpinReserveUpgradeFiresDuringEscalationAndSetsSpExpectationStars() {
        val engine = GameStateEngine(Random(2026777))
        engine.updateSettings(
            engine.settings.copy(machineId = MachineId.SOLAR_EMPEROR, specMode = MachineSpecMode.PRACTICE)
        )
        assertEquals(0, engine.state.spExpectationStars)

        engine.triggerPracticeHotShowcase()
        assertEquals(SpinPhase.PSEUDO_3, engine.state.phase)
        assertTrue(
            "PSEUDO_3 must set spExpectationStars in 2..5 (got ${engine.state.spExpectationStars})",
            engine.state.spExpectationStars in 2..5
        )

        var sawReserveUpgrade = false
        var upgradeTierSeen = 0f
        var upgradedGradeSeen: ReserveGrade? = null
        var sawSpReachStars = 0
        var sawPushStars = 0
        var sawFlashDecayToZero = false

        for (step in 0 until 450) {
            val trig = engine.update(0.02f)
            if (trig.reserveUpgraded) {
                sawReserveUpgrade = true
                upgradeTierSeen = trig.reserveUpgradeTier
                upgradedGradeSeen = engine.state.reserveUpgradedTo
                assertEquals(1.0f, engine.state.reserveUpgradeFlash, 0.001f)
            }
            if (sawReserveUpgrade && engine.state.reserveUpgradeFlash == 0f && engine.state.reserveUpgradedTo == null) {
                sawFlashDecayToZero = true
            }
            if (engine.state.phase == SpinPhase.SP_REACH_BATTLE) {
                sawSpReachStars = engine.state.spExpectationStars
                assertTrue("SP_REACH_BATTLE stars must be 2..5", sawSpReachStars in 2..5)
            }
            if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                sawPushStars = engine.state.spExpectationStars
                assertTrue("PUSH_CLIMAX stars must be 2..5", sawPushStars in 2..5)
                repeat(6) {
                    if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                        engine.onPushButtonPressed()
                    }
                }
                break
            }
        }

        assertTrue("Mid-spin reserveUpgraded trigger must fire during showcase escalation", sawReserveUpgrade)
        assertEquals(1.0f, upgradeTierSeen, 0.001f)
        assertEquals(ReserveGrade.GOLD_ONI, upgradedGradeSeen)
        assertEquals(ReserveGrade.GOLD_ONI, engine.state.reserveGrades.first())
        assertTrue("reserveUpgradeFlash must decay cleanly to 0 over ~0.65s", sawFlashDecayToZero)
        assertTrue("SP reach stars must be in 2..5", sawSpReachStars in 2..5)
        assertTrue("PUSH climax stars must be in 2..5", sawPushStars in 2..5)
        assertTrue("PUSH resolution must leave PUSH_CLIMAX", engine.state.phase != SpinPhase.PUSH_CLIMAX)
        assertEquals("spExpectationStars must reset to 0 outside reach", 0, engine.state.spExpectationStars)

        // Also verify mid-spin reserve upgrade fires naturally on regular non-showcase winning/hot spins
        val normalEngine = GameStateEngine(Random(2026888))
        normalEngine.updateSettings(
            normalEngine.settings.copy(
                machineId = MachineId.SOLAR_EMPEROR,
                specMode = MachineSpecMode.PRACTICE,
                sakiBareEnabled = false
            )
        )
        var sawNaturalUpgrade = false
        var sawNaturalReachStars = false
        for (spin in 0 until 80) {
            normalEngine.onHesoEntry()
            var guard = 0
            while (normalEngine.state.phase != SpinPhase.IDLE && guard++ < 360) {
                val trig = normalEngine.update(0.05f)
                if (trig.reserveUpgraded) {
                    sawNaturalUpgrade = true
                    assertTrue(
                        "reserveUpgradeTier must be 0.33f / 0.67f / 1.0f (got ${trig.reserveUpgradeTier})",
                        trig.reserveUpgradeTier in setOf(0.33f, 0.67f, 1.0f)
                    )
                }
                if (normalEngine.state.phase == SpinPhase.SP_REACH_BATTLE) {
                    assertTrue(normalEngine.state.spExpectationStars in 2..5)
                    sawNaturalReachStars = true
                }
                if (normalEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    repeat(6) {
                        if (normalEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                            normalEngine.onPushButtonPressed()
                        }
                    }
                }
                if (normalEngine.state.phase == SpinPhase.GIMMICK_CRASH ||
                    normalEngine.state.phase == SpinPhase.BLACKOUT_FREEZE ||
                    normalEngine.state.phase == SpinPhase.ZENKAITEN_FREEZE
                ) {
                    assertEquals(0, normalEngine.state.spExpectationStars)
                    normalEngine.reset()
                    break
                }
            }
            if (sawNaturalUpgrade && sawNaturalReachStars) break
        }
        assertTrue("Mid-spin reserve upgrade must fire naturally during hot/winning spin escalations", sawNaturalUpgrade)
        assertTrue("Natural SP reach must set spExpectationStars in 2..5", sawNaturalReachStars)
    }

    @Test
    fun zenkaitenFreezeShowcaseBlocksAuthenticSynchronizesReelsAndTransitionsToRush() {
        val engine = GameStateEngine(Random(202620))
        engine.selectMachine(MachineId.COSMIC_LEVIATHAN)
        assertEquals(MachineSpecMode.ONIGAKARI_349, engine.settings.specMode)

        // 1. Authentic mode MUST block Practice Zenkaiten showcase cleanly!
        val blocked = engine.triggerPracticeZenkaitenShowcase()
        assertFalse("Authentic mode must block Zenkaiten showcase", blocked.zenkaitenTriggered)
        assertEquals(SpinPhase.IDLE, engine.state.phase)
        assertEquals(0f, engine.state.zenkaitenProgress, 1e-6f)

        // 2. Practice mode launches ZENKAITEN_FREEZE with isPracticeShowcase = true
        engine.updateSettings(engine.settings.copy(specMode = MachineSpecMode.PRACTICE))
        val started = engine.triggerPracticeZenkaitenShowcase()
        assertTrue("Practice mode must trigger zenkaitenTriggered", started.zenkaitenTriggered)
        assertEquals(SpinPhase.ZENKAITEN_FREEZE, engine.state.phase)
        assertTrue(engine.state.isPracticeShowcase)
        assertTrue(engine.state.isFeverActive)
        assertTrue(engine.state.isRightShootPhase)
        assertTrue(engine.state.rainbowStrobe)
        assertTrue(engine.state.vLampLit)
        assertTrue(engine.state.rightShootGuided)
        assertFalse(engine.state.pushPromptActive)
        assertFalse(engine.state.leftShootWarningActive)
        assertEquals(GameStateEngine.BGM_SILENCE_FREEZE, engine.state.bgmMode)
        assertEquals(Triple(1, 1, 1), engine.state.reelDigits)
        assertEquals(0f, engine.state.zenkaitenProgress, 1e-6f)
        assertEquals("★ プレミア全回転フリーズ ★", engine.state.headlineText)

        // Right-shoot detection / Through-Gate during ZENKAITEN_FREEZE must never warn or open Denchu
        assertFalse(engine.onRightShootDetectedInNormalPlay().leftShootWarningTriggered)
        val gateDuringFreeze = engine.onThroughGatePass(1)
        assertTrue(gateDuringFreeze.throughGatePassed)
        assertFalse(gateDuringFreeze.leftShootWarningTriggered)
        assertFalse(engine.state.denchuOpen)

        // 3. Step through 4.40s freeze: verify d1 == d2 == d3 progression, 7-7-7 lock >= 0.78f, and clean crash transition!
        val seenSyncDigits = mutableSetOf<Int>()
        var sawSevenLockBeforeCrash = false
        var prevDigit = 1
        var crashTrigger = GameLoopTriggers()
        var steps = 0
        while (engine.state.phase == SpinPhase.ZENKAITEN_FREEZE && steps++ < 280) {
            val (d1, d2, d3) = engine.state.reelDigits
            assertEquals("Zenkaiten reels d1 and d2 must stay synchronized", d1, d2)
            assertEquals("Zenkaiten reels d2 and d3 must stay synchronized", d2, d3)
            assertTrue("Zenkaiten reel digits must advance monotonically ($prevDigit -> $d1)", d1 >= prevDigit)
            prevDigit = d1
            seenSyncDigits.add(d1)
            assertTrue(engine.state.rainbowStrobe)
            assertEquals(GameStateEngine.BGM_SILENCE_FREEZE, engine.state.bgmMode)
            if (engine.state.zenkaitenProgress >= 0.78f) {
                assertEquals("Zenkaiten must lock onto 7-7-7 for progress >= 0.78", Triple(7, 7, 7), engine.state.reelDigits)
                sawSevenLockBeforeCrash = true
            }
            crashTrigger = engine.update(0.02f)
        }

        assertTrue("Must step through multiple synchronized digits (saw $seenSyncDigits)", seenSyncDigits.containsAll(listOf(1, 2, 3, 4, 5, 6, 7)))
        assertTrue("Must lock squarely on 7-7-7 before transitioning out of ZENKAITEN_FREEZE", sawSevenLockBeforeCrash)
        assertTrue("ZENKAITEN_FREEZE completion must trigger gimmickCrashed", crashTrigger.gimmickCrashed)
        assertTrue("ZENKAITEN_FREEZE completion must trigger jackpotWon", crashTrigger.jackpotWon)
        assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
        assertEquals(Triple(7, 7, 7), engine.state.reelDigits)
        assertEquals(0f, engine.state.zenkaitenProgress, 1e-6f)
        assertTrue("Practice showcase flag must remain set through crash & payout", engine.state.isPracticeShowcase)
        assertEquals(12000, engine.state.bonusTargetBalls)
        assertEquals("星海神Ω 12000 COSMIC BONUS!!", engine.state.bonusTypeLabel)

        // 4. Advance cleanly through GIMMICK_CRASH -> BONUS_UPGRADE -> BONUS_PAYOUT -> RUSH_ST!
        var sawUpgrade = false
        var sawPayout = false
        var guard = 0
        while (engine.state.phase != SpinPhase.RUSH_ST && guard++ < 600) {
            engine.update(0.05f)
            if (engine.state.phase == SpinPhase.BONUS_UPGRADE) sawUpgrade = true
            if (engine.state.phase == SpinPhase.BONUS_PAYOUT) sawPayout = true
        }
        assertTrue("Zenkaiten 12000 must run BONUS_UPGRADE", sawUpgrade)
        assertTrue("Zenkaiten 12000 must enter BONUS_PAYOUT", sawPayout)
        assertEquals(SpinPhase.RUSH_ST, engine.state.phase)
        assertEquals(180, engine.state.rushSpinsLeft)
    }

    @Test
    fun zenkaitenFreezeTriggersNaturallyOnTopTierWinsAndPreservesBaseWinProbability() {
        val trials = 3500
        val engine = GameStateEngine(Random(202691))
        engine.updateSettings(
            engine.settings.copy(
                machineId = MachineId.MIDNIGHT_JAZZ_CASINO,
                specMode = MachineSpecMode.PRACTICE, // practiceNormalProb = 1/9 ≈ 0.1111
                sakiBareEnabled = false
            )
        )
        var totalWins = 0
        var zenkaitenWins = 0
        repeat(trials) {
            engine.onHesoEntry()
            var guard = 0
            while (engine.state.phase != SpinPhase.IDLE && guard++ < 200) {
                val trig = engine.update(0.15f)
                if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    repeat(6) {
                        if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                            val pt = engine.onPushButtonPressed()
                            if (pt.zenkaitenTriggered) {
                                zenkaitenWins++
                                assertFalse("Natural Zenkaiten must not be flagged as showcase", engine.state.isPracticeShowcase)
                                assertEquals(SpinPhase.ZENKAITEN_FREEZE, engine.state.phase)
                                assertEquals(6000, engine.settings.machine.bonusTiers.last())
                            }
                        }
                    }
                }
                if (trig.jackpotWon ||
                    engine.state.phase == SpinPhase.ZENKAITEN_FREEZE ||
                    engine.state.phase == SpinPhase.BLACKOUT_FREEZE ||
                    engine.state.phase == SpinPhase.GIMMICK_CRASH ||
                    engine.state.phase == SpinPhase.BONUS_PAYOUT
                ) {
                    totalWins++
                    engine.reset()
                    break
                }
            }
        }
        val expectedProb = engine.settings.normalWinProb.toDouble() // 1/9 ≈ 0.1111
        val empiricalRate = totalWins.toDouble() / trials.toDouble()
        assertTrue(
            "Base win probability must remain strictly invariant at ~${"%.4f".format(expectedProb)} (got $empiricalRate)",
            empiricalRate in (expectedProb - 0.020)..(expectedProb + 0.020)
        )
        assertTrue(
            "Authentic Zenkaiten freeze must trigger naturally on top-tier wins (got $zenkaitenWins of $totalWins wins)",
            zenkaitenWins >= 1
        )
    }

    @Test
    fun cosmicLeviathanAndMidnightJazzCasinoSpecsAndLabelsAreComplete() {
        assertEquals(22, MachineId.entries.size)
        assertEquals(22, PachinkoMachineCatalog.machines.size)
        assertEquals((0..21).toSet(), PachinkoMachineCatalog.machines.map { it.id.themeIndex }.toSet())
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.title }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.shortTitle }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.sakiBareCallout }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.cutInCallout }.toSet().size)

        // Verify MIDNIGHT_JAZZ_CASINO bespoke 6000 VIP JACKPOT & upgrade labels
        val casinoEngine = GameStateEngine(Random(202619))
        casinoEngine.updateSettings(
            casinoEngine.settings.copy(
                machineId = MachineId.MIDNIGHT_JAZZ_CASINO,
                specMode = MachineSpecMode.PRACTICE
            )
        )
        casinoEngine.triggerPracticeHotShowcase()
        val seenCasinoHeadlines = mutableListOf<String>()
        for (step in 0 until 950) {
            casinoEngine.update(0.02f)
            if (casinoEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                repeat(6) { casinoEngine.onPushButtonPressed() }
            }
            if (casinoEngine.state.phase == SpinPhase.BONUS_UPGRADE &&
                casinoEngine.state.headlineText !in seenCasinoHeadlines
            ) {
                seenCasinoHeadlines.add(casinoEngine.state.headlineText)
            }
            if (casinoEngine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, casinoEngine.state.phase)
        assertEquals(6000, casinoEngine.state.bonusTargetBalls)
        assertEquals("紅玉カジノ 6000 VIP JACKPOT!!", casinoEngine.state.bonusTypeLabel)
        assertTrue(seenCasinoHeadlines.contains("紅玉カジノ 昇格!! 1500!!"))
        assertTrue(seenCasinoHeadlines.contains("紅玉カジノ 昇格!! 3000!!"))
        assertTrue(seenCasinoHeadlines.contains("紅玉カジノ 超昇格!! 6000!!"))
    }

    @Test
    fun allSixPlayfieldArchitecturesCoveredAcross20MachinesAndConsistentWithHanemono() {
        assertEquals(8, PlayfieldArchitecture.entries.size)
        assertEquals((0..7).toSet(), PlayfieldArchitecture.entries.map { it.boardMode }.toSet())
        assertEquals("王道ステージ", PlayfieldArchitecture.CLASSIC_STAGE.badgeLabel)
        assertEquals("羽根3穴クルーン", PlayfieldArchitecture.HANEMONO_KRUUN.badgeLabel)
        assertEquals("広域海ツイン風車", PlayfieldArchitecture.OCEAN_WIDE.badgeLabel)
        assertEquals("電脳スラローム", PlayfieldArchitecture.CYBER_SLALOM.badgeLabel)
        assertEquals("常設ミニクルーン", PlayfieldArchitecture.GOLD_MINIKRUUN.badgeLabel)
        assertEquals("羽根6穴回転体V", PlayfieldArchitecture.HANEMONO_ROULETTE.badgeLabel)
        assertEquals("W字＆電磁バンパー", PlayfieldArchitecture.PINBALL_CHUTE.badgeLabel)
        assertEquals("2段クルーン一発V", PlayfieldArchitecture.TRIPLE_KRUUN_TOWER.badgeLabel)

        val byArch = MachineId.entries.groupBy { it.playfieldArch }
        assertEquals(PlayfieldArchitecture.entries.toSet(), byArch.keys)

        assertEquals(
            setOf(MachineId.ONIGAKARI_2, MachineId.HAOU_FIST, MachineId.SENGOKU_ZAN),
            byArch[PlayfieldArchitecture.CLASSIC_STAGE]?.toSet()
        )
        assertEquals(
            setOf(MachineId.HANEMONO_CLASSIC, MachineId.ROYAL_PHARAOH),
            byArch[PlayfieldArchitecture.HANEMONO_KRUUN]?.toSet()
        )
        assertEquals(
            setOf(MachineId.OCEAN_PARADISE, MachineId.ABYSSAL_TIDE, MachineId.STELLAR_ANGEL, MachineId.PRISM_AURORA),
            byArch[PlayfieldArchitecture.OCEAN_WIDE]?.toSet()
        )
        assertEquals(
            setOf(MachineId.EVA_IMPACT, MachineId.CRIMSON_VALKYRIE, MachineId.COSMIC_LEVIATHAN),
            byArch[PlayfieldArchitecture.CYBER_SLALOM]?.toSet()
        )
        assertEquals(
            setOf(
                MachineId.GARO_GOLD,
                MachineId.LUPIN_TRIGGER,
                MachineId.DRAGON_PHOENIX,
                MachineId.SOLAR_EMPEROR,
                MachineId.MIDNIGHT_JAZZ_CASINO
            ),
            byArch[PlayfieldArchitecture.GOLD_MINIKRUUN]?.toSet()
        )
        assertEquals(
            setOf(MachineId.CYBER_KRUUN),
            byArch[PlayfieldArchitecture.HANEMONO_ROULETTE]?.toSet()
        )
        assertEquals(
            setOf(MachineId.NEON_CYBER, MachineId.RAIJIN_GOD, MachineId.CHRONOS_OVERDRIVE),
            byArch[PlayfieldArchitecture.PINBALL_CHUTE]?.toSet()
        )
        assertEquals(
            setOf(MachineId.GOLD_TOWER_DESTINY),
            byArch[PlayfieldArchitecture.TRIPLE_KRUUN_TOWER]?.toSet()
        )

        MachineId.entries.forEach { id ->
            val expectedHanemono = id.playfieldArch.boardMode in setOf(1, 5, 7)
            assertEquals("$id isHanemono must match boardMode in {1, 5, 7}", expectedHanemono, id.isHanemono)
        }
    }

    @Test
    fun spReachBattleProgressesThroughAllThreeActsFor4Point8SecondsAndLocksReelsSequentially() {
        // 1. Verify sequential reelStopMask (0 -> 1 -> 5 -> 7) and reelBounceTimers during SPINNING
        val spinEngine = GameStateEngine(Random(9001))
        spinEngine.updateSettings(spinEngine.settings.copy(sakiBareEnabled = false))
        spinEngine.onHesoEntry()
        assertEquals(SpinPhase.SPINNING, spinEngine.state.phase)
        assertEquals(0, spinEngine.state.reelStopMask)

        val observedMasks = mutableListOf(spinEngine.state.reelStopMask)
        var sawLeftBounce = false
        var sawRightBounce = false
        var sawCenterBounce = false
        var spinSteps = 0
        while (spinEngine.state.phase == SpinPhase.SPINNING && spinSteps++ < 120) {
            spinEngine.update(0.02f)
            val mask = spinEngine.state.reelStopMask
            if (observedMasks.last() != mask) observedMasks.add(mask)
            if (spinEngine.state.reelBounceTimers.first > 0.8f) sawLeftBounce = true
            if (spinEngine.state.reelBounceTimers.third > 0.8f) sawRightBounce = true
            if (spinEngine.state.reelBounceTimers.second > 0.8f) sawCenterBounce = true
        }
        assertEquals(listOf(0, 1, 5, 7), observedMasks)
        assertTrue("Left reel lock must trigger left bounce timer", sawLeftBounce)
        assertTrue("Right reel lock must trigger right bounce timer", sawRightBounce)
        assertTrue("Center reel lock on miss settle must trigger center bounce timer", sawCenterBounce)

        // 2. Verify SP_REACH_BATTLE progresses cleanly through Act 1 -> Act 2 -> Act 3 over ~4.80s
        val spEngine = GameStateEngine(Random(202648))
        spEngine.updateSettings(spEngine.settings.copy(specMode = MachineSpecMode.PRACTICE))
        spEngine.triggerPracticeHotShowcase()

        // Advance out of PSEUDO_3 (2.05s) into SP_REACH_BATTLE
        var guard = 0
        while (spEngine.state.phase == SpinPhase.PSEUDO_3 && guard++ < 150) {
            spEngine.update(0.02f)
        }
        assertEquals(SpinPhase.SP_REACH_BATTLE, spEngine.state.phase)
        assertEquals(1, spEngine.state.spActStage)
        assertEquals(5, spEngine.state.reelStopMask)
        assertTrue("spTitleColorTier must be in 0..3", spEngine.state.spTitleColorTier in 0..3)

        val actSequence = mutableListOf(spEngine.state.spActStage)
        var spElapsed = 0f
        var sawChanceUpFlash = false
        var sawChanceUpDecay = false
        var sawAct3CutIn = false
        while (spEngine.state.phase == SpinPhase.SP_REACH_BATTLE && spElapsed < 6.5f) {
            spEngine.update(0.02f)
            spElapsed += 0.02f
            if (spEngine.state.phase == SpinPhase.SP_REACH_BATTLE) {
                val act = spEngine.state.spActStage
                if (actSequence.last() != act) actSequence.add(act)
                if (act == 2 && spEngine.state.chanceUpFlash > 0.8f) sawChanceUpFlash = true
                if (sawChanceUpFlash && spEngine.state.chanceUpFlash == 0f) sawChanceUpDecay = true
                if (act == 3 && spEngine.state.cutInFlash > 0.8f) sawAct3CutIn = true
            }
        }
        assertEquals(listOf(1, 2, 3), actSequence)
        assertTrue("SP_REACH_BATTLE must last ~4.80s (got $spElapsed)", spElapsed in 4.74f..4.90f)
        assertTrue("Act 2 must fire chanceUpFlash", sawChanceUpFlash)
        assertTrue("chanceUpFlash must decay cleanly to 0", sawChanceUpDecay)
        assertTrue("Act 3 must fire final climax cut-in", sawAct3CutIn)
        assertEquals(SpinPhase.PUSH_CLIMAX, spEngine.state.phase)
        assertEquals("spActStage must reset to 0 outside SP_REACH_BATTLE", 0, spEngine.state.spActStage)
    }

    @Test
    fun losingPushResolvesIntoNearMissRevealWithPlusMinusOneDigitBeforeIdle() {
        val engine = GameStateEngine(Random(202655))
        engine.updateSettings(
            engine.settings.copy(
                machineId = MachineId.ONIGAKARI_2,
                specMode = MachineSpecMode.ONIGAKARI_349,
                sakiBareEnabled = true,
                sakiBareReliability = SakiBareReliability.STANDARD_40
            )
        )

        var verifiedLosingNearMiss = false
        for (attempt in 0 until 200) {
            engine.onHesoEntry()
            var guard = 0
            while (engine.state.phase != SpinPhase.IDLE && guard++ < 700) {
                engine.update(0.02f)
                if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    repeat(6) {
                        if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                            engine.onPushButtonPressed()
                        }
                    }
                    if (engine.state.phase == SpinPhase.NEAR_MISS_REVEAL) {
                        val (d1, d2, d3) = engine.state.reelDigits
                        assertEquals("Left and right reels must match on reach near-miss", d1, d3)
                        val expectedMinus1 = ((d1 - 2 + 9) % 9) + 1
                        val expectedPlus1 = (d1 % 9) + 1
                        assertTrue(
                            "Near-miss center digit must be exact ±1コマ from $d1 (got $d2)",
                            d2 == expectedMinus1 || d2 == expectedPlus1
                        )
                        assertFalse("NEAR_MISS_REVEAL must not be a right-shoot phase", engine.state.isRightShootPhase)
                        assertFalse("NEAR_MISS_REVEAL must not be fever active", engine.state.isFeverActive)
                        assertEquals(7, engine.state.reelStopMask)
                        assertEquals(1.0f, engine.state.reelBounceTimers.second, 0.001f)
                        assertEquals("…あと1コマ!!", engine.state.headlineText)
                        assertEquals("まだ終わらない…!?", engine.state.sublineText)
                        assertEquals(GameStateEngine.BGM_IDLE, engine.state.bgmMode)

                        // Linger through NEAR_MISS_REVEAL (~1.35s) and confirm it settles cleanly to IDLE (if miss)
                        var linger = 0f
                        var revived = false
                        while (engine.state.phase == SpinPhase.NEAR_MISS_REVEAL && linger < 2.2f) {
                            val t = engine.update(0.02f)
                            linger += 0.02f
                            if (t.revivalTriggered) revived = true
                        }
                        if (!revived) {
                            assertTrue("Losing NEAR_MISS_REVEAL must linger ~1.35s (got $linger)", linger in 1.30f..1.45f)
                            assertEquals(SpinPhase.IDLE, engine.state.phase)
                            verifiedLosingNearMiss = true
                            break
                        } else {
                            engine.reset()
                            break
                        }
                    }
                }
                if (engine.state.isFeverActive || engine.state.phase == SpinPhase.BLACKOUT_FREEZE) {
                    engine.reset()
                    break
                }
            }
            if (verifiedLosingNearMiss) break
        }
        assertTrue("Must observe and verify a losing PUSH -> ±1コマ NEAR_MISS_REVEAL -> IDLE spin", verifiedLosingNearMiss)
    }

    @Test
    fun winningSpinsCanTriggerRevivalJackpotWhileBaseWinProbabilityStaysInvariant() {
        val trials = 2500
        val engine = GameStateEngine(Random(202699))
        engine.updateSettings(
            engine.settings.copy(
                machineId = MachineId.ONIGAKARI_2,
                specMode = MachineSpecMode.PRACTICE, // practiceNormalProb = 1/16 = 0.0625
                sakiBareEnabled = false
            )
        )

        var totalWins = 0
        var revivalWins = 0
        var verifiedFullRevivalFlow = false

        repeat(trials) {
            engine.onHesoEntry()
            var guard = 0
            while (engine.state.phase != SpinPhase.IDLE && guard++ < 220) {
                val trig = engine.update(0.15f)
                if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    repeat(6) {
                        if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                            engine.onPushButtonPressed()
                        }
                    }
                }
                if (trig.revivalTriggered) {
                    revivalWins++
                    totalWins++
                    assertTrue("Revival must shatter glass", trig.glassShattered)
                    assertTrue("Revival must crash gimmick", trig.gimmickCrashed)
                    assertTrue("Revival must award jackpot", trig.jackpotWon)
                    assertTrue("isRevivalReveal must be true during revival crash", engine.state.isRevivalReveal)
                    assertEquals(SpinPhase.GIMMICK_CRASH, engine.state.phase)
                    assertEquals("★ 衝撃!! 復活大当り!! ★", engine.state.headlineText)

                    if (!verifiedFullRevivalFlow) {
                        // Drive one full revival all the way to BONUS_PAYOUT
                        var flowGuard = 0
                        while (engine.state.phase != SpinPhase.BONUS_PAYOUT && flowGuard++ < 400) {
                            engine.update(0.05f)
                        }
                        assertEquals(SpinPhase.BONUS_PAYOUT, engine.state.phase)
                        assertFalse("isRevivalReveal must clear upon reaching BONUS_PAYOUT", engine.state.isRevivalReveal)
                        verifiedFullRevivalFlow = true
                    }
                    engine.reset()
                    break
                }
                if (trig.jackpotWon ||
                    engine.state.phase == SpinPhase.BLACKOUT_FREEZE ||
                    engine.state.phase == SpinPhase.ZENKAITEN_FREEZE ||
                    engine.state.phase == SpinPhase.GIMMICK_CRASH ||
                    engine.state.phase == SpinPhase.BONUS_PAYOUT
                ) {
                    totalWins++
                    engine.reset()
                    break
                }
            }
        }

        val expectedProb = engine.settings.normalWinProb.toDouble() // 1/16 = 0.0625
        val empiricalRate = totalWins.toDouble() / trials.toDouble()
        assertTrue(
            "Base win probability must remain strictly invariant at ~${"%.4f".format(expectedProb)} (got $empiricalRate from $totalWins/$trials)",
            empiricalRate in (expectedProb - 0.015)..(expectedProb + 0.015)
        )
        assertTrue(
            "Winning spins must trigger Revival Jackpot (~22% of non-blackout wins; got $revivalWins of $totalWins wins)",
            revivalWins >= 5
        )
        assertTrue("Full Revival -> GIMMICK_CRASH -> BONUS_PAYOUT flow must succeed", verifiedFullRevivalFlow)
    }

    @Test
    fun all22MachinesAnd8PlayfieldArchitecturesAreValid() {
        assertEquals(22, MachineId.entries.size)
        assertEquals(22, PachinkoMachineCatalog.machines.size)
        assertEquals((0..21).toSet(), PachinkoMachineCatalog.machines.map { it.id.themeIndex }.toSet())
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.title }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.shortTitle }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.sakiBareCallout }.toSet().size)
        assertEquals(22, PachinkoMachineCatalog.machines.map { it.cutInCallout }.toSet().size)

        assertEquals(8, PlayfieldArchitecture.entries.size)
        assertEquals((0..7).toSet(), PlayfieldArchitecture.entries.map { it.boardMode }.toSet())
        assertEquals("W字＆電磁バンパー", PlayfieldArchitecture.PINBALL_CHUTE.badgeLabel)
        assertEquals("2段クルーン一発V", PlayfieldArchitecture.TRIPLE_KRUUN_TOWER.badgeLabel)

        val archCoverage = MachineId.entries.map { it.playfieldArch }.toSet()
        assertEquals(PlayfieldArchitecture.entries.toSet(), archCoverage)

        MachineId.entries.forEach { id ->
            val expectedHanemono = id.playfieldArch.boardMode in setOf(1, 5, 7)
            assertEquals("$id isHanemono must be true ONLY for modes 1, 5, 7", expectedHanemono, id.isHanemono)
        }

        // Verify CHRONOS_OVERDRIVE (Mode 6 PINBALL_CHUTE) exact spec, 88.5% ST150 continuation math & labels
        val chronos = PachinkoMachineCatalog.byId(MachineId.CHRONOS_OVERDRIVE)
        assertEquals(20, chronos.id.themeIndex)
        assertEquals(PlayfieldArchitecture.PINBALL_CHUTE, chronos.id.playfieldArch)
        assertFalse(chronos.id.isHanemono)
        assertEquals("クロノスX", chronos.shortTitle)
        assertEquals(1f / 319.7f, chronos.authenticNormalProb, 1e-6f)
        assertEquals(1f / 10f, chronos.practiceNormalProb, 1e-6f)
        assertEquals(150, chronos.stSpins)
        assertEquals(0.68f, chronos.rushEntryRate, 1e-6f)
        assertEquals(listOf(1500, 3000, 6000, 12000), chronos.bonusTiers)
        assertTrue(chronos.prefersMashPush)
        assertEquals(0xFF28F5B8, chronos.theme.accentHex)
        assertEquals(0xFFFFD24A, chronos.theme.secondaryHex)
        assertTrue(
            "CHRONOS_OVERDRIVE ST150 continuation rate must be ~88.5% (got ${chronos.authenticContinuationRate})",
            chronos.authenticContinuationRate in 0.880f..0.890f
        )

        val chronosEngine = GameStateEngine(Random(202620))
        chronosEngine.updateSettings(
            chronosEngine.settings.copy(machineId = MachineId.CHRONOS_OVERDRIVE, specMode = MachineSpecMode.PRACTICE)
        )
        chronosEngine.triggerPracticeHotShowcase()
        val seenChronosHeadlines = mutableListOf<String>()
        for (step in 0 until 950) {
            chronosEngine.update(0.02f)
            if (chronosEngine.state.phase == SpinPhase.PUSH_CLIMAX) {
                repeat(6) { chronosEngine.onPushButtonPressed() }
            }
            if (chronosEngine.state.phase == SpinPhase.BONUS_UPGRADE &&
                chronosEngine.state.headlineText !in seenChronosHeadlines
            ) {
                seenChronosHeadlines.add(chronosEngine.state.headlineText)
            }
            if (chronosEngine.state.phase == SpinPhase.BONUS_PAYOUT) break
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, chronosEngine.state.phase)
        assertEquals(12000, chronosEngine.state.bonusTargetBalls)
        assertEquals("クロノスX 12000 OVERDRIVE BONUS!!", chronosEngine.state.bonusTypeLabel)
        assertTrue(seenChronosHeadlines.contains("クロノスX 昇格!! 3000!!"))
        assertTrue(seenChronosHeadlines.contains("クロノスX 超昇格!! 6000!!"))
        assertTrue(seenChronosHeadlines.contains("クロノスX 超昇格!! 12000!!"))

        // Verify GOLD_TOWER_DESTINY (Mode 7 TRIPLE_KRUUN_TOWER) exact spec & direct 6,000-ball V-zone payout
        val tower = PachinkoMachineCatalog.byId(MachineId.GOLD_TOWER_DESTINY)
        assertEquals(21, tower.id.themeIndex)
        assertEquals(PlayfieldArchitecture.TRIPLE_KRUUN_TOWER, tower.id.playfieldArch)
        assertTrue(tower.id.isHanemono)
        assertEquals("2段塔V", tower.shortTitle)
        assertEquals(1f / 9.0f, tower.authenticNormalProb, 1e-6f)
        assertEquals(1f / 5f, tower.practiceNormalProb, 1e-6f)
        assertEquals(16, tower.stSpins)
        assertEquals(0.72f, tower.rushEntryRate, 1e-6f)
        assertEquals(listOf(6000, 6000, 6000, 6000), tower.bonusTiers)
        assertFalse(tower.prefersMashPush)
        assertEquals(0xFFFFD046, tower.theme.accentHex)
        assertEquals(0xFFFF3860, tower.theme.secondaryHex)

        val towerEngine = GameStateEngine(Random(202621))
        towerEngine.selectMachine(MachineId.GOLD_TOWER_DESTINY)
        repeat(40) {
            val h = towerEngine.onHesoEntry()
            assertFalse("GOLD_TOWER_DESTINY chucker must never digitally win", h.jackpotWon)
            assertEquals(SpinPhase.IDLE, towerEngine.state.phase)
        }
        val vTrig = towerEngine.onVZoneDirectEntry()
        assertTrue(vTrig.jackpotWon)
        assertEquals(6000, towerEngine.state.bonusTargetBalls)
        assertEquals("ゴールドタワー 一撃 6000 DESTINY BONUS!!", towerEngine.state.bonusTypeLabel)
        assertTrue(towerEngine.state.rainbowStrobe)
        var towerPaid = 0
        var guard = 0
        while (towerEngine.state.phase != SpinPhase.RUSH_ST && guard++ < 600) {
            towerPaid += towerEngine.update(0.05f).creditPayoutBalls
        }
        assertEquals("GOLD_TOWER_DESTINY must conserve exact 6000 balls", 6000, towerPaid)
        assertEquals(SpinPhase.RUSH_ST, towerEngine.state.phase)
        assertEquals(16, towerEngine.state.rushSpinsLeft)

        // All non-Hanemono Digipachi machines must maintain valid ST continuation math (74%..92%)
        PachinkoMachineCatalog.machines.filterNot { it.id.isHanemono }.forEach { m ->
            assertTrue(
                "${m.id} authenticContinuationRate must be 0.74..0.92 (got ${m.authenticContinuationRate})",
                m.authenticContinuationRate in 0.74f..0.92f
            )
        }
    }

    @Test
    fun stepUpEscalatesCleanlyAndEmitsTriggers() {
        // 1. Practice showcase escalates 0 -> 1 -> 2 -> 3 -> 4 cleanly with exact trigger per frame
        val showcaseEngine = GameStateEngine(Random(202631))
        showcaseEngine.updateSettings(
            showcaseEngine.settings.copy(machineId = MachineId.CHRONOS_OVERDRIVE, specMode = MachineSpecMode.PRACTICE)
        )
        showcaseEngine.triggerPracticeHotShowcase()
        assertEquals(0, showcaseEngine.state.stepUpLevel)

        val emittedShowcaseLevels = mutableListOf<Int>()
        var prevLevel = 0
        repeat(130) {
            val trig = showcaseEngine.update(0.02f)
            val nowLevel = showcaseEngine.state.stepUpLevel
            if (showcaseEngine.state.phase == SpinPhase.PSEUDO_3) {
                assertTrue("stepUpLevel must not regress mid-spin ($prevLevel -> $nowLevel)", nowLevel >= prevLevel)
                if (nowLevel > prevLevel) {
                    assertEquals("stepUpTriggeredLevel must match newly reached level", nowLevel, trig.stepUpTriggeredLevel)
                    emittedShowcaseLevels.add(trig.stepUpTriggeredLevel)
                } else {
                    assertEquals("stepUpTriggeredLevel must be 0 when level unchanged", 0, trig.stepUpTriggeredLevel)
                }
                prevLevel = nowLevel
            }
        }
        assertEquals(listOf(1, 2, 3, 4), emittedShowcaseLevels)
        assertEquals(4, showcaseEngine.state.stepUpLevel)
        showcaseEngine.reset()
        assertEquals("reset() must clear stepUpLevel to 0", 0, showcaseEngine.state.stepUpLevel)

        // 2. Natural Practice spins preserve exact 1/10 base win rate while emitting SU1..SU4 cleanly
        val engine = GameStateEngine(Random(202632))
        engine.updateSettings(
            engine.settings.copy(
                machineId = MachineId.CHRONOS_OVERDRIVE,
                specMode = MachineSpecMode.PRACTICE,
                sakiBareEnabled = true,
                sakiBareReliability = SakiBareReliability.STANDARD_40
            )
        )
        val seenLevels = mutableSetOf<Int>()
        var sawHotMissSu3OrHigher = false
        var totalWins = 0
        val trials = 1600
        repeat(trials) {
            engine.onHesoEntry()
            assertEquals("New spin must reset stepUpLevel to 0", 0, engine.state.stepUpLevel)
            var peakSu = 0
            var won = false
            var guard = 0
            while (engine.state.phase != SpinPhase.IDLE && guard++ < 260) {
                val beforeSu = engine.state.stepUpLevel
                val trig = engine.update(0.12f)
                val afterSu = engine.state.stepUpLevel
                if (trig.stepUpTriggeredLevel > 0) {
                    assertEquals(afterSu, trig.stepUpTriggeredLevel)
                    assertTrue(afterSu > beforeSu)
                    seenLevels.add(trig.stepUpTriggeredLevel)
                }
                if (afterSu > peakSu) peakSu = afterSu
                if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                    repeat(6) {
                        if (engine.state.phase == SpinPhase.PUSH_CLIMAX) {
                            engine.onPushButtonPressed()
                        }
                    }
                }
                if (trig.jackpotWon ||
                    engine.state.phase == SpinPhase.GIMMICK_CRASH ||
                    engine.state.phase == SpinPhase.BLACKOUT_FREEZE ||
                    engine.state.phase == SpinPhase.ZENKAITEN_FREEZE ||
                    engine.state.phase == SpinPhase.BONUS_PAYOUT
                ) {
                    won = true
                    totalWins++
                    engine.reset()
                    break
                }
            }
            if (!won) {
                assertEquals("IDLE must reset stepUpLevel to 0", 0, engine.state.stepUpLevel)
                if (peakSu >= 3) sawHotMissSu3OrHigher = true
            }
        }
        assertEquals("Natural spins must emit all step-up levels 1..4", setOf(1, 2, 3, 4), seenLevels)
        assertTrue("SU3/SU4 must still occur on hot misses (no early miss spoiler)", sawHotMissSu3OrHigher)
        val empiricalRate = totalWins.toDouble() / trials.toDouble()
        assertTrue(
            "Step-up logic must never alter 1/10 base win rate (got $empiricalRate from $totalWins/$trials)",
            empiricalRate in 0.080..0.120
        )
    }

    @Test
    fun storyAndBattleSpArchetypesRunFullMultiActDuration() {
        val engine = GameStateEngine(Random(202688))
        engine.updateSettings(
            engine.settings.copy(
                machineId = MachineId.CHRONOS_OVERDRIVE,
                specMode = MachineSpecMode.PRACTICE,
                sakiBareEnabled = true,
                sakiBareReliability = SakiBareReliability.STANDARD_40
            )
        )

        var verifiedBattle = false
        var verifiedStory = false
        var sawNormalLong = false

        for (attempt in 0 until 260) {
            engine.onHesoEntry()
            var guard = 0
            while (engine.state.phase != SpinPhase.IDLE && guard++ < 850) {
                engine.update(0.02f)
                if (engine.state.phase == SpinPhase.SP_REACH_BATTLE) {
                    val startArch = engine.state.spArchetype
                    val acts = mutableListOf(engine.state.spActStage)
                    val captions = linkedSetOf<String>()
                    if (engine.state.spStoryCaption.isNotEmpty()) captions.add(engine.state.spStoryCaption)
                    val gaugeSamples = mutableListOf(engine.state.spBattleClashGauge)
                    var evolved = false
                    var spElapsed = 0f

                    while (engine.state.phase == SpinPhase.SP_REACH_BATTLE && spElapsed < 7.0f) {
                        engine.update(0.02f)
                        spElapsed += 0.02f
                        if (engine.state.phase == SpinPhase.SP_REACH_BATTLE) {
                            if (startArch == SpReachArchetype.NORMAL_LONG && engine.state.spArchetype == SpReachArchetype.BATTLE_CLASH) {
                                evolved = true
                            }
                            if (acts.last() != engine.state.spActStage) acts.add(engine.state.spActStage)
                            if (engine.state.spStoryCaption.isNotEmpty()) captions.add(engine.state.spStoryCaption)
                            gaugeSamples.add(engine.state.spBattleClashGauge)
                        }
                    }

                    assertEquals(SpinPhase.PUSH_CLIMAX, engine.state.phase)
                    assertEquals("spStoryCaption must clear on exit from SP_REACH_BATTLE", "", engine.state.spStoryCaption)
                    assertEquals("spBattleClashGauge must reset to 0.5f on exit", 0.5f, engine.state.spBattleClashGauge, 0.001f)

                    when {
                        startArch == SpReachArchetype.BATTLE_CLASH && !verifiedBattle -> {
                            assertEquals(listOf(1, 2, 3), acts)
                            assertTrue("BATTLE_CLASH must run ~4.80s (got $spElapsed)", spElapsed in 4.74f..4.90f)
                            assertTrue("BATTLE_CLASH must populate captions across acts (got $captions)", captions.size >= 3)
                            val minG = gaugeSamples.minOrNull() ?: 0f
                            val maxG = gaugeSamples.maxOrNull() ?: 0f
                            assertTrue("BATTLE_CLASH gauge must never drop below 0.42f (min=$minG)", minG >= 0.419f)
                            assertTrue("BATTLE_CLASH gauge must stay <= 0.78f (max=$maxG)", maxG <= 0.781f)
                            assertTrue("BATTLE_CLASH gauge must oscillate dramatically (range=${maxG - minG})", maxG - minG > 0.14f)
                            verifiedBattle = true
                        }
                        startArch == SpReachArchetype.STORY_CLIMAX && !verifiedStory -> {
                            assertEquals(listOf(1, 2, 3), acts)
                            assertTrue("STORY_CLIMAX must run ~5.60s (got $spElapsed)", spElapsed in 5.54f..5.70f)
                            assertTrue("STORY_CLIMAX Act 1 caption required (got $captions)", captions.any { it.contains("第一章") })
                            assertTrue("STORY_CLIMAX Act 2 caption required (got $captions)", captions.any { it.contains("第二章") })
                            assertTrue("STORY_CLIMAX Act 3 caption required (got $captions)", captions.any { it.contains("最終章") })
                            verifiedStory = true
                        }
                        startArch == SpReachArchetype.NORMAL_LONG -> {
                            sawNormalLong = true
                            if (!evolved) {
                                assertTrue("NORMAL_LONG must run ~3.20s (got $spElapsed)", spElapsed in 3.14f..3.30f)
                            } else {
                                assertTrue("Evolved NORMAL_LONG->BATTLE_CLASH must run ~4.80s (got $spElapsed)", spElapsed in 4.74f..4.90f)
                            }
                        }
                    }

                    engine.reset()
                    break
                }
                if (engine.state.isFeverActive || engine.state.phase == SpinPhase.BLACKOUT_FREEZE) {
                    engine.reset()
                    break
                }
            }
            if (verifiedBattle && verifiedStory && sawNormalLong) break
        }

        assertTrue("Must observe and verify BATTLE_CLASH (~4.80s) multi-act reach", verifiedBattle)
        assertTrue("Must observe and verify STORY_CLIMAX (~5.60s) multi-act reach", verifiedStory)
        assertTrue("Must observe NORMAL_LONG reach archetype", sawNormalLong)
    }

    @Test
    fun bonusVStockCountsQueuedWinningReservesWithoutFabrication() {
        // 1. Zero queued reserves -> bonusVStockCount == 0 & dynamic ROUND title cards progress across 10R
        val cleanEngine = GameStateEngine(Random(202671))
        cleanEngine.onVZoneDirectEntry()
        var guard = 0
        while (cleanEngine.state.phase != SpinPhase.BONUS_PAYOUT && guard++ < 320) {
            cleanEngine.update(0.02f)
        }
        assertEquals(SpinPhase.BONUS_PAYOUT, cleanEngine.state.phase)
        assertEquals(0, cleanEngine.state.bonusVStockCount)
        assertEquals("ROUND 1 · 覚醒開眼!!", cleanEngine.state.bonusRoundTitle)

        // Advance to Round 5 (40 balls into 10C Attacker -> Round 5, 0/10C)
        repeat(40) { cleanEngine.onAttackerEntry(1) }
        assertEquals(5, cleanEngine.state.bonusRoundNow)
        assertEquals(0, cleanEngine.state.bonusVStockCount)
        assertEquals("ROUND 5 · HALFWAY!!", cleanEngine.state.bonusRoundTitle)

        // Advance to Final Round 10 (50 more balls -> Round 10, 0/10C)
        repeat(50) { cleanEngine.onAttackerEntry(1) }
        assertEquals(10, cleanEngine.state.bonusRoundNow)
        assertEquals("FINAL ROUND · RUSH突入ジャッジ!!", cleanEngine.state.bonusRoundTitle)

        // Complete Final Round -> RUSH_ST clears bonusRoundTitle and bonusVStockCount
        repeat(10) { cleanEngine.onAttackerEntry(1) }
        assertEquals(SpinPhase.RUSH_ST, cleanEngine.state.phase)
        assertEquals("", cleanEngine.state.bonusRoundTitle)
        assertEquals(0, cleanEngine.state.bonusVStockCount)

        // 2. Authentic mode with non-winning queued reserves MUST report bonusVStockCount == 0 (never fabricated!)
        val noFabEngine = GameStateEngine(Random(202672))
        noFabEngine.updateSettings(
            noFabEngine.settings.copy(
                machineId = MachineId.ONIGAKARI_2,
                specMode = MachineSpecMode.ONIGAKARI_349,
                sakiBareEnabled = true,
                sakiBareReliability = SakiBareReliability.CERTAIN_100
            )
        )
        noFabEngine.onHesoEntry() // active spin
        var sakiOnReserve = false
        repeat(4) {
            if (noFabEngine.onHesoEntry().sakiBareTriggered) sakiOnReserve = true
        }
        if (!sakiOnReserve) {
            noFabEngine.onVZoneDirectEntry()
            var g = 0
            while (noFabEngine.state.phase != SpinPhase.BONUS_PAYOUT && g++ < 320) {
                noFabEngine.update(0.02f)
            }
            assertEquals(SpinPhase.BONUS_PAYOUT, noFabEngine.state.phase)
            assertEquals("Queued losing reserves must yield bonusVStockCount == 0", 0, noFabEngine.state.bonusVStockCount)
            assertEquals("ROUND 1 · 覚醒開眼!!", noFabEngine.state.bonusRoundTitle)
        }

        // 3. Genuine queued pre-rolled winning reserve (proven via CERTAIN_100 0% FP) surfaces exact V-STOCK!
        val vStockEngine = GameStateEngine(Random(202673))
        vStockEngine.updateSettings(
            vStockEngine.settings.copy(
                machineId = MachineId.CHRONOS_OVERDRIVE,
                specMode = MachineSpecMode.PRACTICE,
                sakiBareEnabled = true,
                sakiBareReliability = SakiBareReliability.CERTAIN_100
            )
        )
        var verifiedRealVStock = false
        for (attempt in 0 until 80) {
            vStockEngine.reset()
            vStockEngine.onHesoEntry() // spin #0 active
            var confirmedReserveWins = 0
            repeat(4) {
                // With CERTAIN_100, sakiBareTriggered == true guarantees reserveOutcomes holds a genuine pre-rolled win!
                if (vStockEngine.onHesoEntry().sakiBareTriggered) {
                    confirmedReserveWins++
                }
            }
            if (confirmedReserveWins > 0) {
                vStockEngine.onVZoneDirectEntry()
                var g = 0
                while (vStockEngine.state.phase != SpinPhase.BONUS_PAYOUT && g++ < 360) {
                    vStockEngine.update(0.02f)
                }
                assertEquals(SpinPhase.BONUS_PAYOUT, vStockEngine.state.phase)
                assertTrue(
                    "bonusVStockCount (${vStockEngine.state.bonusVStockCount}) must count >= $confirmedReserveWins genuine winning reserve(s)",
                    vStockEngine.state.bonusVStockCount >= confirmedReserveWins
                )
                assertTrue(
                    "bonusRoundTitle must reveal V-STOCK when bonusVStockCount > 0 (got '${vStockEngine.state.bonusRoundTitle}')",
                    vStockEngine.state.bonusRoundTitle.contains("V-STOCK") &&
                        vStockEngine.state.bonusRoundTitle.contains("保留連濃厚")
                )
                verifiedRealVStock = true
                break
            }
        }
        assertTrue("Must observe and verify genuine queued V-STOCK without fabrication", verifiedRealVStock)
    }
}
