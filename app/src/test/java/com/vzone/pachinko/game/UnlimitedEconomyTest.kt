package com.vzone.pachinko.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class UnlimitedEconomyTest {

    @Test
    fun formatJapaneseUnitCoversAll18TiersUpToMuryotaisuuAndScientificBeyond10e72() {
        assertEquals("0" to "", formatJapaneseUnit(BigInteger.ZERO))
        assertEquals("0", formatFullText(BigInteger.ZERO))
        assertEquals("950" to "", formatJapaneseUnit(BigInteger.valueOf(950L)))
        assertEquals("9,999" to "", formatJapaneseUnit(BigInteger.valueOf(9_999L)))
        assertEquals("9,999", formatFullText(BigInteger.valueOf(9_999L)))

        // Fractional & negative formatting
        assertEquals("1" to "万", formatJapaneseUnit(BigInteger.valueOf(10_000L)))
        assertEquals("1.25" to "万", formatJapaneseUnit(BigInteger.valueOf(12_500L)))
        assertEquals("12.5万", formatFullText(BigInteger.valueOf(125_000L)))
        assertEquals("3.4億", formatFullText(BigInteger.valueOf(340_000_000L)))
        assertEquals("-12.5" to "万", formatJapaneseUnit(BigInteger.valueOf(-125_000L)))
        assertEquals("-12.5万", formatFullText(BigInteger.valueOf(-125_000L)))

        // Every Japanese myriad unit from 10^4 (万) through 10^68 (無量大数)
        val expectedUnits = listOf(
            4 to "万",
            8 to "億",
            12 to "兆",
            16 to "京",
            20 to "垓",
            24 to "𥝱",
            28 to "穣",
            32 to "溝",
            36 to "澗",
            40 to "正",
            44 to "載",
            48 to "極",
            52 to "恒河沙",
            56 to "阿僧祇",
            60 to "那由他",
            64 to "不可思議",
            68 to "無量大数"
        )
        expectedUnits.forEach { (exp, unit) ->
            val v = BigInteger.TEN.pow(exp)
            assertEquals("10^$exp must format to 1 $unit", "1" to unit, formatJapaneseUnit(v))
            assertEquals("1$unit", formatFullText(v))
        }

        // Upper boundary of 無量大数 (10^72 - 1) must stay 9,999無量大数 and never overflow to 10,000無量大数
        val maxMuryo = BigInteger.TEN.pow(72).subtract(BigInteger.ONE)
        assertEquals("9,999" to "無量大数", formatJapaneseUnit(maxMuryo))
        assertEquals("9,999無量大数", formatFullText(maxMuryo))

        // Beyond 10^72 switches cleanly to scientific 10^N notation
        val ten72 = BigInteger.TEN.pow(72)
        assertEquals("1.00" to "10^72", formatJapaneseUnit(ten72))
        assertEquals("1.00×10^72", formatFullText(ten72))

        val huge80 = BigInteger.valueOf(345L).multiply(BigInteger.TEN.pow(78))
        assertEquals("3.45" to "10^80", formatJapaneseUnit(huge80))
        assertEquals("3.45×10^80", formatFullText(huge80))
    }

    @Test
    fun zimbabweScaleEscalatesPerJackpotChainAndLedgerIsUncapped() {
        assertEquals(BigInteger.ONE, CreditScaleMode.NORMAL_1X.multiplierForChain(5))
        assertEquals(BigInteger.valueOf(100L), CreditScaleMode.HYPER_100X.multiplierForChain(5))
        assertEquals(BigInteger.valueOf(10_000L), CreditScaleMode.MEGA_10K.multiplierForChain(5))
        assertEquals(BigInteger.valueOf(100_000_000L), CreditScaleMode.GIGA_100M.multiplierForChain(5))

        // Zimbabwe chain escalation: x10 -> x1000 -> x10^6 -> x10^12 -> x10^24 -> x10^48 -> x10^96
        assertEquals(BigInteger.TEN.pow(1), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(0))
        assertEquals(BigInteger.TEN.pow(3), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(1))
        assertEquals(BigInteger.TEN.pow(6), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(2))
        assertEquals(BigInteger.TEN.pow(12), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(3))
        assertEquals(BigInteger.TEN.pow(24), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(4))
        assertEquals(BigInteger.TEN.pow(48), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(5))
        assertEquals(BigInteger.TEN.pow(96), CreditScaleMode.ZIMBABWE_INF.multiplierForChain(6))

        // Ledger escalates cleanly past 99,999, 無量大数, and 10^80 without cap or overflow!
        var ledger = UnlimitedCreditLedger(
            balanceBalls = BigInteger.valueOf(250L),
            scaleMode = CreditScaleMode.ZIMBABWE_INF
        )
        repeat(6) {
            ledger = ledger.onJackpotHit(rawBonusBalls = 1500L)
        }
        assertEquals(6, ledger.zimbabweChain)
        assertTrue(
            "Zimbabwe 6-chain must blow past 10^80 (got ${ledger.formattedText})",
            ledger.balanceBalls > BigInteger.TEN.pow(80)
        )
        assertTrue(ledger.formattedParts.second.startsWith("10^"))
        assertEquals(ledger.balanceBalls, ledger.peakBalls)

        // Spending deducts accurately and clamps at 0 when allowNegative = false
        val spent = ledger.spendBalls(500L)
        assertEquals(ledger.balanceBalls.subtract(BigInteger.valueOf(500L)), spent.balanceBalls)
        val tiny = UnlimitedCreditLedger(balanceBalls = BigInteger.TEN).spendBalls(50L)
        assertEquals(BigInteger.ZERO, tiny.balanceBalls)
    }

    @Test
    fun icCardSandInsertBillsLendAutoTopUpAndEjectReceiptWorkEndToEnd() {
        // Default launch state: IC card inserted with ¥10,000 so play never blocks!
        var sand = IcCardSandController.initialState()
        assertTrue(sand.cardInserted)
        assertEquals(BigInteger.valueOf(10_000L), sand.cardBalanceYen)
        assertEquals("¥1万", sand.cardBalanceText)

        // Feed standard & hyper-inflation bills (¥1,000, ¥5,000, ¥10,000, ¥1億, ¥1兆, ¥1京)
        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_1K)
        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_5K)
        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_10K)
        assertEquals(BigInteger.valueOf(26_000L), sand.cardBalanceYen)

        sand = IcCardSandController.insertHugeBill(sand, "¥1億")
        sand = IcCardSandController.insertHugeBill(sand, "¥1兆")
        sand = IcCardSandController.insertHugeBill(sand, "¥1京")
        val expectedHuge = BigInteger.valueOf(26_000L)
            .add(IcCardSandController.BILL_100M)
            .add(IcCardSandController.BILL_1T)
            .add(IcCardSandController.BILL_1Q)
        assertEquals(expectedHuge, sand.cardBalanceYen)
        assertEquals("1", formatJapaneseUnit(sand.cardBalanceYen).first)
        assertEquals("京", formatJapaneseUnit(sand.cardBalanceYen).second)

        // Lend in 1x mode: spends ¥500 and grants 125 balls
        val lend1x = IcCardSandController.lendUnit(sand, CreditScaleMode.NORMAL_1X)
        assertTrue(lend1x.succeeded)
        assertEquals(BigInteger.valueOf(125L), lend1x.ballsGranted)
        assertEquals(BigInteger.valueOf(500L), lend1x.yenSpent)
        assertEquals(BigInteger.valueOf(500L), lend1x.state.totalInvestedYen)

        // Lend in GIGA_100M mode: spends ¥500 and grants 125億 balls!
        val lendGiga = IcCardSandController.lendUnit(lend1x.state, CreditScaleMode.GIGA_100M)
        assertTrue(lendGiga.succeeded)
        assertEquals(BigInteger.valueOf(125L).multiply(BigInteger.TEN.pow(8)), lendGiga.ballsGranted)
        assertEquals("125億", formatFullText(lendGiga.ballsGranted))

        // Lend in ZIMBABWE_INF at chain 3: spends ¥500 and grants 125兆 balls!
        val lendZim = IcCardSandController.lendUnit(lendGiga.state, CreditScaleMode.ZIMBABWE_INF, zimbabweChain = 3)
        assertTrue(lendZim.succeeded)
        assertEquals(BigInteger.valueOf(125L).multiply(BigInteger.TEN.pow(12)), lendZim.ballsGranted)
        assertEquals("125兆", formatFullText(lendZim.ballsGranted))

        // Eject IC card with current balls -> receipt generated, slot cleared, lend blocked until re-inserted
        val ejected = IcCardSandController.ejectCard(lendZim.state, currentBalls = BigInteger.valueOf(12_500L))
        assertFalse(ejected.cardInserted)
        assertEquals(BigInteger.ZERO, ejected.cardBalanceYen)
        assertEquals(BigInteger.valueOf(12_500L), ejected.totalRecoveredBalls)
        assertNotNull(ejected.lastReceiptSummary)
        assertTrue(ejected.lastReceiptSummary!!.contains("1.25万発"))

        val blockedLend = IcCardSandController.lendUnit(ejected, CreditScaleMode.NORMAL_1X)
        assertFalse(blockedLend.succeeded)
        assertEquals(BigInteger.ZERO, blockedLend.ballsGranted)

        // Re-inserting card restores the previously ejected IC card balance!
        val reinserted = IcCardSandController.insertCard(ejected)
        assertTrue(reinserted.cardInserted)
        assertEquals(lendZim.state.cardBalanceYen, reinserted.cardBalanceYen)

        // Auto-top-up vs strict balance enforcement
        val lowStrict = IcCardSandController.initialState(
            cardInserted = true,
            initialBalanceYen = BigInteger.valueOf(200L),
            infiniteSpendEnabled = false
        )
        val declined = IcCardSandController.lendUnit(lowStrict, CreditScaleMode.NORMAL_1X)
        assertFalse(declined.succeeded)
        assertEquals(BigInteger.ZERO, declined.ballsGranted)

        val lowInfinite = IcCardSandController.setInfiniteSpend(lowStrict, true)
        val autoTopped = IcCardSandController.lendUnit(lowInfinite, CreditScaleMode.NORMAL_1X)
        assertTrue(autoTopped.succeeded)
        assertEquals(IcCardSandController.AUTO_TOP_UP_YEN, autoTopped.autoToppedUpYen)
        assertEquals(BigInteger.valueOf(9_700L), autoTopped.state.cardBalanceYen)
        assertEquals(BigInteger.valueOf(125L), autoTopped.ballsGranted)
    }

    @Test
    fun parseHugeYenBillParsesJapaneseUnitsAndScientificNotation() {
        assertEquals(BigInteger.valueOf(1_000L), parseHugeYenBill("¥1,000"))
        assertEquals(BigInteger.TEN.pow(8), parseHugeYenBill("¥1億"))
        assertEquals(BigInteger.TEN.pow(12), parseHugeYenBill("1兆"))
        assertEquals(BigInteger.TEN.pow(16), parseHugeYenBill("¥1京"))
        assertEquals(BigInteger.TEN.pow(68), parseHugeYenBill("1無量大数"))
        assertEquals(BigInteger.TEN.pow(80), parseHugeYenBill("10^80"))
        assertEquals(BigInteger.ZERO, parseHugeYenBill("invalid"))
    }

    @Test
    fun sandAnimationSequencesBillLabelsAndAccentsTrackEveryHardwareAction() {
        var sand = IcCardSandController.initialState()
        assertEquals(777, sand.seatNumber)
        assertEquals(0, sand.billFeedSeq)
        assertEquals(0, sand.cardAnimSeq)
        assertEquals(0, sand.lendAnimSeq)
        assertEquals("", sand.lastInsertedBillLabel)
        assertEquals("VZ-0777-001", sand.receiptSerial)

        // Standard bills increment billFeedSeq and assign crisp denomination labels & accents
        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_1K)
        assertEquals(1, sand.billFeedSeq)
        assertEquals("¥1,000", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_1K, sand.lastInsertedBillAccentHex)

        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_5K)
        assertEquals(2, sand.billFeedSeq)
        assertEquals("¥5,000", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_5K, sand.lastInsertedBillAccentHex)

        sand = IcCardSandController.insertBill(sand, IcCardSandController.BILL_10K)
        assertEquals(3, sand.billFeedSeq)
        assertEquals("¥10,000", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_10K, sand.lastInsertedBillAccentHex)

        // Hyper bills increment billFeedSeq with exact kanji labels & hyper accents
        sand = IcCardSandController.insertHugeBill(sand, "100000000")
        assertEquals(4, sand.billFeedSeq)
        assertEquals("¥1億", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_100M, sand.lastInsertedBillAccentHex)

        sand = IcCardSandController.insertHugeBill(sand, "¥1兆")
        assertEquals(5, sand.billFeedSeq)
        assertEquals("¥1兆", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_1T, sand.lastInsertedBillAccentHex)

        sand = IcCardSandController.insertHugeBill(sand, "10000000000000000")
        assertEquals(6, sand.billFeedSeq)
        assertEquals("¥1京", sand.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_1Q, sand.lastInsertedBillAccentHex)

        // Invalid bills do not bump billFeedSeq
        val ignored = IcCardSandController.insertBill(sand, BigInteger.ZERO)
        assertEquals(6, ignored.billFeedSeq)
        val ignoredHuge = IcCardSandController.insertHugeBill(sand, "invalid")
        assertEquals(6, ignoredHuge.billFeedSeq)

        // Successful lend increments lendAnimSeq; cardAnimSeq untouched while inserted
        val lend1 = IcCardSandController.lendUnit(sand, CreditScaleMode.NORMAL_1X)
        assertTrue(lend1.succeeded)
        assertEquals(1, lend1.state.lendAnimSeq)
        assertEquals(0, lend1.state.cardAnimSeq)

        // Eject & insert each increment cardAnimSeq; redundant calls are no-ops
        val ejected = IcCardSandController.ejectCard(lend1.state, BigInteger.valueOf(500L))
        assertEquals(1, ejected.cardAnimSeq)
        assertEquals("VZ-0777-001", ejected.receiptSerial)
        assertEquals(1, IcCardSandController.ejectCard(ejected, BigInteger.ZERO).cardAnimSeq)

        // Failed lend while ejected does not bump lendAnimSeq
        val failedLend = IcCardSandController.lendUnit(ejected, CreditScaleMode.NORMAL_1X)
        assertFalse(failedLend.succeeded)
        assertEquals(1, failedLend.state.lendAnimSeq)

        val reinserted = IcCardSandController.insertCard(ejected)
        assertEquals(2, reinserted.cardAnimSeq)
        assertEquals(2, IcCardSandController.insertCard(reinserted).cardAnimSeq)

        // Second eject advances receipt serial
        val ejectedTwice = IcCardSandController.ejectCard(reinserted, BigInteger.valueOf(250L))
        assertEquals(3, ejectedTwice.cardAnimSeq)
        assertEquals("VZ-0777-002", ejectedTwice.receiptSerial)
    }

    @Test
    fun strictBudgetRejectsLendBelow500YenUntilBillInserted() {
        val strictLow = IcCardSandController.initialState(
            cardInserted = true,
            initialBalanceYen = BigInteger.valueOf(400L),
            infiniteSpendEnabled = false
        )

        val denied = IcCardSandController.lendUnit(strictLow, CreditScaleMode.NORMAL_1X)
        assertFalse(denied.succeeded)
        assertEquals(BigInteger.ZERO, denied.ballsGranted)
        assertEquals(BigInteger.ZERO, denied.yenSpent)
        assertEquals(BigInteger.ZERO, denied.autoToppedUpYen)
        assertEquals(BigInteger.valueOf(400L), denied.state.cardBalanceYen)
        assertEquals(0, denied.state.lendCount)
        assertEquals(0, denied.state.lendAnimSeq)
        assertNotNull(denied.state.lastStatusMessage)
        assertTrue(denied.state.lastStatusMessage!!.contains("残高不足"))

        // Feeding a ¥1,000 bill brings balance to ¥1,400 so lending now succeeds cleanly
        val funded = IcCardSandController.insertBill(denied.state, IcCardSandController.BILL_1K)
        assertEquals(BigInteger.valueOf(1_400L), funded.cardBalanceYen)
        val granted = IcCardSandController.lendUnit(funded, CreditScaleMode.NORMAL_1X)
        assertTrue(granted.succeeded)
        assertEquals(BigInteger.valueOf(900L), granted.state.cardBalanceYen)
        assertEquals(BigInteger.valueOf(125L), granted.ballsGranted)
        assertEquals(1, granted.state.lendAnimSeq)
    }

    @Test
    fun billInsertAutoIssuesAndInsertsCardWhenEjected() {
        val initial = IcCardSandController.initialState(cardInserted = true, initialBalanceYen = BigInteger.valueOf(2_000L))
        val ejected = IcCardSandController.ejectCard(initial, BigInteger.valueOf(100L))
        assertFalse(ejected.cardInserted)
        assertEquals(1, ejected.cardAnimSeq)
        assertEquals(0, ejected.billFeedSeq)

        val afterBill = IcCardSandController.insertBill(ejected, IcCardSandController.BILL_10K)
        assertTrue(afterBill.cardInserted)
        assertEquals(BigInteger.valueOf(10_000L), afterBill.cardBalanceYen)
        assertEquals(BigInteger.ZERO, afterBill.ejectedCardBalanceYen)
        assertEquals(1, afterBill.billFeedSeq)
        assertEquals(2, afterBill.cardAnimSeq)
        assertEquals("¥10,000", afterBill.lastInsertedBillLabel)
        assertEquals(IcCardSandController.BILL_ACCENT_10K, afterBill.lastInsertedBillAccentHex)
    }

    @Test
    fun toggleStaffCallTracksLampStateCountAndStatusMessage() {
        val initial = IcCardSandController.initialState(seatNumber = 777)
        assertFalse(initial.staffCallActive)
        assertEquals(0, initial.staffCallCount)

        val on1 = IcCardSandController.toggleStaffCall(initial)
        assertTrue(on1.staffCallActive)
        assertEquals(1, on1.staffCallCount)
        assertEquals("店員呼出ランプ点灯中 (No.777)", on1.lastStatusMessage)

        val off1 = IcCardSandController.toggleStaffCall(on1)
        assertFalse(off1.staffCallActive)
        assertEquals(1, off1.staffCallCount)
        assertEquals("店員呼出ランプ消灯 (No.777)", off1.lastStatusMessage)

        val on2 = IcCardSandController.toggleStaffCall(off1)
        assertTrue(on2.staffCallActive)
        assertEquals(2, on2.staffCallCount)
        assertEquals("店員呼出ランプ点灯中 (No.777)", on2.lastStatusMessage)
    }
}
