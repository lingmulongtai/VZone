package com.vzone.pachinko.game

import kotlin.random.Random

enum class MachineSpecMode(val label: String, val denomDesc: String, val normalWinProb: Float, val rushWinProb: Float) {
    PRACTICE("練習・激アツ", "1/18", 1f / 18f, 1f / 4.5f),
    ONIGAKARI_349("鬼がかり2 実機", "1/349", 1f / 349.9f, 1f / 32f)
}

enum class ReserveGrade(val label: String) {
    BLUE("青"),
    GREEN("緑"),
    RED("赤"),
    GOLD_ONI("鬼")
}

enum class SpinPhase {
    IDLE,
    SPINNING,
    PSEUDO_2,          // 擬似連 x2 (glass shatter!)
    PSEUDO_3,          // 擬似連 x3 鬼がかり!!
    SP_REACH_BATTLE,   // 白鯨攻略戦 / 鬼覚醒 SPリーチ
    PUSH_CLIMAX,       // 激押し PUSH ボタン待ち (落ちブル!)
    GIMMICK_CRASH,     // 巨大 3D 役物落下!! (0.9s detonation)
    BONUS_PAYOUT,      // 1500 / 3000 / 6000 BONUS (右打ちアタッカー開放!)
    RUSH_ST            // 鬼がかり RUSH (右打ち高速消化 ST 144回!)
}

data class GameCustomSettings(
    val specMode: MachineSpecMode = MachineSpecMode.PRACTICE,
    val sakiBareEnabled: Boolean = true,
    val ochiburuEnabled: Boolean = true
)

data class GameLoopState(
    val reserveCount: Int = 0,
    val reserveGrades: List<ReserveGrade> = emptyList(),
    val reelDigits: Triple<Int, Int, Int> = Triple(7, 7, 7),
    val reelScrollOffset: Float = 0f,         // 0..1 smooth vertical reel roll offset
    val phase: SpinPhase = SpinPhase.IDLE,
    val phaseElapsed: Float = 0f,
    val pseudoCount: Int = 1,                 // 1, 2, or 3
    val bonusTypeLabel: String = "",          // "1500 BONUS" / "鬼がかり 3000 BONUS" / "鬼がかり 6000 BONUS"
    val bonusTargetBalls: Int = 0,
    val bonusPaidBalls: Int = 0,
    val rushSpinsLeft: Int = 0,               // ST 144 countdown
    val feverCombo: Int = 0,
    val sakiBareFlash: Float = 0f,            // Physical crimson Po-kyuin lamp intensity (0..1)
    val glassShatterFlash: Float = 0f,        // Shatter burst timer (0..1)
    val gimmickDropProgress: Float = 0f,      // 0.0 = parked at top, 1.0 = SLAMMED DOWN across center!
    val shutterCloseProgress: Float = 0f,     // 0.0 = open wide, 1.0 = dual 3D shutters SLAMMED SHUT!
    val ochiburuDrop: Float = 0f,             // 0.0..1.0 physical 3D Crystal PUSH cap drop + tremor!
    val cameraShake: Float = 0f,              // 0..1 3D camera impact tremor!
    val pushPromptActive: Boolean = false,
    val pushCountdown: Float = 0f,            // 1.0 -> 0.0 countdown ring on PUSH button
    val denchuOpen: Boolean = false,          // Motorized right-highway Denchu (特図2) open state
    val denchuOpenTimer: Float = 0f,
    val attackerOpen: Boolean = false,        // Giant 58 mm motorized right-highway Attacker open state
    val vLampLit: Boolean = false,            // Bottom-right 3D Star V-Lamp confirmation glow
    val rightShootGuided: Boolean = false,
    val headlineText: String = "",
    val sublineText: String = "",
    val bannerText: String = "",
    val bannerTimer: Float = 0f
) {
    val isFeverActive: Boolean
        get() = phase == SpinPhase.GIMMICK_CRASH || phase == SpinPhase.BONUS_PAYOUT || phase == SpinPhase.RUSH_ST
    val isHotSpin: Boolean
        get() = phase == SpinPhase.PSEUDO_3 || phase == SpinPhase.SP_REACH_BATTLE || phase == SpinPhase.PUSH_CLIMAX
}

data class GameLoopTriggers(
    val sakiBareTriggered: Boolean = false,
    val glassShattered: Boolean = false,
    val reachStarted: Boolean = false,
    val reachTickProgress: Float = -1f,
    val pushPromptStarted: Boolean = false,
    val gimmickCrashed: Boolean = false,
    val jackpotWon: Boolean = false,
    val attackerRoundBonus: Int = 0
)

/**
 * Authentic modern Japanese pachinko state machine modeled directly on
 * "e Re:Zero Onigakari 2" (with Practice 1/18 mode & Authentic 1/349.9 spec):
 * - Heso entry queues 4 graded reserves -> instant "ポキューン!!" 先バレ alert on hot spins (~45% win!)
 * - Full buildup choreography: SPIN -> 擬似連 x2 (shatter) -> 擬似連 x3 (鬼がかり) -> 白鯨 SP リーチ
 *   -> interactive 激押し PUSH button (落ちブル!) -> Giant 3D Gimmick Crash + Camera Shake -> 1500/3000/6000 BONUS
 * - During BONUS & RUSH: motorized Right Attacker opens + "▶▶ 右打ち RUSH!! ▶▶" guides rapid-fire payout!
 */
class GameStateEngine(private val rng: Random = Random(0x565A)) {

    companion object {
        const val MAX_RESERVES = 4
        const val RUSH_ST_SPINS = 144
    }

    var settings: GameCustomSettings = GameCustomSettings()
    var state: GameLoopState = GameLoopState()
        private set

    private var currentWillWin = false
    private var currentMaxPseudo = 1
    private var currentHasSpReach = false
    private var currentBonusBalls = 1500
    private var currentEntersRush = true
    private var targetDigit = 7
    private var reelTickAccum = 0f
    private var rushSpinAccum = 0f
    private var bonusAutoTickAccum = 0f

    fun reset() {
        state = GameLoopState()
        currentWillWin = false
        currentMaxPseudo = 1
        currentHasSpReach = false
        reelTickAccum = 0f
        rushSpinAccum = 0f
        bonusAutoTickAccum = 0f
    }

    fun onHesoEntry(): GameLoopTriggers {
        val winProb = settings.specMode.normalWinProb
        val willWin = rng.nextFloat() < winProb
        // Authentic 先バレ: triggers on ~82% of wins and ~6% of misses -> ~40-50% thrilling expectation!
        val isSakiBare = settings.sakiBareEnabled && (
            if (willWin) rng.nextFloat() < 0.86f else rng.nextFloat() < 0.08f
        )
        val grade = when {
            willWin && isSakiBare && rng.nextFloat() < 0.45f -> ReserveGrade.GOLD_ONI
            isSakiBare -> ReserveGrade.RED
            willWin || rng.nextFloat() < 0.16f -> ReserveGrade.GREEN
            else -> ReserveGrade.BLUE
        }

        if (state.phase == SpinPhase.IDLE) {
            beginSpin(grade, preRolledWin = willWin, isHot = isSakiBare)
        } else if (state.reserveCount < MAX_RESERVES) {
            val nextGrades = state.reserveGrades + grade
            state = state.copy(
                reserveCount = nextGrades.size,
                reserveGrades = nextGrades
            )
        }

        if (isSakiBare) {
            state = state.copy(
                sakiBareFlash = 1.0f,
                headlineText = "ポキューン!! 先バレ発生!!",
                sublineText = "期待度 激アツ!!",
                bannerText = "先バレ!! ポキューン!!",
                bannerTimer = 1.8f
            )
        }
        return GameLoopTriggers(sakiBareTriggered = isSakiBare)
    }

    fun onVZoneDirectEntry(): GameLoopTriggers {
        // Authentic real-machine pacing: during an active GIMMICK_CRASH or BONUS_PAYOUT, extra V-Zone balls
        // rapidly advance the current BONUS round payout instead of stacking infinite instant crashes!
        if (state.phase == SpinPhase.GIMMICK_CRASH) {
            return GameLoopTriggers()
        }
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            return onAttackerEntry(2)
        }
        // Normal play or RUSH_ST -> Instant Giant 3D Gimmick Crash + 3000/6000 BONUS!!
        val is6000 = state.phase == SpinPhase.RUSH_ST || rng.nextFloat() < 0.35f
        val balls = if (is6000) 6000 else 3000
        return triggerGimmickCrashAndBonus(balls = balls, entersRush = true, digit = 7)
    }

    /** Called when player physically slams the Giant 3D PUSH button during PUSH_CLIMAX! */
    fun onPushButtonPressed(): GameLoopTriggers {
        if (state.phase != SpinPhase.PUSH_CLIMAX) return GameLoopTriggers()
        return resolvePushClimax()
    }

    /** Called when a right-shot steel ball passes the upper-right Through-Gate sensor! */
    fun onThroughGatePass(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        // Authentic pachinko普図: passing Through-Gate opens the motorized right-lane Denchu!
        val openDuration = when (state.phase) {
            SpinPhase.RUSH_ST -> 4.5f
            SpinPhase.BONUS_PAYOUT -> 2.5f
            else -> if (settings.specMode == MachineSpecMode.PRACTICE) 2.2f else 1.1f
        }
        state = state.copy(
            denchuOpen = true,
            denchuOpenTimer = maxOf(state.denchuOpenTimer, openDuration)
        )
        return GameLoopTriggers()
    }

    /** Called when right-shot steel balls enter the open motorized Right Denchu (特図2始動口)! */
    fun onDenchuEntry(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        if (state.phase == SpinPhase.RUSH_ST) {
            // Fast RUSH ST right-shooting lottery (25% 6000 BONUS / 75% 1500 BONUS on win!)
            val won = rng.nextFloat() < settings.specMode.rushWinProb
            if (won) {
                val is6000 = rng.nextFloat() < 0.25f
                return triggerGimmickCrashAndBonus(
                    balls = if (is6000) 6000 else 1500,
                    entersRush = true,
                    digit = if (is6000) 7 else 3
                )
            } else {
                val nextLeft = (state.rushSpinsLeft - count).coerceAtLeast(0)
                if (nextLeft <= 0) {
                    state = state.copy(
                        phase = SpinPhase.IDLE,
                        rushSpinsLeft = 0,
                        denchuOpen = false,
                        denchuOpenTimer = 0f,
                        attackerOpen = false,
                        vLampLit = false,
                        rightShootGuided = false,
                        headlineText = "鬼がかり RUSH 終了",
                        sublineText = "左打ちに戻してください",
                        bannerText = "RUSH 終了 · 左打ちへ",
                        bannerTimer = 2.0f
                    )
                } else {
                    state = state.copy(rushSpinsLeft = nextLeft)
                }
            }
            return GameLoopTriggers()
        }
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            return onAttackerEntry(count)
        }
        // Exploring right-shoot in Practice mode: Denchu entry triggers an exciting rapid right-lane spin!
        if (settings.specMode == MachineSpecMode.PRACTICE && state.phase == SpinPhase.IDLE) {
            return onHesoEntry()
        }
        return GameLoopTriggers()
    }

    /** Called when right-shot steel balls pour into the motorized Giant 58 mm Right Attacker during BONUS/RUSH! */
    fun onAttackerEntry(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            // Each Attacker entry awards a brisk chunk toward the 1500/3000/6000 BONUS counter
            val step = (state.bonusTargetBalls / 12).coerceAtLeast(125)
            val paid = (state.bonusPaidBalls + count * step).coerceAtMost(state.bonusTargetBalls)
            state = state.copy(
                bonusPaidBalls = paid,
                headlineText = "${state.bonusTypeLabel}",
                sublineText = "+${paid} / ${state.bonusTargetBalls} 発"
            )
            if (paid >= state.bonusTargetBalls) {
                finishBonusToRushOrNormal()
            }
            return GameLoopTriggers(attackerRoundBonus = count * 15)
        } else if (state.phase == SpinPhase.RUSH_ST) {
            return onDenchuEntry(count)
        }
        return GameLoopTriggers()
    }

    fun update(dt: Float): GameLoopTriggers {
        var glassShattered = false
        var reachStarted = false
        var reachTickProgress = -1f
        var pushPromptStarted = false
        var gimmickCrashed = false
        var jackpotWon = false

        val nextSakiFlash = (state.sakiBareFlash - dt * 0.95f).coerceAtLeast(0f)
        val nextShatter = (state.glassShatterFlash - dt * 2.2f).coerceAtLeast(0f)
        val nextShake = (state.cameraShake - dt * 2.4f).coerceAtLeast(0f)
        var nextBannerTimer = (state.bannerTimer - dt).coerceAtLeast(0f)
        var nextBannerText = if (nextBannerTimer <= 0f) "" else state.bannerText
        val nextDenchuTimer = (state.denchuOpenTimer - dt).coerceAtLeast(0f)
        val nextDenchuOpen = (state.phase == SpinPhase.RUSH_ST) || nextDenchuTimer > 0f

        var nextPhase = state.phase
        var nextElapsed = state.phaseElapsed + dt
        var nextDigits = state.reelDigits
        var nextScroll = (state.reelScrollOffset + dt * 6.5f) % 1.0f
        var nextPseudo = state.pseudoCount
        var nextGimmick = state.gimmickDropProgress
        var nextShutter = (state.shutterCloseProgress - dt * 4.5f).coerceAtLeast(0f)
        var nextOchiburu = (state.ochiburuDrop - dt * 3.0f).coerceAtLeast(0f)
        var nextPushActive = state.pushPromptActive
        var nextPushCountdown = state.pushCountdown
        var nextHeadline = state.headlineText
        var nextSubline = state.sublineText

        when (state.phase) {
            SpinPhase.IDLE -> {
                nextScroll = 0f
                nextGimmick = (nextGimmick - dt * 3.5f).coerceAtLeast(0f)
                if (state.reserveCount > 0) {
                    val nextGrade = state.reserveGrades.first()
                    val rem = state.reserveGrades.drop(1)
                    state = state.copy(reserveCount = rem.size, reserveGrades = rem)
                    val isHot = nextGrade == ReserveGrade.RED || nextGrade == ReserveGrade.GOLD_ONI
                    val winChance = when (nextGrade) {
                        ReserveGrade.GOLD_ONI -> 0.85f
                        ReserveGrade.RED -> 0.48f
                        ReserveGrade.GREEN -> 0.16f
                        ReserveGrade.BLUE -> settings.specMode.normalWinProb
                    }
                    beginSpin(nextGrade, preRolledWin = rng.nextFloat() < winChance, isHot = isHot)
                    return GameLoopTriggers()
                }
            }

            SpinPhase.SPINNING -> {
                nextGimmick = (nextGimmick - dt * 4.0f).coerceAtLeast(0f)
                reelTickAccum += dt
                if (reelTickAccum >= 0.055f) {
                    reelTickAccum = 0f
                    val d1 = if (nextElapsed > 0.55f) targetDigit else (nextDigits.first % 9) + 1
                    val d3 = if (nextElapsed > 0.90f) {
                        if (currentMaxPseudo >= 2 || currentHasSpReach) targetDigit else ((targetDigit + 2) % 9) + 1
                    } else (nextDigits.third % 9) + 1
                    val d2 = (nextDigits.second % 9) + 1
                    nextDigits = Triple(d1, d2, d3)
                }

                if (nextElapsed >= 1.15f) {
                    if (currentMaxPseudo >= 2) {
                        nextPhase = SpinPhase.PSEUDO_2
                        nextElapsed = 0f
                        nextPseudo = 2
                        glassShattered = true
                        nextHeadline = "擬似連 ×2"
                        nextSubline = "まだまだ続く!!"
                        nextBannerText = "擬似連 ×2!!"
                        nextBannerTimer = 1.1f
                        nextShutter = 1.0f
                        state = state.copy(glassShatterFlash = 1.0f, cameraShake = 0.55f)
                    } else if (currentHasSpReach) {
                        nextPhase = SpinPhase.SP_REACH_BATTLE
                        nextElapsed = 0f
                        reachStarted = true
                        nextHeadline = "白鯨攻略戦 SPリーチ"
                        nextSubline = "撃破で大当り!!"
                        nextBannerText = "SP リーチ!!"
                        nextBannerTimer = 1.3f
                    } else {
                        val missCenter = ((targetDigit + 3) % 9) + 1
                        nextDigits = Triple(targetDigit, missCenter, ((targetDigit + 1) % 9) + 1)
                        nextPhase = SpinPhase.IDLE
                        nextElapsed = 0f
                        nextHeadline = ""
                        nextSubline = ""
                    }
                }
            }

            SpinPhase.PSEUDO_2 -> {
                reelTickAccum += dt
                if (reelTickAccum >= 0.06f) {
                    reelTickAccum = 0f
                    nextDigits = Triple(targetDigit, (nextDigits.second % 9) + 1, targetDigit)
                }
                if (nextElapsed >= 1.05f) {
                    if (currentMaxPseudo >= 3) {
                        nextPhase = SpinPhase.PSEUDO_3
                        nextElapsed = 0f
                        nextPseudo = 3
                        glassShattered = true
                        nextHeadline = "擬似連 ×3 · 鬼がかり!!"
                        nextSubline = "激アツ覚醒!!"
                        nextBannerText = "擬似 ×3 鬼がかり!!"
                        nextBannerTimer = 1.2f
                        nextShutter = 1.0f
                        state = state.copy(glassShatterFlash = 1.0f, cameraShake = 0.78f)
                    } else {
                        nextPhase = SpinPhase.SP_REACH_BATTLE
                        nextElapsed = 0f
                        reachStarted = true
                        nextHeadline = "白鯨攻略戦 SPリーチ"
                        nextSubline = "運命の決戦!!"
                        nextBannerText = "白鯨攻略戦 SP!!"
                        nextBannerTimer = 1.4f
                    }
                }
            }

            SpinPhase.PSEUDO_3 -> {
                reelTickAccum += dt
                if (reelTickAccum >= 0.065f) {
                    reelTickAccum = 0f
                    nextDigits = Triple(targetDigit, (nextDigits.second % 9) + 1, targetDigit)
                }
                if (nextElapsed >= 1.10f) {
                    nextPhase = SpinPhase.SP_REACH_BATTLE
                    nextElapsed = 0f
                    reachStarted = true
                    nextHeadline = "鬼がかったやり方 SP!!"
                    nextSubline = "大チャンス到来!!"
                    nextBannerText = "鬼覚醒 SP リーチ!!"
                    nextBannerTimer = 1.5f
                }
            }

            SpinPhase.SP_REACH_BATTLE -> {
                val dur = 2.0f
                val ratio = (nextElapsed / dur).coerceIn(0f, 1f)
                val interval = 0.09f + ratio * 0.22f
                reelTickAccum += dt
                if (reelTickAccum >= interval) {
                    reelTickAccum = 0f
                    nextDigits = Triple(targetDigit, (nextDigits.second % 9) + 1, targetDigit)
                    reachTickProgress = ratio
                }
                if (nextElapsed >= dur) {
                    nextPhase = SpinPhase.PUSH_CLIMAX
                    nextElapsed = 0f
                    nextPushActive = true
                    nextPushCountdown = 1.0f
                    pushPromptStarted = true
                    nextHeadline = "一撃 PUSH!!"
                    nextSubline = "ボタンを押せ!!"
                    nextBannerText = "激押し PUSH!!"
                    nextBannerTimer = 2.2f
                    if (settings.ochiburuEnabled && currentWillWin) {
                        nextOchiburu = 1.0f
                        state = state.copy(cameraShake = 0.65f)
                    }
                }
            }

            SpinPhase.PUSH_CLIMAX -> {
                nextPushActive = true
                if (settings.ochiburuEnabled && currentWillWin) {
                    nextOchiburu = 1.0f
                }
                val pushWindow = 2.4f
                nextPushCountdown = (1f - nextElapsed / pushWindow).coerceIn(0f, 1f)
                nextDigits = Triple(targetDigit, ((targetDigit + 8) % 9) + 1, targetDigit)
                if (nextElapsed >= pushWindow) {
                    return resolvePushClimax()
                }
            }

            SpinPhase.GIMMICK_CRASH -> {
                nextPushActive = false
                // Spring slam down in first 0.14s, hold dramatic impact, then retract cleanly to showcase 3000/6000 BONUS!
                nextGimmick = (nextElapsed / 0.14f).coerceIn(0f, 1f)
                if (nextElapsed >= 1.15f) {
                    nextPhase = SpinPhase.BONUS_PAYOUT
                    nextElapsed = 0f
                    nextGimmick = 0.0f
                    state = state.copy(
                        phase = nextPhase,
                        phaseElapsed = 0f,
                        gimmickDropProgress = 0.0f,
                        attackerOpen = true,
                        rightShootGuided = true,
                        headlineText = state.bonusTypeLabel,
                        sublineText = "▶▶ 右打ちでアタッカーを狙え!! ▶▶"
                    )
                    return GameLoopTriggers()
                }
            }

            SpinPhase.BONUS_PAYOUT -> {
                nextGimmick = (nextGimmick - dt * 2.5f).coerceAtLeast(0f)
                // Gentle auto-progression fallback if player is admiring the spectacle (~10s max round)
                bonusAutoTickAccum += dt
                if (bonusAutoTickAccum >= 0.45f) {
                    bonusAutoTickAccum = 0f
                    val paid = (state.bonusPaidBalls + (state.bonusTargetBalls / 18).coerceAtLeast(80))
                        .coerceAtMost(state.bonusTargetBalls)
                    state = state.copy(
                        bonusPaidBalls = paid,
                        sublineText = "+${paid} / ${state.bonusTargetBalls} 発 · 右打ち!!"
                    )
                    if (paid >= state.bonusTargetBalls) {
                        finishBonusToRushOrNormal()
                        return GameLoopTriggers()
                    }
                }
            }

            SpinPhase.RUSH_ST -> {
                nextGimmick = (nextGimmick - dt * 3.0f).coerceAtLeast(0f)
                rushSpinAccum += dt
                if (rushSpinAccum >= 0.08f) {
                    rushSpinAccum = 0f
                    nextDigits = Triple(
                        (nextDigits.first % 9) + 1,
                        (nextDigits.second % 9) + 1,
                        (nextDigits.third % 9) + 1
                    )
                }
            }
        }

        state = state.copy(
            phase = nextPhase,
            phaseElapsed = nextElapsed,
            reelDigits = nextDigits,
            reelScrollOffset = nextScroll,
            pseudoCount = nextPseudo,
            gimmickDropProgress = nextGimmick,
            shutterCloseProgress = nextShutter,
            ochiburuDrop = nextOchiburu,
            denchuOpen = nextDenchuOpen,
            denchuOpenTimer = nextDenchuTimer,
            pushPromptActive = nextPushActive,
            pushCountdown = nextPushCountdown,
            sakiBareFlash = nextSakiFlash,
            glassShatterFlash = maxOf(nextShatter, state.glassShatterFlash - dt * 2.2f).coerceAtLeast(0f),
            cameraShake = maxOf(nextShake, state.cameraShake - dt * 2.4f).coerceAtLeast(0f),
            headlineText = nextHeadline,
            sublineText = nextSubline,
            bannerText = nextBannerText,
            bannerTimer = nextBannerTimer
        )

        return GameLoopTriggers(
            glassShattered = glassShattered,
            reachStarted = reachStarted,
            reachTickProgress = reachTickProgress,
            pushPromptStarted = pushPromptStarted,
            gimmickCrashed = gimmickCrashed,
            jackpotWon = jackpotWon
        )
    }

    private fun beginSpin(grade: ReserveGrade, preRolledWin: Boolean, isHot: Boolean) {
        currentWillWin = preRolledWin
        currentHasSpReach = currentWillWin || isHot || grade == ReserveGrade.GREEN || rng.nextFloat() < 0.14f
        currentMaxPseudo = when {
            currentWillWin && rng.nextFloat() < 0.72f -> 3
            currentWillWin || isHot -> 2
            currentHasSpReach && rng.nextFloat() < 0.45f -> 2
            else -> 1
        }
        // Authentic Onigakari 2 distribution: 10% 3000+RUSH, 45% 1500+RUSH, 45% 1500 normal (boosted in Practice)
        val roll = rng.nextFloat()
        currentBonusBalls = if (roll < 0.35f) 3000 else 1500
        currentEntersRush = (settings.specMode == MachineSpecMode.PRACTICE) || (roll < 0.55f)
        targetDigit = if (currentWillWin) {
            if (currentBonusBalls >= 3000) 7 else listOf(3, 5, 7)[rng.nextInt(3)]
        } else {
            rng.nextInt(1, 10)
        }
        reelTickAccum = 0f
        state = state.copy(
            phase = SpinPhase.SPINNING,
            phaseElapsed = 0f,
            pseudoCount = 1,
            pushPromptActive = false,
            headlineText = if (isHot) "鬼がかり先バレ変動!!" else "",
            sublineText = ""
        )
    }

    private fun resolvePushClimax(): GameLoopTriggers {
        return if (currentWillWin) {
            triggerGimmickCrashAndBonus(
                balls = currentBonusBalls,
                entersRush = currentEntersRush,
                digit = targetDigit
            )
        } else {
            val missCenter = ((targetDigit + 3) % 9) + 1
            state = state.copy(
                phase = SpinPhase.IDLE,
                phaseElapsed = 0f,
                pushPromptActive = false,
                reelDigits = Triple(targetDigit, missCenter, targetDigit),
                headlineText = "残念... 次回に期待!",
                sublineText = "",
                bannerText = "",
                bannerTimer = 0f
            )
            GameLoopTriggers()
        }
    }

    private fun triggerGimmickCrashAndBonus(balls: Int, entersRush: Boolean, digit: Int): GameLoopTriggers {
        currentEntersRush = entersRush
        val nextCombo = state.feverCombo + 1
        val label = when {
            balls >= 6000 -> "鬼がかり 6000 BONUS!!"
            balls >= 3000 -> "鬼がかり 3000 BONUS!!"
            else -> "1500 BONUS!!"
        }
        bonusAutoTickAccum = 0f
        state = state.copy(
            phase = SpinPhase.GIMMICK_CRASH,
            phaseElapsed = 0f,
            reelDigits = Triple(digit, digit, digit),
            feverCombo = nextCombo,
            bonusTypeLabel = label,
            bonusTargetBalls = balls,
            bonusPaidBalls = 0,
            pushPromptActive = false,
            gimmickDropProgress = 0.05f,
            shutterCloseProgress = 0.85f,
            ochiburuDrop = 0f,
            cameraShake = 1.0f,
            glassShatterFlash = 0.9f,
            denchuOpen = true,
            denchuOpenTimer = 4.0f,
            attackerOpen = true,
            vLampLit = balls >= 3000,
            rightShootGuided = true,
            headlineText = label,
            sublineText = if (nextCombo > 1) "${nextCombo}連チャン!! 脳が震える!!" else "巨大役物落下!! 大当り!!",
            bannerText = "$label",
            bannerTimer = 2.8f
        )
        return GameLoopTriggers(gimmickCrashed = true, jackpotWon = true)
    }

    private fun finishBonusToRushOrNormal() {
        if (currentEntersRush) {
            state = state.copy(
                phase = SpinPhase.RUSH_ST,
                phaseElapsed = 0f,
                rushSpinsLeft = RUSH_ST_SPINS,
                denchuOpen = true,
                denchuOpenTimer = 6.0f,
                attackerOpen = false,
                vLampLit = false,
                rightShootGuided = true,
                headlineText = "脳が震える RUSH 突入!!",
                sublineText = "右打ち継続 · ST ${RUSH_ST_SPINS}回 (25%で6000!)",
                bannerText = "鬼がかり RUSH 突入!!",
                bannerTimer = 2.4f
            )
        } else {
            state = state.copy(
                phase = SpinPhase.IDLE,
                phaseElapsed = 0f,
                denchuOpen = false,
                denchuOpenTimer = 0f,
                attackerOpen = false,
                vLampLit = false,
                rightShootGuided = false,
                headlineText = "BONUS 終了",
                sublineText = "左打ちに戻してください",
                bannerText = "左打ちに戻してください",
                bannerTimer = 2.0f
            )
        }
    }
}
