package com.vzone.pachinko.game

import kotlin.random.Random

enum class SpinPhase {
    IDLE,
    SPINNING,
    REACH,
    JACKPOT_FEVER
}

data class GameLoopState(
    val reserveCount: Int = 0,          // 保留 (0..4)
    val hotReserveFlags: Int = 0,       // bitmask of reserves that triggered 先バレ
    val reelDigits: Triple<Int, Int, Int> = Triple(7, 7, 7),
    val phase: SpinPhase = SpinPhase.IDLE,
    val feverTimeRemaining: Float = 0f,
    val feverCombo: Int = 0,
    val sakiBareFlash: Float = 0f,      // 1.0 -> 0.0 dramatic red alert flash
    val bannerText: String = "",
    val bannerTimer: Float = 0f
) {
    val isFeverActive: Boolean get() = feverTimeRemaining > 0f
}

data class GameLoopTriggers(
    val sakiBareTriggered: Boolean = false,
    val jackpotWon: Boolean = false,
    val reachStarted: Boolean = false
)

/**
 * Pure Kotlin state machine for VZone's dopamine gameplay loop:
 * - Heso entry queues up to 4 reserves (保留) and rolls a fast 3-digit lottery spin
 * - Hot spins trigger an instant "先バレ" (Saki-bare crimson flash + jolt) on entry
 * - Direct V-Zone mechanical entry triggers immediate V-ZONE FEVER / RUSH combo!
 */
class GameStateEngine(private val rng: Random = Random(0x565A)) {

    companion object {
        const val MAX_RESERVES = 4
        const val FEVER_DURATION_SEC = 14.0f
    }

    var state: GameLoopState = GameLoopState()
        private set

    private var spinElapsed = 0f
    private var spinDuration = 2.6f
    private var currentSpinWillWin = false
    private var currentSpinIsReach = false
    private var targetDigit = 7
    private var reelTickAccum = 0f

    fun reset() {
        state = GameLoopState()
        spinElapsed = 0f
        currentSpinWillWin = false
        currentSpinIsReach = false
        reelTickAccum = 0f
    }

    fun onHesoEntry(): GameLoopTriggers {
        // Queue reserve (up to 4) or start spinning immediately if idle
        val willBeHot = rng.nextFloat() < 0.24f
        var sakiBare = false

        if (state.phase == SpinPhase.IDLE && !state.isFeverActive) {
            startNewSpin(isHot = willBeHot)
            sakiBare = willBeHot
        } else if (state.reserveCount < MAX_RESERVES) {
            val nextReserves = state.reserveCount + 1
            val nextMask = if (willBeHot) {
                state.hotReserveFlags or (1 shl (nextReserves - 1))
            } else {
                state.hotReserveFlags
            }
            state = state.copy(
                reserveCount = nextReserves,
                hotReserveFlags = nextMask
            )
            sakiBare = willBeHot
        }

        if (sakiBare) {
            state = state.copy(
                sakiBareFlash = 1.0f,
                bannerText = "先バレ!! HOT",
                bannerTimer = 1.6f
            )
        }
        return GameLoopTriggers(sakiBareTriggered = sakiBare)
    }

    fun onVZoneDirectEntry(): GameLoopTriggers {
        val nextCombo = state.feverCombo + 1
        state = state.copy(
            phase = SpinPhase.JACKPOT_FEVER,
            reelDigits = Triple(7, 7, 7),
            feverTimeRemaining = FEVER_DURATION_SEC,
            feverCombo = nextCombo,
            sakiBareFlash = 0f,
            bannerText = if (nextCombo > 1) "V-ZONE RUSH x$nextCombo!!" else "V-ZONE FEVER!! +100",
            bannerTimer = 3.2f
        )
        return GameLoopTriggers(jackpotWon = true)
    }

    fun update(dt: Float): GameLoopTriggers {
        var reachStarted = false
        var jackpotWon = false

        val nextFlash = (state.sakiBareFlash - dt * 1.15f).coerceAtLeast(0f)
        val nextBannerTimer = (state.bannerTimer - dt).coerceAtLeast(0f)
        val nextBannerText = if (nextBannerTimer <= 0f) "" else state.bannerText

        var nextFever = (state.feverTimeRemaining - dt).coerceAtLeast(0f)
        var nextPhase = state.phase
        var nextDigits = state.reelDigits

        if (state.isFeverActive && nextFever <= 0f) {
            nextPhase = SpinPhase.IDLE
        }

        if (nextPhase == SpinPhase.SPINNING || nextPhase == SpinPhase.REACH) {
            spinElapsed += dt
            reelTickAccum += dt

            val reachThreshold = 1.15f
            if (currentSpinIsReach && nextPhase == SpinPhase.SPINNING && spinElapsed >= reachThreshold) {
                nextPhase = SpinPhase.REACH
                reachStarted = true
                state = state.copy(
                    bannerText = "リーチ!!",
                    bannerTimer = 1.4f
                )
            }

            // Animate digits smoothly
            val tickInterval = if (nextPhase == SpinPhase.REACH) 0.14f else 0.055f
            if (reelTickAccum >= tickInterval) {
                reelTickAccum = 0f
                val d1 = if (spinElapsed > 0.65f) targetDigit else (nextDigits.first % 9) + 1
                val d3 = if (spinElapsed > 1.05f) {
                    if (currentSpinIsReach) targetDigit else ((targetDigit + 2) % 9) + 1
                } else {
                    (nextDigits.third % 9) + 1
                }
                val d2 = (nextDigits.second % 9) + 1
                nextDigits = Triple(d1, d2, d3)
            }

            if (spinElapsed >= spinDuration) {
                if (currentSpinWillWin) {
                    val combo = state.feverCombo + 1
                    nextDigits = Triple(targetDigit, targetDigit, targetDigit)
                    nextPhase = SpinPhase.JACKPOT_FEVER
                    nextFever = FEVER_DURATION_SEC
                    jackpotWon = true
                    state = state.copy(
                        feverCombo = combo,
                        bannerText = "$targetDigit-$targetDigit-$targetDigit FEVER!!",
                        bannerTimer = 3.2f
                    )
                } else {
                    val missCenter = ((targetDigit + 3) % 9) + 1
                    nextDigits = Triple(targetDigit, missCenter, if (currentSpinIsReach) targetDigit else ((targetDigit + 1) % 9) + 1)
                    nextPhase = SpinPhase.IDLE
                }
            }
        }

        state = state.copy(
            phase = nextPhase,
            reelDigits = nextDigits,
            feverTimeRemaining = nextFever,
            sakiBareFlash = nextFlash,
            bannerTimer = nextBannerTimer,
            bannerText = if (nextBannerTimer > 0f) state.bannerText else nextBannerText
        )

        // Pop next reserve automatically when idle
        if (state.phase == SpinPhase.IDLE && !state.isFeverActive && state.reserveCount > 0) {
            val isHot = (state.hotReserveFlags and 1) != 0
            state = state.copy(
                reserveCount = state.reserveCount - 1,
                hotReserveFlags = state.hotReserveFlags ushr 1
            )
            startNewSpin(isHot = isHot)
        }

        return GameLoopTriggers(
            jackpotWon = jackpotWon,
            reachStarted = reachStarted
        )
    }

    private fun startNewSpin(isHot: Boolean) {
        spinElapsed = 0f
        reelTickAccum = 0f
        // Hot (先バレ) spins have high ~45% win rate; normal spins ~10%
        currentSpinWillWin = if (isHot) (rng.nextFloat() < 0.45f) else (rng.nextFloat() < 0.10f)
        currentSpinIsReach = currentSpinWillWin || isHot || (rng.nextFloat() < 0.25f)
        spinDuration = if (currentSpinIsReach) 2.85f else 1.75f
        targetDigit = if (currentSpinWillWin) {
            listOf(7, 3, 7, 5, 7)[rng.nextInt(5)]
        } else {
            rng.nextInt(1, 10)
        }
        state = state.copy(phase = SpinPhase.SPINNING)
    }
}
