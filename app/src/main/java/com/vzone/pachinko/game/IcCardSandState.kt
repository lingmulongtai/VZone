package com.vzone.pachinko.game

import java.math.BigInteger

/**
 * Immutable state for an authentic Japanese parlor IC Card / Cash Sand unit (台間サンド).
 * Starts with an IC card inserted and ¥10,000 loaded so play never blocks on launch,
 * while allowing full card insert/eject, cash/hyper-bill feeding, and ¥500 -> 125-ball lending.
 */
data class IcCardSandState(
    val cardInserted: Boolean = true,
    val cardBalanceYen: BigInteger = IcCardSandController.DEFAULT_INITIAL_BALANCE_YEN,
    val ejectedCardBalanceYen: BigInteger = BigInteger.ZERO,
    val totalInvestedYen: BigInteger = BigInteger.ZERO,
    val totalRecoveredBalls: BigInteger = BigInteger.ZERO,
    val infiniteSpendEnabled: Boolean = true,
    val lendCount: Int = 0,
    val lastReceiptSummary: String? = null,
    val lastStatusMessage: String? = null,
    val seatNumber: Int = 777,
    val billFeedSeq: Int = 0,
    val lastInsertedBillLabel: String = "",
    val lastInsertedBillAccentHex: Long = 0xFFFFD046,
    val cardAnimSeq: Int = 0,
    val lendAnimSeq: Int = 0,
    val staffCallActive: Boolean = false,
    val staffCallCount: Int = 0,
    val receiptSerial: String = "VZ-0777-001"
) {
    val cardBalanceText: String
        get() = formatYenFullText(cardBalanceYen)

    val totalInvestedText: String
        get() = formatYenFullText(totalInvestedYen)

    val totalRecoveredBallsText: String
        get() = "${formatFullText(totalRecoveredBalls)}発"
}

data class SandLendResult(
    val state: IcCardSandState,
    val ballsGranted: BigInteger,
    val yenSpent: BigInteger,
    val autoToppedUpYen: BigInteger = BigInteger.ZERO,
    val succeeded: Boolean
)

/**
 * Pure reducer controller for [IcCardSandState].
 * Supports authentic 4-yen pachinko lending (¥500 = 125 balls × [CreditScaleMode] multiplier),
 * standard & hyper-inflationary bill acceptance (¥1,000 .. ¥1京+), auto-top-up infinite spend,
 * staff-call lamp toggling, synchronized 2D/3D hardware animation sequences,
 * and IC card ejection with itemized parlor receipt generation.
 */
object IcCardSandController {
    val LEND_UNIT_COST_YEN: BigInteger = BigInteger.valueOf(500L)
    val LEND_UNIT_BASE_BALLS: BigInteger = BigInteger.valueOf(125L)
    val DEFAULT_INITIAL_BALANCE_YEN: BigInteger = BigInteger.valueOf(10_000L)
    val AUTO_TOP_UP_YEN: BigInteger = BigInteger.valueOf(10_000L)

    val BILL_1K: BigInteger = BigInteger.valueOf(1_000L)
    val BILL_5K: BigInteger = BigInteger.valueOf(5_000L)
    val BILL_10K: BigInteger = BigInteger.valueOf(10_000L)
    val BILL_100M: BigInteger = BigInteger.TEN.pow(8)   // ¥1億
    val BILL_1T: BigInteger = BigInteger.TEN.pow(12)    // ¥1兆
    val BILL_1Q: BigInteger = BigInteger.TEN.pow(16)    // ¥1京

    const val BILL_ACCENT_1K: Long = 0xFF3BE8B0L        // Emerald
    const val BILL_ACCENT_5K: Long = 0xFF7B6CFFL        // Royal violet / cyan
    const val BILL_ACCENT_10K: Long = 0xFFFFD046L       // Gold
    const val BILL_ACCENT_100M: Long = 0xFFFF8A2BL      // Amber
    const val BILL_ACCENT_1T: Long = 0xFFFF3666L        // Crimson
    const val BILL_ACCENT_1Q: Long = 0xFFD25CFFL        // Magenta

    fun initialState(
        cardInserted: Boolean = true,
        initialBalanceYen: BigInteger = DEFAULT_INITIAL_BALANCE_YEN,
        infiniteSpendEnabled: Boolean = true,
        seatNumber: Int = 777
    ): IcCardSandState {
        val safeBalance = initialBalanceYen.max(BigInteger.ZERO)
        val safeSeat = seatNumber.coerceIn(1, 9999)
        return IcCardSandState(
            cardInserted = cardInserted,
            cardBalanceYen = if (cardInserted) safeBalance else BigInteger.ZERO,
            ejectedCardBalanceYen = if (cardInserted) BigInteger.ZERO else safeBalance,
            infiniteSpendEnabled = infiniteSpendEnabled,
            seatNumber = safeSeat,
            receiptSerial = formatReceiptSerial(safeSeat, 1)
        )
    }

    /** Inserts an IC card into the sand slot, restoring any previously ejected balance (or ¥10,000 if empty). */
    fun insertCard(state: IcCardSandState): IcCardSandState {
        if (state.cardInserted) return state
        val restored = if (state.ejectedCardBalanceYen.signum() > 0) {
            state.ejectedCardBalanceYen
        } else {
            DEFAULT_INITIAL_BALANCE_YEN
        }
        return state.copy(
            cardInserted = true,
            cardBalanceYen = restored,
            ejectedCardBalanceYen = BigInteger.ZERO,
            cardAnimSeq = state.cardAnimSeq + 1,
            lastStatusMessage = "ICカード挿入完了 (${formatYenFullText(restored)})"
        )
    }

    /**
     * Ejects the active IC card, banking [currentBalls] onto the recovery ledger and producing
     * a parlor settlement receipt string in [IcCardSandState.lastReceiptSummary].
     */
    fun ejectCard(state: IcCardSandState, currentBalls: BigInteger): IcCardSandState {
        if (!state.cardInserted) return state
        val safeBalls = currentBalls.max(BigInteger.ZERO)
        val remainingYen = state.cardBalanceYen
        val nextRecovered = state.totalRecoveredBalls.add(safeBalls)
        val nextSerial = nextReceiptSerial(state)
        val receipt = "IC返却精算 | 残高 ${formatYenFullText(remainingYen)} | 貯玉 ${formatFullText(safeBalls)}発 | 総投資 ${formatYenFullText(state.totalInvestedYen)}"
        return state.copy(
            cardInserted = false,
            cardBalanceYen = BigInteger.ZERO,
            ejectedCardBalanceYen = remainingYen,
            totalRecoveredBalls = nextRecovered,
            cardAnimSeq = state.cardAnimSeq + 1,
            receiptSerial = nextSerial,
            lastReceiptSummary = receipt,
            lastStatusMessage = "ICカードを返却しました ($nextSerial)"
        )
    }

    /**
     * Feeds a paper/hyper bill into the sand acceptor.
     * Like a real parlor sand unit, inserting cash while no card is inserted automatically issues/inserts an IC card.
     */
    fun insertBill(state: IcCardSandState, yen: BigInteger): IcCardSandState {
        if (yen.signum() <= 0) return state
        val autoInsertedCard = !state.cardInserted
        val nextBalance = state.cardBalanceYen.add(yen)
        val billLabel = formatBillLabel(yen)
        val accentHex = billAccentHexFor(yen)
        return state.copy(
            cardInserted = true,
            cardBalanceYen = nextBalance,
            ejectedCardBalanceYen = BigInteger.ZERO,
            billFeedSeq = state.billFeedSeq + 1,
            lastInsertedBillLabel = billLabel,
            lastInsertedBillAccentHex = accentHex,
            cardAnimSeq = if (autoInsertedCard) state.cardAnimSeq + 1 else state.cardAnimSeq,
            lastStatusMessage = if (autoInsertedCard) {
                "$billLabel 入金・ICカード自動発行 (残高 ${formatYenFullText(nextBalance)})"
            } else {
                "$billLabel 入金完了 (残高 ${formatYenFullText(nextBalance)})"
            }
        )
    }

    /** Convenience overload accepting labels like `"¥1億"`, `"¥1兆"`, `"¥1京"`, `"1無量大数"`. */
    fun insertHugeBill(state: IcCardSandState, billLabel: String): IcCardSandState {
        val parsed = parseHugeYenBill(billLabel)
        if (parsed.signum() <= 0) return state
        return insertBill(state, parsed)
    }

    fun setInfiniteSpend(state: IcCardSandState, enabled: Boolean): IcCardSandState =
        state.copy(
            infiniteSpendEnabled = enabled,
            lastStatusMessage = if (enabled) {
                "無限チャージ ON (自動補充有効)"
            } else {
                "無限チャージ OFF (残高厳格モード)"
            }
        )

    /** Toggles the parlor staff-call beacon lamp on the sand unit. */
    fun toggleStaffCall(state: IcCardSandState): IcCardSandState {
        val nextActive = !state.staffCallActive
        return state.copy(
            staffCallActive = nextActive,
            staffCallCount = if (nextActive) state.staffCallCount + 1 else state.staffCallCount,
            lastStatusMessage = if (nextActive) {
                "店員呼出ランプ点灯中 (No.${state.seatNumber})"
            } else {
                "店員呼出ランプ消灯 (No.${state.seatNumber})"
            }
        )
    }

    /** Formats a crisp denomination label for the animated banknote feeder. */
    fun formatBillLabel(yen: BigInteger): String = when (yen) {
        BILL_1K -> "¥1,000"
        BILL_5K -> "¥5,000"
        BILL_10K -> "¥10,000"
        BILL_100M -> "¥1億"
        BILL_1T -> "¥1兆"
        BILL_1Q -> "¥1京"
        else -> {
            val hundredThousand = BigInteger.valueOf(100_000L)
            if (yen.signum() > 0 && yen < hundredThousand) {
                val n = yen.toLong()
                val raw = n.toString()
                val grouped = buildString {
                    for (i in raw.indices) {
                        if (i > 0 && (raw.length - i) % 3 == 0) append(',')
                        append(raw[i])
                    }
                }
                "¥$grouped"
            } else {
                formatYenFullText(yen)
            }
        }
    }

    /** Returns the signature banknote accent ARGB color for a denomination. */
    fun billAccentHexFor(yen: BigInteger): Long = when {
        yen < BILL_5K -> BILL_ACCENT_1K
        yen < BILL_10K -> BILL_ACCENT_5K
        yen < BILL_100M -> BILL_ACCENT_10K
        yen < BILL_1T -> BILL_ACCENT_100M
        yen < BILL_1Q -> BILL_ACCENT_1T
        else -> BILL_ACCENT_1Q
    }

    private fun formatReceiptSerial(seatNumber: Int, seq: Int): String {
        val seat = seatNumber.coerceIn(1, 9999).toString().padStart(4, '0')
        val num = seq.coerceAtLeast(1).toString().padStart(3, '0')
        return "VZ-$seat-$num"
    }

    private fun nextReceiptSerial(state: IcCardSandState): String {
        if (state.lastReceiptSummary.isNullOrBlank()) {
            return state.receiptSerial.ifBlank { formatReceiptSerial(state.seatNumber, 1) }
        }
        val currentSeq = state.receiptSerial.substringAfterLast('-', "0").toIntOrNull() ?: 0
        return formatReceiptSerial(state.seatNumber, currentSeq + 1)
    }

    /**
     * Executes one parlor ball-lending push (玉貸し):
     * Spends ¥500 from the inserted IC card (auto-topping up ¥10,000 when [IcCardSandState.infiniteSpendEnabled]
     * is ON) and grants `125 * scaleMode.multiplierForChain(zimbabweChain)` balls.
     */
    fun lendUnit(
        state: IcCardSandState,
        scaleMode: CreditScaleMode,
        zimbabweChain: Int = 0
    ): SandLendResult {
        if (!state.cardInserted) {
            return SandLendResult(
                state = state.copy(lastStatusMessage = "ICカードを挿入してください"),
                ballsGranted = BigInteger.ZERO,
                yenSpent = BigInteger.ZERO,
                succeeded = false
            )
        }

        var workingBalance = state.cardBalanceYen
        var autoTopUp = BigInteger.ZERO
        if (workingBalance < LEND_UNIT_COST_YEN) {
            if (!state.infiniteSpendEnabled) {
                return SandLendResult(
                    state = state.copy(lastStatusMessage = "残高不足 (¥500必要) — 紙幣を投入してください"),
                    ballsGranted = BigInteger.ZERO,
                    yenSpent = BigInteger.ZERO,
                    succeeded = false
                )
            }
            autoTopUp = AUTO_TOP_UP_YEN
            workingBalance = workingBalance.add(autoTopUp)
        }

        val nextBalance = workingBalance.subtract(LEND_UNIT_COST_YEN)
        val multiplier = scaleMode.multiplierForChain(zimbabweChain)
        val ballsGranted = LEND_UNIT_BASE_BALLS.multiply(multiplier)
        val nextState = state.copy(
            cardBalanceYen = nextBalance,
            totalInvestedYen = state.totalInvestedYen.add(LEND_UNIT_COST_YEN),
            lendCount = state.lendCount + 1,
            lendAnimSeq = state.lendAnimSeq + 1,
            lastStatusMessage = "玉貸し +${formatFullText(ballsGranted)}発 (-¥500)"
        )
        return SandLendResult(
            state = nextState,
            ballsGranted = ballsGranted,
            yenSpent = LEND_UNIT_COST_YEN,
            autoToppedUpYen = autoTopUp,
            succeeded = true
        )
    }
}
