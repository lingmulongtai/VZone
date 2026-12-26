package com.vzone.pachinko.game

import java.math.BigInteger

/**
 * Uncapped credit scaling modes — from authentic 1x parlor play up to hyper-inflationary
 * Zimbabwe-dollar mode that escalates automatically on every jackpot chain
 * (x10 -> x1000 -> x10^6 -> x10^12 -> x10^24 -> x10^48 -> x10^96 -> ...).
 */
enum class CreditScaleMode(
    val shortLabel: String,
    val displayLabel: String,
    val baseMultiplier: BigInteger,
    val isDynamicZimbabwe: Boolean = false
) {
    NORMAL_1X("1倍", "等倍 (×1)", BigInteger.ONE),
    HYPER_100X("100倍", "ハイパー (×100)", BigInteger.valueOf(100L)),
    MEGA_10K("1万倍", "メガ (×1万)", BigInteger.valueOf(10_000L)),
    GIGA_100M("1億倍", "ギガ (×1億)", BigInteger.valueOf(100_000_000L)),
    ZIMBABWE_INF("∞ジンバブエ", "ジンバブエ∞インフレ", BigInteger.TEN, isDynamicZimbabwe = true);

    /** Returns the active multiplier for a given jackpot chain count (0 = base / pre-chain). */
    fun multiplierForChain(jackpotChain: Int): BigInteger {
        if (!isDynamicZimbabwe) return baseMultiplier
        return zimbabweMultiplierForChain(jackpotChain)
    }

    companion object {
        private const val MAX_ZIMBABWE_EXPONENT = 2000

        /**
         * Escalating hyper-inflation exponent per jackpot chain:
         * 0 -> 10^1, 1 -> 10^3, 2 -> 10^6, 3 -> 10^12, 4 -> 10^24, 5 -> 10^48,
         * 6 -> 10^96, 7 -> 10^192, then +64 digits per further chain (safely bounded at 10^2000).
         */
        fun zimbabweExponentForChain(jackpotChain: Int): Int = when {
            jackpotChain <= 0 -> 1
            jackpotChain == 1 -> 3
            jackpotChain == 2 -> 6
            jackpotChain == 3 -> 12
            jackpotChain == 4 -> 24
            jackpotChain == 5 -> 48
            jackpotChain == 6 -> 96
            jackpotChain == 7 -> 192
            else -> (192 + (jackpotChain - 7) * 64).coerceAtMost(MAX_ZIMBABWE_EXPONENT)
        }

        fun zimbabweMultiplierForChain(jackpotChain: Int): BigInteger =
            BigInteger.TEN.pow(zimbabweExponentForChain(jackpotChain))

        fun uiOptions(): List<Pair<String, String>> = entries.map { it.shortLabel to it.displayLabel }
    }
}

/**
 * Japanese myriad-scale (10^4) unit suffixes from 10^0 up to 無量大数 (10^68).
 * Values >= 10^72 switch automatically to scientific "10^N" notation.
 */
private val JAPANESE_UNIT_SUFFIXES: List<String> = listOf(
    "",         // 10^0
    "万",       // 10^4
    "億",       // 10^8
    "兆",       // 10^12
    "京",       // 10^16
    "垓",       // 10^20
    "𥝱",       // 10^24
    "穣",       // 10^28
    "溝",       // 10^32
    "澗",       // 10^36
    "正",       // 10^40
    "載",       // 10^44
    "極",       // 10^48
    "恒河沙",    // 10^52
    "阿僧祇",    // 10^56
    "那由他",    // 10^60
    "不可思議",  // 10^64
    "無量大数"   // 10^68
)

private val JAPANESE_UNIT_DIVISORS: List<BigInteger> = List(JAPANESE_UNIT_SUFFIXES.size) { tier ->
    BigInteger.TEN.pow(tier * 4)
}

private val BIG_TEN = BigInteger.TEN
private val BIG_HUNDRED = BigInteger.valueOf(100L)

private fun formatSubMyriadInteger(n: Int): String =
    if (n >= 1000) {
        "${n / 1000},${(n % 1000).toString().padStart(3, '0')}"
    } else {
        n.toString()
    }

/**
 * Formats an arbitrary-precision [BigInteger] into `(numberText, unitSuffix)` using Japanese
 * myriad units (`""`, `"万"`, `"億"`, ..., `"無量大数"`), falling back to `"10^N"` at `>= 10^72`.
 */
fun formatJapaneseUnit(value: BigInteger): Pair<String, String> {
    if (value == BigInteger.ZERO) return "0" to ""
    val isNegative = value.signum() < 0
    val absVal = if (isNegative) value.negate() else value
    val sign = if (isNegative) "-" else ""
    val decimal = absVal.toString()
    val digits = decimal.length

    if (digits <= 4) {
        return "$sign${formatSubMyriadInteger(absVal.toInt())}" to ""
    }

    val tier = (digits - 1) / 4
    if (tier >= JAPANESE_UNIT_SUFFIXES.size) {
        val exponent = digits - 1
        val d0 = decimal[0]
        val d1 = decimal[1]
        val d2 = decimal[2]
        return "$sign$d0.$d1$d2" to "10^$exponent"
    }

    val divisor = JAPANESE_UNIT_DIVISORS[tier]
    val divRem = absVal.divideAndRemainder(divisor)
    val whole = divRem[0].toInt()
    val remainder = divRem[1]
    val unit = JAPANESE_UNIT_SUFFIXES[tier]

    val numPart = when {
        whole >= 1000 -> formatSubMyriadInteger(whole)
        whole >= 100 -> {
            val frac1 = remainder.multiply(BIG_TEN).divide(divisor).toInt()
            if (frac1 > 0) "$whole.$frac1" else whole.toString()
        }
        else -> {
            val frac2 = remainder.multiply(BIG_HUNDRED).divide(divisor).toInt()
            when {
                frac2 == 0 -> whole.toString()
                frac2 % 10 == 0 -> "$whole.${frac2 / 10}"
                else -> "$whole.${frac2.toString().padStart(2, '0')}"
            }
        }
    }
    return "$sign$numPart" to unit
}

/** Formats an arbitrary-precision [BigInteger] into a single Japanese display string (e.g. `"12.5万"`, `"1無量大数"`, `"1.00×10^80"`). */
fun formatFullText(value: BigInteger): String {
    val (num, unit) = formatJapaneseUnit(value)
    return when {
        unit.isEmpty() -> num
        unit.startsWith("10^") -> "${num}×$unit"
        else -> "$num$unit"
    }
}

/** Formats a Yen [BigInteger] value with leading `¥` and Japanese unlimited units. */
fun formatYenFullText(yen: BigInteger): String {
    val isNeg = yen.signum() < 0
    val absYen = if (isNeg) yen.negate() else yen
    return if (isNeg) "-¥${formatFullText(absYen)}" else "¥${formatFullText(absYen)}"
}

/**
 * Parses huge bill labels such as `"¥1億"`, `"1兆"`, `"¥1京"`, `"1無量大数"`, `"10^80"`,
 * or plain digits `"10000"` into an exact [BigInteger] (returns `BigInteger.ZERO` if invalid).
 */
fun parseHugeYenBill(rawLabel: String): BigInteger {
    val cleaned = rawLabel.trim()
        .replace("¥", "")
        .replace("￥", "")
        .replace(",", "")
        .replace("_", "")
        .replace("円", "")
        .replace(" ", "")
    if (cleaned.isEmpty()) return BigInteger.ZERO

    // Scientific notation: "10^80" or "5×10^80"
    val powIdx = cleaned.indexOf("10^")
    if (powIdx >= 0) {
        val exp = cleaned.substring(powIdx + 3).toIntOrNull() ?: return BigInteger.ZERO
        if (exp < 0 || exp > 4000) return BigInteger.ZERO
        val prefix = cleaned.substring(0, powIdx).trimEnd('×', '*', 'x', 'X')
        val coeff = if (prefix.isEmpty()) BigInteger.ONE else prefix.toBigIntegerOrNull() ?: return BigInteger.ZERO
        return if (coeff.signum() > 0) coeff.multiply(BigInteger.TEN.pow(exp)) else BigInteger.ZERO
    }

    // Match Japanese unit suffixes from longest to shortest
    for (tier in JAPANESE_UNIT_SUFFIXES.lastIndex downTo 1) {
        val suffix = JAPANESE_UNIT_SUFFIXES[tier]
        if (cleaned.endsWith(suffix)) {
            val prefix = cleaned.removeSuffix(suffix)
            val coeff = if (prefix.isEmpty()) BigInteger.ONE else prefix.toBigIntegerOrNull() ?: return BigInteger.ZERO
            return if (coeff.signum() > 0) coeff.multiply(JAPANESE_UNIT_DIVISORS[tier]) else BigInteger.ZERO
        }
    }

    val direct = cleaned.toBigIntegerOrNull() ?: return BigInteger.ZERO
    return if (direct.signum() > 0) direct else BigInteger.ZERO
}

/**
 * Uncapped immutable BigInteger ball-credit ledger supporting arbitrary scale multipliers
 * and Zimbabwe-dollar jackpot chain escalation.
 */
data class UnlimitedCreditLedger(
    val balanceBalls: BigInteger = BigInteger.valueOf(DEFAULT_INITIAL_BALLS),
    val scaleMode: CreditScaleMode = CreditScaleMode.NORMAL_1X,
    val zimbabweChain: Int = 0,
    val totalEarnedBalls: BigInteger = BigInteger.ZERO,
    val totalSpentBalls: BigInteger = BigInteger.ZERO,
    val peakBalls: BigInteger = balanceBalls
) {
    val currentMultiplier: BigInteger
        get() = scaleMode.multiplierForChain(zimbabweChain)

    val formattedParts: Pair<String, String>
        get() = formatJapaneseUnit(balanceBalls)

    val formattedText: String
        get() = formatFullText(balanceBalls)

    val multiplierBadge: String
        get() = "×${formatFullText(currentMultiplier)}"

    fun canAfford(balls: BigInteger = BigInteger.ONE): Boolean =
        balls.signum() <= 0 || balanceBalls >= balls

    /** Adds raw engine payout balls scaled by [currentMultiplier]. */
    fun addScaledBalls(rawBalls: Long): UnlimitedCreditLedger {
        if (rawBalls <= 0L) return this
        val gain = BigInteger.valueOf(rawBalls).multiply(currentMultiplier)
        return addExactBalls(gain)
    }

    /** Adds an exact pre-computed [BigInteger] ball grant (e.g. from IC Card Sand lending). */
    fun addExactBalls(exactBalls: BigInteger): UnlimitedCreditLedger {
        if (exactBalls.signum() <= 0) return this
        val nextBal = balanceBalls.add(exactBalls)
        return copy(
            balanceBalls = nextBal,
            totalEarnedBalls = totalEarnedBalls.add(exactBalls),
            peakBalls = if (nextBal > peakBalls) nextBal else peakBalls
        )
    }

    /** Spends fired/wagered balls (clamped at 0 unless [allowNegative] is true). */
    fun spendBalls(rawBalls: Long = 1L, allowNegative: Boolean = false): UnlimitedCreditLedger {
        if (rawBalls <= 0L) return this
        return spendExactBalls(BigInteger.valueOf(rawBalls), allowNegative)
    }

    fun spendExactBalls(exactBalls: BigInteger, allowNegative: Boolean = false): UnlimitedCreditLedger {
        if (exactBalls.signum() <= 0) return this
        val rawNext = balanceBalls.subtract(exactBalls)
        val nextBal = if (!allowNegative && rawNext.signum() < 0) BigInteger.ZERO else rawNext
        val actualSpent = balanceBalls.subtract(nextBal).max(BigInteger.ZERO)
        return copy(
            balanceBalls = nextBal,
            totalSpentBalls = totalSpentBalls.add(actualSpent)
        )
    }

    fun withScaleMode(mode: CreditScaleMode): UnlimitedCreditLedger =
        copy(scaleMode = mode)

    /** Escalates the Zimbabwe chain level by 1 (`x10 -> x1000 -> x10^6 -> x10^12 -> ...`). */
    fun advanceZimbabweChain(): UnlimitedCreditLedger =
        copy(zimbabweChain = zimbabweChain + 1)

    /** Sets the Zimbabwe chain level explicitly (e.g. synced with feverCombo). */
    fun withZimbabweChain(chainLevel: Int): UnlimitedCreditLedger =
        copy(zimbabweChain = chainLevel.coerceAtLeast(0))

    fun resetZimbabweChain(): UnlimitedCreditLedger =
        copy(zimbabweChain = 0)

    /** Convenience hook when a jackpot lands: escalates chain in Zimbabwe mode and awards scaled balls. */
    fun onJackpotHit(rawBonusBalls: Long = 0L): UnlimitedCreditLedger {
        val nextChain = if (scaleMode.isDynamicZimbabwe) zimbabweChain + 1 else zimbabweChain
        val escalated = copy(zimbabweChain = nextChain)
        return if (rawBonusBalls > 0L) escalated.addScaledBalls(rawBonusBalls) else escalated
    }

    companion object {
        const val DEFAULT_INITIAL_BALLS = 250L
    }
}
