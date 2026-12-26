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
    val lastStatusMessage: String? = null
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

    fun initialState(
        cardInserted: Boolean = true,
        initialBalanceYen: BigInteger = DEFAULT_INITIAL_BALANCE_YEN,
        infiniteSpendEnabled: Boolean = true
    ): IcCardSandState {
        val safeBalance = initialBalanceYen.max(BigInteger.ZERO)
        return IcCardSandState(
            cardInserted = cardInserted,
            cardBalanceYen = if (cardInserted) safeBalance else BigInteger.ZERO,
            ejectedCardBalanceYen = if (cardInserted) BigInteger.ZERO else safeBalance,
            infiniteSpendEnabled = infiniteSpendEnabled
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
        val receipt = "IC返却精算 | 残高 ${formatYenFullText(remainingYen)} | 貯玉 ${formatFullText(safeBalls)}発 | 総投資 ${formatYenFullText(state.totalInvestedYen)}"
        return state.copy(
            cardInserted = false,
            cardBalanceYen = BigInteger.ZERO,
            ejectedCardBalanceYen = remainingYen,
            totalRecoveredBalls = nextRecovered,
            lastReceiptSummary = receipt,
            lastStatusMessage = "ICカードを返却しました"
        )
    }

    /**
     * Feeds a paper/hyper bill into the sand acceptor.
     * Like a real parlor sand unit, inserting cash while no card is inserted automatically issues/inserts an IC card.
     */
    fun insertBill(state: IcCardSandState, yen: BigInteger): IcCardSandState {
        if (yen.signum() <= 0) return state
        val nextBalance = state.cardBalanceYen.add(yen)
        return state.copy(
            cardInserted = true,
            cardBalanceYen = nextBalance,
            ejectedCardBalanceYen = BigInteger.ZERO,
            lastStatusMessage = "${formatYenFullText(yen)} 入金完了 (残高 ${formatYenFullText(nextBalance)})"
        )
    }

    /** Convenience overload accepting labels like `"¥1億"`, `"¥1兆"`, `"¥1京"`, `"1無量大数"`. */
    fun insertHugeBill(state: IcCardSandState, billLabel: String): IcCardSandState {
        val parsed = parseHugeYenBill(billLabel)
        if (parsed.signum() <= 0) return state
        return insertBill(state, parsed)
    }

    fun setInfiniteSpend(state: IcCardSandState, enabled: Boolean): IcCardSandState =
        state.copy(infiniteSpendEnabled = enabled)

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
