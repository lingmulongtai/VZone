package com.vzone.pachinko.game

import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class MachineSpecMode(val label: String, val denomDesc: String) {
    ONIGAKARI_349("実機スペック", "実機"),
    PRACTICE("練習・激アツ", "練習")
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
    PSEUDO_2,          // 擬似連 x2 (3D shutters + glass shatter!)
    PSEUDO_3,          // 擬似連 x3 鬼神覚醒!! (3D shutters + cut-in!)
    SP_REACH_BATTLE,   // 3-Act SPリーチ (導入タイトル → 中盤チャンスアップ → 最終決戦カットイン)
    PUSH_CLIMAX,       // 激押し / 連打 PUSH ボタン待ち (落ちブル!)
    NEAR_MISS_REVEAL,  // ±1コマ ニアミス余韻 (7-6-7 / 7-8-7) → ハズレ確定 OR 衝撃の復活大当り!!
    BLACKOUT_FREEZE,   // プチュン!! 1.75s 暗転フリーズ → 虹色爆発!
    /** プレミア全回転フリーズ — all 3 reels spin slowly in lockstep and lock 7-7-7 for top-tier jackpot + RUSH. */
    ZENKAITEN_FREEZE,
    GIMMICK_CRASH,     // 巨大 3D 役物落下!! (2.35s detonation)
    BONUS_UPGRADE,     // 1500 → 昇格!! → 3000 → 6000 → 超12000 BONUS ルーレット!
    BONUS_PAYOUT,      // 右打ち 58mm アタッカー開放!
    RUSH_ST            // 高速右打ち ST RUSH!
}

enum class SpReachArchetype {
    NORMAL_LONG,
    BATTLE_CLASH,
    STORY_CLIMAX
}

data class GameCustomSettings(
    val machineId: MachineId = MachineId.ONIGAKARI_2,
    val specMode: MachineSpecMode = MachineSpecMode.ONIGAKARI_349,
    val rushStyle: RushStyle = RushStyle.FAST_BLITZ,
    val sakiBareEnabled: Boolean = true,
    val ochiburuEnabled: Boolean = true,
    val bgmEnabled: Boolean = true,
    val sakiBareReliability: SakiBareReliability = SakiBareReliability.STANDARD_40
) {
    val machine: MachineDefinition get() = PachinkoMachineCatalog.byId(machineId)
    val normalWinProb: Float
        get() = if (specMode == MachineSpecMode.PRACTICE) machine.practiceNormalProb else machine.authenticNormalProb
    val rushWinProb: Float
        get() = if (specMode == MachineSpecMode.PRACTICE) machine.practiceRushProb else machine.authenticRushProb
    val specChipLabel: String
        get() = when {
            machineId.isHanemono && specMode == MachineSpecMode.PRACTICE -> "羽根V"
            machineId.isHanemono -> "物理V"
            specMode == MachineSpecMode.PRACTICE -> "1/${(1f / normalWinProb).roundToInt()}"
            else -> "実機"
        }
}

data class GameLoopState(
    val machineId: MachineId = MachineId.ONIGAKARI_2,
    val reserveCount: Int = 0,
    val reserveGrades: List<ReserveGrade> = emptyList(),
    val reelDigits: Triple<Int, Int, Int> = Triple(7, 7, 7),
    val reelScrollOffset: Float = 0f,
    val phase: SpinPhase = SpinPhase.IDLE,
    val phaseElapsed: Float = 0f,
    val pseudoCount: Int = 1,
    val bonusTypeLabel: String = "",
    val bonusTargetBalls: Int = 0,
    val bonusDisplayBalls: Int = 0,           // Animates during BONUS_UPGRADE (1500 -> 3000 -> 6000 -> 12000!)
    val bonusPaidBalls: Int = 0,
    val bonusRoundNow: Int = 0,
    val bonusRoundMax: Int = 10,
    val attackerBallCountInRound: Int = 0,    // Real-machine 10C round count (0..10 balls per round)
    val rushSpinsLeft: Int = 0,
    val feverCombo: Int = 0,
    val totalJackpots: Int = 0,
    val totalSpins: Int = 0,
    val hitHistoryIsRush: List<Boolean> = emptyList(), // Recent jackpot history dots for Overhead Data Lamp!
    val attackerCombo: Int = 0,               // Consecutive right-attacker entries for ascending chime pitch!
    val payoutPopSeq: Int = 0,                // Increments on every Attacker capture -> spawns floating "+15" FX
    val lastPayoutPopAmount: Int = 15,
    val sakiBareFlash: Float = 0f,            // Physical 3D Crystal PUSH Tower crimson explosion (0..1)
    val glassShatterFlash: Float = 0f,
    val cutInFlash: Float = 0f,               // Machine-specific 激アツ Cut-In (0..1)
    val fishSwarmProgress: Float = 0f,        // 0..1 Ocean Paradise 魚群予告 sweep across LCD!
    val blackoutAlpha: Float = 0f,            // 0..1 dramatic "プチュン!!" CRT blackout freeze
    val gimmickDropProgress: Float = 0f,      // 0 = parked at top crown, 1 = IMPACT DROP across center (then retracts cleanly!)
    val shutterCloseProgress: Float = 0f,     // 0 = wide open, 1 = 3D Dual Shutters SLAMMED SHUT!
    val ochiburuDrop: Float = 0f,             // 0..1 physical 3D Crystal PUSH cap drop + tremor!
    val cameraShake: Float = 0f,
    val pushPromptActive: Boolean = false,
    val pushIsMashMode: Boolean = false,      // true = 連打 PUSH gauge, false = 一撃 PUSH
    val pushMashGauge: Float = 0f,            // 0..1 gauge filling Blue -> Green -> Red -> Rainbow!
    val pushCountdown: Float = 0f,
    val denchuOpen: Boolean = false,
    val denchuOpenTimer: Float = 0f,
    val attackerOpen: Boolean = false,
    val vLampLit: Boolean = false,
    val rainbowStrobe: Boolean = false,       // 6000/9000/12000 mega-jackpot rainbow cabinet strobe!
    val rightShootGuided: Boolean = false,
    val leftShootWarningActive: Boolean = false,
    val leftShootWarningTimer: Float = 0f,
    val bgmMode: Int = 0,                     // 0=IDLE, 1=SP_BATTLE, 2=BONUS, 3=RUSH, 4=SILENCE_FREEZE
    val headlineText: String = "",
    val sublineText: String = "",
    val bannerText: String = "",
    val bannerTimer: Float = 0f,
    val isPracticeShowcase: Boolean = false,  // Codex P1: Prevents demo showcase from polluting real stats/trophies!
    val reserveUpgradeFlash: Float = 0f,      // Decays 1.0 -> 0.0 over ~0.65s on mid-spin 保留変化!
    val reserveUpgradedTo: ReserveGrade? = null,
    val spExpectationStars: Int = 0,          // 0 outside reach, 2..5 stars during PSEUDO_3 / SP_REACH_BATTLE / PUSH_CLIMAX
    val zenkaitenProgress: Float = 0f,        // 0..1 progress through ultra-premium 全回転フリーズ
    val reelStopMask: Int = 7,                // bit 0=Left, bit 1=Center, bit 2=Right stopped (0 -> 1 -> 5 -> 7)
    val reelBounceTimers: Triple<Float, Float, Float> = Triple(0f, 0f, 0f), // Decays 1.0 -> 0.0 over 0.22s on reel lock
    val spActStage: Int = 0,                  // 0 outside SP, 1=導入タイトル, 2=中盤チャンスアップ, 3=最終決戦カットイン
    val spTitleColorTier: Int = 0,            // 0=白, 1=赤, 2=金, 3=虹
    val chanceUpFlash: Float = 0f,            // Decays 1.0 -> 0.0 over 0.85s on mid-SP Chance-Up!
    val isRevivalReveal: Boolean = false,     // true during explosive 復活大当り beat!
    val stepUpLevel: Int = 0,                 // 0=none, 1=SU1 銀, 2=SU2 青, 3=SU3 赤, 4=SU4 金/虹
    val spArchetype: SpReachArchetype = SpReachArchetype.BATTLE_CLASH,
    val spBattleClashGauge: Float = 0.5f,     // 0f..1f dramatic oscillation during BATTLE_CLASH Act 2/3
    val spStoryCaption: String = "",          // Dramatic 1-line Japanese story/battle narrative caption per Act 1/2/3
    val bonusRoundTitle: String = "",         // Dynamic real-machine round title card inside BONUS_PAYOUT
    val bonusVStockCount: Int = 0             // Count of queued reserves ALREADY holding a pre-rolled win during BONUS_PAYOUT
) {
    val isFeverActive: Boolean
        get() = phase == SpinPhase.ZENKAITEN_FREEZE || phase == SpinPhase.GIMMICK_CRASH ||
            phase == SpinPhase.BONUS_UPGRADE || phase == SpinPhase.BONUS_PAYOUT ||
            phase == SpinPhase.RUSH_ST
    val isRightShootPhase: Boolean
        get() = phase == SpinPhase.BONUS_PAYOUT || phase == SpinPhase.RUSH_ST ||
            phase == SpinPhase.GIMMICK_CRASH || phase == SpinPhase.BONUS_UPGRADE ||
            phase == SpinPhase.BLACKOUT_FREEZE || phase == SpinPhase.ZENKAITEN_FREEZE
    val isHotSpin: Boolean
        get() = phase == SpinPhase.PSEUDO_3 || phase == SpinPhase.SP_REACH_BATTLE || phase == SpinPhase.PUSH_CLIMAX
}

data class GameLoopTriggers(
    val sakiBareTriggered: Boolean = false,
    val glassShattered: Boolean = false,
    val shutterSlammed: Boolean = false,
    val reachStarted: Boolean = false,
    val reachTickProgress: Float = -1f,
    val pushPromptStarted: Boolean = false,
    val pushMashProgress: Float = -1f,
    val blackoutTriggered: Boolean = false,
    val zenkaitenTriggered: Boolean = false,
    val gimmickCrashed: Boolean = false,
    val rainbowUpgradeStep: Boolean = false,
    val jackpotWon: Boolean = false,
    val throughGatePassed: Boolean = false,
    val leftShootWarningTriggered: Boolean = false,
    val attackerComboStep: Int = -1,
    val attackerRoundBonus: Int = 0,
    val creditPayoutBalls: Int = 0,           // Exact ball credits to add to real player 持ち玉!
    val reserveUpgraded: Boolean = false,
    val reserveUpgradeTier: Float = 0f,       // 0.33f (GREEN) / 0.67f (RED) / 1.0f (GOLD_ONI)
    val revivalTriggered: Boolean = false,
    val stepUpTriggeredLevel: Int = 0         // Emits 1..4 on the exact frame stepUpLevel escalates!
)

/**
 * Multi-Machine High-Dopamine Japanese Pachinko State Engine:
 * Supports 22 original VZone homage machines across 8 playfield architectures,
 * 先バレ (ポキューン!! with Bayesian reliability), ステップアップ予告 (SU1..SU4),
 * 変動中 保留変化, SP期待度★, 3系統SPリーチ (NORMAL_LONG / BATTLE_CLASH / STORY_CLIMAX),
 * 3D デュアルシャッター, 擬似連 x2/x3, 激アツ Cut-In,
 * 一撃 & 連打 PUSH (落ちブル!), プチュン!! Blackout Freeze, プレミア全回転フリーズ,
 * 1500→3000→6000→12000 BONUS Upgrade Roulette, ROUNDタイトル＆保留連 V-STOCK,
 * and Right-Shooting Highway (Through -> Denchu -> 58 mm Attacker -> RUSH ST)!
 */
class GameStateEngine(private val rng: Random = Random(0x565A)) {

    companion object {
        const val MAX_RESERVES = 4
        const val RUSH_ST_SPINS = 144
        const val BALLS_PER_ATTACKER_ROUND = 10
        const val LEFT_SHOOT_WARNING_DURATION_SEC = 2.6f
        const val BONUS_SAFETY_IDLE_GRACE_SEC = 1.2f
        const val RESERVE_UPGRADE_FLASH_DURATION_SEC = 0.65f
        const val REEL_BOUNCE_DURATION_SEC = 0.22f
        const val CHANCE_UP_FLASH_DURATION_SEC = 0.85f
        const val NORMAL_SPIN_DURATION_SEC = 1.45f
        const val PSEUDO_2_DURATION_SEC = 1.65f
        const val PSEUDO_3_DURATION_SEC = 2.05f
        const val SP_REACH_DURATION_SEC = 4.80f
        const val SP_NORMAL_LONG_DURATION_SEC = 3.20f
        const val SP_BATTLE_CLASH_DURATION_SEC = 4.80f
        const val SP_STORY_CLIMAX_DURATION_SEC = 5.60f
        const val SP_NORMAL_LONG_EVOLVE_SEC = 1.60f
        const val SP_ACT1_END_SEC = 1.50f
        const val SP_ACT2_END_SEC = 3.30f
        const val NEAR_MISS_DURATION_SEC = 1.35f
        const val REVIVAL_LINGER_DURATION_SEC = 1.08f
        const val BLACKOUT_FREEZE_DURATION_SEC = 1.75f
        const val ZENKAITEN_FREEZE_DURATION_SEC = 4.40f
        const val GIMMICK_CRASH_DURATION_SEC = 2.35f
        const val BONUS_UPGRADE_STEP_DURATION_SEC = 1.15f
        const val BGM_IDLE = 0
        const val BGM_SP_BATTLE = 1
        const val BGM_BONUS = 2
        const val BGM_RUSH = 3
        const val BGM_SILENCE_FREEZE = 4

        private val RIGHT_SHOOT_ALLOWED_PHASES = setOf(
            SpinPhase.BONUS_PAYOUT,
            SpinPhase.RUSH_ST,
            SpinPhase.GIMMICK_CRASH,
            SpinPhase.BONUS_UPGRADE,
            SpinPhase.BLACKOUT_FREEZE,
            SpinPhase.ZENKAITEN_FREEZE
        )
    }

    var settings: GameCustomSettings = GameCustomSettings()
    var state: GameLoopState = GameLoopState()
        private set

    private var currentWillWin = false
    private var currentIsHot = false
    private var currentSpinGrade: ReserveGrade = ReserveGrade.BLUE
    private var upgradedThisSpin = false
    private var currentStartedShortened = false
    private var currentWillBlackout = false
    private var currentMaxPseudo = 1
    private var currentHasSpReach = false
    private var currentBonusBalls = 1500
    private var currentEntersRush = true
    private var currentUpgradeStep = 0
    private var upgradeStepTimer = 0f
    private var targetDigit = 7
    private var lockedRightDigit = 7
    private var nearMissCenterDigit = 6
    private var currentWillRevive = false
    private var currentOchiburuActive = false
    private var spAct2Triggered = false
    private var spAct3Triggered = false
    private var spAct2ChanceUpFired = false
    private var currentTargetStepUp = 0
    private var currentNormalLongWillEvolve = false
    private var normalLongEvolved = false
    private var fishSwarmFiredThisSpin = false
    private var reelTickAccum = 0f
    private var rushSpinAccum = 0f
    private var bonusIdleAccum = 0f
    private var bonusAutoTickAccum = 0f
    // Codex P0-3: Store exact pre-rolled win outcome per reserve orb so authentic probabilities NEVER inflate!
    private val reserveOutcomes = ArrayDeque<Boolean>()

    fun reset() {
        state = GameLoopState(machineId = settings.machineId)
        reserveOutcomes.clear()
        currentWillWin = false
        currentIsHot = false
        currentSpinGrade = ReserveGrade.BLUE
        upgradedThisSpin = false
        currentStartedShortened = false
        currentWillBlackout = false
        currentMaxPseudo = 1
        currentHasSpReach = false
        currentUpgradeStep = 0
        upgradeStepTimer = 0f
        targetDigit = 7
        lockedRightDigit = 7
        nearMissCenterDigit = 6
        currentWillRevive = false
        currentOchiburuActive = false
        spAct2Triggered = false
        spAct3Triggered = false
        spAct2ChanceUpFired = false
        currentTargetStepUp = 0
        currentNormalLongWillEvolve = false
        normalLongEvolved = false
        fishSwarmFiredThisSpin = false
        reelTickAccum = 0f
        rushSpinAccum = 0f
        bonusIdleAccum = 0f
        bonusAutoTickAccum = 0f
    }

    /** Updates custom settings and resets buffered reserves/active spins whenever specMode changes! */
    fun updateSettings(next: GameCustomSettings) {
        val specChanged = settings.specMode != next.specMode
        val machineChanged = settings.machineId != next.machineId
        settings = next
        if (machineChanged) {
            selectMachine(next.machineId)
        } else if (specChanged) {
            reset()
        }
    }

    fun selectMachine(machineId: MachineId) {
        if (settings.machineId == machineId && state.machineId == machineId) return
        settings = settings.copy(machineId = machineId)
        reset()
    }

    /** Practice Mode helper: immediately queues a guaranteed high-dopamine buildup so beginners can practice PUSH & Right-Shooting! */
    fun triggerPracticeHotShowcase(): GameLoopTriggers {
        if (settings.specMode != MachineSpecMode.PRACTICE) return GameLoopTriggers()
        val m = settings.machine
        val topTier = m.bonusTiers.last()
        currentWillWin = true
        currentIsHot = true
        currentSpinGrade = ReserveGrade.RED
        upgradedThisSpin = false
        currentStartedShortened = false
        currentWillBlackout = true
        currentHasSpReach = true
        currentMaxPseudo = 3
        currentBonusBalls = topTier
        currentEntersRush = true
        targetDigit = 7
        lockedRightDigit = 7
        currentWillRevive = false
        currentOchiburuActive = false
        spAct2Triggered = false
        spAct3Triggered = false
        spAct2ChanceUpFired = false
        currentTargetStepUp = 4
        currentNormalLongWillEvolve = false
        normalLongEvolved = false
        fishSwarmFiredThisSpin = m.hasFishSwarm
        reelTickAccum = 0f
        reserveOutcomes.clear()
        repeat(4) { reserveOutcomes.addLast(rng.nextFloat() < settings.normalWinProb) }
        state = state.copy(
            machineId = m.id,
            phase = SpinPhase.PSEUDO_3,
            phaseElapsed = 0f,
            pseudoCount = 3,
            totalSpins = state.totalSpins + 1,
            reserveCount = 4,
            reserveGrades = listOf(ReserveGrade.RED, ReserveGrade.GREEN, ReserveGrade.BLUE, ReserveGrade.BLUE),
            reelDigits = Triple(7, 3, 7),
            reelStopMask = 5,
            reelBounceTimers = Triple(0f, 0f, 0f),
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spArchetype = SpReachArchetype.BATTLE_CLASH,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            sakiBareFlash = 1.0f,
            cutInFlash = 1.0f,
            fishSwarmProgress = if (m.hasFishSwarm) 0.02f else 0f,
            shutterCloseProgress = 1.0f,
            glassShatterFlash = 0.9f,
            cameraShake = 0.72f,
            bgmMode = BGM_SP_BATTLE,
            headlineText = m.sakiBareCallout,
            sublineText = m.cutInCallout,
            bannerText = m.sakiBareCallout,
            bannerTimer = 1.8f,
            isPracticeShowcase = true,
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 4
        )
        return GameLoopTriggers(sakiBareTriggered = true, shutterSlammed = true, glassShattered = true)
    }

    /** Practice Mode helper: triggers the ultra-premium 全回転フリーズ showcase without polluting lifetime stats/trophies. */
    fun triggerPracticeZenkaitenShowcase(): GameLoopTriggers {
        if (settings.specMode != MachineSpecMode.PRACTICE) return GameLoopTriggers()
        val m = settings.machine
        currentWillWin = true
        currentIsHot = true
        currentSpinGrade = ReserveGrade.GOLD_ONI
        upgradedThisSpin = false
        currentStartedShortened = false
        currentWillBlackout = false
        currentHasSpReach = false
        currentMaxPseudo = 1
        currentBonusBalls = m.bonusTiers.last()
        currentEntersRush = true
        targetDigit = 7
        lockedRightDigit = 7
        currentWillRevive = false
        currentOchiburuActive = false
        spAct2Triggered = false
        spAct3Triggered = false
        spAct2ChanceUpFired = false
        currentTargetStepUp = 0
        currentNormalLongWillEvolve = false
        normalLongEvolved = false
        fishSwarmFiredThisSpin = false
        reelTickAccum = 0f
        state = state.copy(
            machineId = m.id,
            isPracticeShowcase = true
        )
        return beginZenkaitenFreeze(balls = currentBonusBalls, digit = 7)
    }

    fun onHesoEntry(): GameLoopTriggers {
        val m = settings.machine
        // Authentic Hanemono (羽根モノ): 1-Chucker opens the mechanical wings in C++ physics!
        // NEVER run a fake Digipachi RNG jackpot lottery from Heso — ONLY physical 3-Hole Kruun V-Zone wins!
        if (m.id.isHanemono) {
            if (state.phase == SpinPhase.IDLE) {
                val isGoldTower = m.id == MachineId.GOLD_TOWER_DESTINY
                state = state.copy(
                    totalSpins = state.totalSpins + 1,
                    headlineText = if (isGoldTower) "ゲート通過!! 2段クルーン突入!!" else "1チャッカー!! 羽根開放!!",
                    sublineText = if (isGoldTower) {
                        "上段3穴→下段3穴を突破し一撃6000発Vを狙え!"
                    } else {
                        "機械羽根から3穴クルーン・V入賞を狙え!"
                    },
                    bannerText = if (isGoldTower) "2段クルーン一発Vを狙え!!" else "羽根開放!! クルーンVを狙え!",
                    bannerTimer = 1.4f
                )
            } else {
                state = state.copy(totalSpins = state.totalSpins + 1)
            }
            return GameLoopTriggers()
        }

        // Real-machine overflow guard: when spinning with 4 reserves full, ignore extra entry (no phantom saki-bare).
        if (state.phase != SpinPhase.IDLE && state.reserveCount >= MAX_RESERVES) {
            return GameLoopTriggers()
        }

        // Compute exact base lottery outcome FIRST so win probability is strictly invariant under SakiBareReliability!
        val winProb = settings.normalWinProb
        val willWin = rng.nextFloat() < winProb
        val isSakiBare = if (settings.sakiBareEnabled) {
            if (willWin) {
                val truePositiveRate = when (settings.sakiBareReliability) {
                    SakiBareReliability.STANDARD_40 -> 0.82f
                    SakiBareReliability.HOT_90 -> 0.90f
                    SakiBareReliability.CERTAIN_100 -> 0.96f
                }
                rng.nextFloat() < truePositiveRate
            } else {
                val odds = winProb / (1f - winProb).coerceAtLeast(0.0001f)
                val falsePositiveRate = when (settings.sakiBareReliability) {
                    SakiBareReliability.CERTAIN_100 -> 0.0f
                    SakiBareReliability.HOT_90 -> (odds * 0.10f).coerceIn(0f, 0.35f)
                    SakiBareReliability.STANDARD_40 -> (odds * (0.82f * 0.60f / 0.40f)).coerceIn(0f, 0.45f)
                }
                falsePositiveRate > 0f && rng.nextFloat() < falsePositiveRate
            }
        } else {
            false
        }
        val grade = when {
            willWin && isSakiBare && (
                settings.sakiBareReliability == SakiBareReliability.CERTAIN_100 ||
                    rng.nextFloat() < 0.50f
                ) -> ReserveGrade.GOLD_ONI
            isSakiBare -> ReserveGrade.RED
            willWin || rng.nextFloat() < 0.18f -> ReserveGrade.GREEN
            else -> ReserveGrade.BLUE
        }

        if (state.phase == SpinPhase.IDLE) {
            state = state.copy(isPracticeShowcase = false)
            beginSpin(grade, preRolledWin = willWin, isHot = isSakiBare, reservesAtStart = 0)
        } else {
            reserveOutcomes.addLast(willWin)
            val nextGrades = state.reserveGrades + grade
            val nextVStock = if (state.phase == SpinPhase.BONUS_PAYOUT) countQueuedWinningReserves() else state.bonusVStockCount
            val nextRoundTitle = if (state.phase == SpinPhase.BONUS_PAYOUT) {
                computeBonusRoundTitle(state.bonusRoundNow, state.bonusRoundMax, nextVStock)
            } else {
                state.bonusRoundTitle
            }
            state = state.copy(
                reserveCount = nextGrades.size,
                reserveGrades = nextGrades,
                bonusVStockCount = nextVStock,
                bonusRoundTitle = nextRoundTitle
            )
        }

        if (isSakiBare) {
            val reliabilitySubline = when (settings.sakiBareReliability) {
                SakiBareReliability.CERTAIN_100 -> "大当り濃厚!! (信頼度 100%)"
                SakiBareReliability.HOT_90 -> "極熱先バレ!! (信頼度 90%)"
                SakiBareReliability.STANDARD_40 -> "期待度 激アツ!! (信頼度 40%)"
            }
            state = state.copy(
                sakiBareFlash = 1.0f,
                headlineText = m.sakiBareCallout,
                sublineText = reliabilitySubline,
                bannerText = m.sakiBareCallout,
                bannerTimer = 1.8f
            )
        }
        return GameLoopTriggers(sakiBareTriggered = isSakiBare)
    }

    /** Called when a physical steel ball enters the 3-Hole Kruun on Hanemono! */
    fun onKruunEntry(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        val m = settings.machine
        if (m.id.isHanemono && state.phase == SpinPhase.RUSH_ST) {
            val consumed = count.coerceAtMost(state.rushSpinsLeft)
            val nextLeft = (state.rushSpinsLeft - count).coerceAtLeast(0)
            if (nextLeft <= 0) {
                state = state.copy(
                    phase = SpinPhase.IDLE,
                    feverCombo = 0,
                    rushSpinsLeft = 0,
                    totalSpins = state.totalSpins + consumed,
                    reelStopMask = 7,
                    denchuOpen = false,
                    denchuOpenTimer = 0f,
                    attackerOpen = false,
                    vLampLit = false,
                    rainbowStrobe = false,
                    rightShootGuided = false,
                    bgmMode = BGM_IDLE,
                    headlineText = "${m.rushTitle} 終了",
                    sublineText = "通常開放へ · 1/2チャッカーを狙え!",
                    bannerText = "羽根RUSH 終了",
                    bannerTimer = 2.0f
                )
            } else {
                state = state.copy(
                    rushSpinsLeft = nextLeft,
                    totalSpins = state.totalSpins + count,
                    sublineText = "羽根開放チャンス 残${nextLeft}回 · V入賞で16R継続!!"
                )
            }
        }
        return GameLoopTriggers()
    }

    fun onVZoneDirectEntry(): GameLoopTriggers {
        if (state.phase == SpinPhase.GIMMICK_CRASH || state.phase == SpinPhase.BLACKOUT_FREEZE ||
            state.phase == SpinPhase.ZENKAITEN_FREEZE || state.phase == SpinPhase.BONUS_UPGRADE
        ) {
            return GameLoopTriggers()
        }
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            return onAttackerEntry(2)
        }
        val tiers = settings.machine.bonusTiers
        val balls = when {
            settings.machineId == MachineId.GOLD_TOWER_DESTINY -> tiers.first().coerceAtLeast(6000)
            state.phase == SpinPhase.RUSH_ST -> tiers.last()
            else -> tiers[minOf(1, tiers.lastIndex)]
        }
        state = state.copy(isPracticeShowcase = false)
        return triggerGimmickCrashAndBonus(balls = balls, entersRush = true, digit = 7)
    }

    /** Called when player taps/mashes the physical 3D Crystal PUSH Tower! */
    fun onPushButtonPressed(): GameLoopTriggers {
        if (state.phase != SpinPhase.PUSH_CLIMAX) return GameLoopTriggers()
        if (state.pushIsMashMode) {
            val nextGauge = (state.pushMashGauge + 0.24f).coerceAtMost(1f)
            state = state.copy(
                pushMashGauge = nextGauge,
                cameraShake = maxOf(state.cameraShake, 0.35f)
            )
            if (nextGauge >= 1f) {
                return resolvePushClimax()
            }
            return GameLoopTriggers(pushMashProgress = nextGauge)
        }
        return resolvePushClimax()
    }

    /**
     * Real-machine normal-play guard: warns the player ("左打ちに戻してください") whenever
     * right-shooting is detected during normal Digipachi play, throttled so audio chimes once per window.
     */
    fun onRightShootDetectedInNormalPlay(): GameLoopTriggers {
        if (settings.machineId.isHanemono || state.phase in RIGHT_SHOOT_ALLOWED_PHASES) {
            return GameLoopTriggers()
        }
        val wasAlreadyActive = state.leftShootWarningActive
        state = state.copy(
            leftShootWarningActive = true,
            leftShootWarningTimer = LEFT_SHOOT_WARNING_DURATION_SEC
        )
        return GameLoopTriggers(leftShootWarningTriggered = !wasAlreadyActive)
    }

    /** Called when a right-shot steel ball passes the upper-right Through-Gate sensor! */
    fun onThroughGatePass(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        return when (state.phase) {
            SpinPhase.RUSH_ST -> {
                state = state.copy(
                    denchuOpen = true,
                    denchuOpenTimer = maxOf(state.denchuOpenTimer, 4.5f),
                    attackerOpen = false,
                    leftShootWarningActive = false,
                    leftShootWarningTimer = 0f
                )
                GameLoopTriggers(throughGatePassed = true)
            }
            SpinPhase.BONUS_PAYOUT,
            SpinPhase.GIMMICK_CRASH,
            SpinPhase.BONUS_UPGRADE,
            SpinPhase.BLACKOUT_FREEZE,
            SpinPhase.ZENKAITEN_FREEZE -> {
                // Real-machine BONUS discipline: keep Denchu CLOSED so balls pour cleanly into the Giant Attacker!
                state = state.copy(
                    denchuOpen = false,
                    denchuOpenTimer = 0f,
                    leftShootWarningActive = false,
                    leftShootWarningTimer = 0f
                )
                GameLoopTriggers(throughGatePassed = true)
            }
            else -> {
                // Normal play: NEVER open Denchu for free right-shoot farming; warn player to return to left-shooting!
                state = state.copy(
                    denchuOpen = false,
                    denchuOpenTimer = 0f
                )
                val warn = onRightShootDetectedInNormalPlay()
                warn.copy(throughGatePassed = true)
            }
        }
    }

    /** Called when right-shot steel balls enter the open motorized Right Denchu (特図2始動口)! */
    fun onDenchuEntry(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        val m = settings.machine
        if (state.phase == SpinPhase.RUSH_ST) {
            // Codex P0-4: Evaluate each Denchu entry individually so ST100 guarantees 100 exact lotteries!
            var spinsConsumed = 0
            var left = state.rushSpinsLeft
            repeat(count) {
                if (left <= 0) return@repeat
                spinsConsumed++
                left--
                if (rng.nextFloat() < settings.rushWinProb) {
                    state = state.copy(
                        rushSpinsLeft = left,
                        totalSpins = state.totalSpins + spinsConsumed
                    )
                    val roll = rng.nextFloat()
                    val balls = if (m.bonusTiers.size >= 4) {
                        when {
                            roll < 0.14f -> m.bonusTiers[3]
                            roll < 0.36f -> m.bonusTiers[2]
                            roll < 0.64f -> m.bonusTiers[1]
                            else -> m.bonusTiers[0]
                        }
                    } else {
                        when {
                            roll < 0.14f -> m.bonusTiers.last()
                            roll < 0.42f -> m.bonusTiers[(m.bonusTiers.size - 2).coerceAtLeast(0)]
                            else -> m.bonusTiers.first()
                        }
                    }
                    val useBlackout = balls >= 6000 && rng.nextFloat() < 0.55f
                    return if (useBlackout) {
                        beginBlackoutFreeze(balls = balls, entersRush = true, digit = 7)
                    } else {
                        triggerGimmickCrashAndBonus(balls = balls, entersRush = true, digit = if (balls >= 3000) 7 else 3)
                    }
                }
            }
            if (left <= 0) {
                state = state.copy(
                    phase = SpinPhase.IDLE,
                    feverCombo = 0,
                    rushSpinsLeft = 0,
                    totalSpins = state.totalSpins + spinsConsumed,
                    reelStopMask = 7,
                    denchuOpen = false,
                    denchuOpenTimer = 0f,
                    attackerOpen = false,
                    vLampLit = false,
                    rainbowStrobe = false,
                    rightShootGuided = false,
                    bgmMode = BGM_IDLE,
                    headlineText = "${m.rushTitle} 終了",
                    sublineText = "左打ちに戻してください",
                    bannerText = "RUSH 終了 · 左打ちへ",
                    bannerTimer = 2.0f
                )
            } else {
                state = state.copy(
                    rushSpinsLeft = left,
                    totalSpins = state.totalSpins + spinsConsumed
                )
            }
            return GameLoopTriggers()
        }
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            // Real-machine BONUS discipline: Denchu stays closed during BONUS_PAYOUT.
            return GameLoopTriggers()
        }
        return onRightShootDetectedInNormalPlay()
    }

    /** Called when right-shot steel balls pour into the Giant 58 mm Right Attacker! */
    fun onAttackerEntry(count: Int): GameLoopTriggers {
        if (count <= 0) return GameLoopTriggers()
        if (state.phase == SpinPhase.BONUS_PAYOUT) {
            bonusIdleAccum = 0f
            bonusAutoTickAccum = 0f
            val maxR = state.bonusRoundMax.coerceAtLeast(1)
            val totalSlots = (maxR * BALLS_PER_ATTACKER_ROUND).coerceAtLeast(1)
            val basePerBall = (state.bonusTargetBalls / totalSlots).coerceAtLeast(1)
            val prevPaid = state.bonusPaidBalls
            var paid = prevPaid
            var roundNow = state.bonusRoundNow.coerceIn(1, maxR)
            var inRound = state.attackerBallCountInRound.coerceIn(0, BALLS_PER_ATTACKER_ROUND)

            repeat(count) {
                if (paid >= state.bonusTargetBalls) return@repeat
                inRound++
                if (inRound >= BALLS_PER_ATTACKER_ROUND) {
                    if (roundNow >= maxR) {
                        // Final count of final round: settle any rounding remainder exactly!
                        paid = state.bonusTargetBalls
                        inRound = BALLS_PER_ATTACKER_ROUND
                    } else {
                        roundNow++
                        inRound = 0
                        val roundTarget = (state.bonusTargetBalls.toLong() * (roundNow - 1) / maxR).toInt()
                        paid = maxOf(paid + basePerBall, roundTarget).coerceAtMost(state.bonusTargetBalls)
                    }
                } else {
                    paid = (paid + basePerBall).coerceAtMost(state.bonusTargetBalls)
                }
            }

            val creditGain = (paid - prevPaid).coerceAtLeast(0)
            val nextCombo = (state.attackerCombo + count).coerceAtMost(15)
            val vStockCount = countQueuedWinningReserves()
            val roundTitle = computeBonusRoundTitle(roundNow, maxR, vStockCount)
            state = state.copy(
                bonusPaidBalls = paid,
                bonusRoundNow = roundNow,
                attackerBallCountInRound = inRound,
                attackerCombo = nextCombo,
                bonusVStockCount = vStockCount,
                bonusRoundTitle = roundTitle,
                denchuOpen = false,
                denchuOpenTimer = 0f,
                attackerOpen = true,
                payoutPopSeq = state.payoutPopSeq + 1,
                lastPayoutPopAmount = creditGain.coerceAtLeast(basePerBall),
                headlineText = state.bonusTypeLabel,
                sublineText = "ROUND $roundNow/$maxR ($inRound/${BALLS_PER_ATTACKER_ROUND}C) · +${paid} / ${state.bonusTargetBalls} 発"
            )
            if (paid >= state.bonusTargetBalls) {
                finishBonusToRushOrNormal()
            }
            return GameLoopTriggers(
                attackerComboStep = nextCombo,
                attackerRoundBonus = count * 15,
                creditPayoutBalls = creditGain
            )
        } else if (state.phase == SpinPhase.RUSH_ST) {
            return onDenchuEntry(count)
        }
        return GameLoopTriggers()
    }

    fun update(dt: Float): GameLoopTriggers {
        val m = settings.machine
        var glassShattered = false
        var shutterSlammed = false
        var reachStarted = false
        var reachTickProgress = -1f
        var pushPromptStarted = false
        var blackoutTriggered = false
        var gimmickCrashed = false
        var rainbowUpgradeStep = false
        var jackpotWon = false
        var creditPayoutBalls = 0
        var reserveUpgraded = false
        var reserveUpgradeTier = 0f
        var stepUpTriggeredLevel = 0

        val nextSakiFlash = (state.sakiBareFlash - dt * 0.90f).coerceAtLeast(0f)
        var nextShatter = (state.glassShatterFlash - dt * 2.2f).coerceAtLeast(0f)
        var nextCutIn = (state.cutInFlash - dt * 1.15f).coerceAtLeast(0f)
        var nextChanceUpFlash = (state.chanceUpFlash - dt / CHANCE_UP_FLASH_DURATION_SEC).coerceAtLeast(0f)
        var nextBounceL = (state.reelBounceTimers.first - dt / REEL_BOUNCE_DURATION_SEC).coerceAtLeast(0f)
        var nextBounceC = (state.reelBounceTimers.second - dt / REEL_BOUNCE_DURATION_SEC).coerceAtLeast(0f)
        var nextBounceR = (state.reelBounceTimers.third - dt / REEL_BOUNCE_DURATION_SEC).coerceAtLeast(0f)
        var nextReelStopMask = state.reelStopMask
        var nextSpActStage = state.spActStage
        var nextSpTitleColorTier = state.spTitleColorTier
        var nextIsRevivalReveal = state.isRevivalReveal
        var nextStepUpLevel = state.stepUpLevel
        var nextSpArchetype = state.spArchetype
        var nextSpBattleClashGauge = state.spBattleClashGauge
        var nextSpStoryCaption = state.spStoryCaption
        var nextBonusRoundTitle = state.bonusRoundTitle
        var nextBonusVStockCount = state.bonusVStockCount
        var nextReserveUpgradeFlash = (state.reserveUpgradeFlash - dt / RESERVE_UPGRADE_FLASH_DURATION_SEC).coerceAtLeast(0f)
        var nextReserveUpgradedTo = if (nextReserveUpgradeFlash > 0f) state.reserveUpgradedTo else null
        var nextReserveGrades = state.reserveGrades
        var nextSpExpectationStars = state.spExpectationStars
        var nextFishSwarm = if (state.fishSwarmProgress > 0f) {
            val f = state.fishSwarmProgress + dt * 0.62f
            if (f >= 1.0f) 0f else f
        } else 0f
        var nextShake = (state.cameraShake - dt * 2.3f).coerceAtLeast(0f)
        var nextBannerTimer = (state.bannerTimer - dt).coerceAtLeast(0f)
        var nextBannerText = if (nextBannerTimer <= 0f) "" else state.bannerText
        val isRightBonusPhase = state.phase == SpinPhase.BONUS_PAYOUT ||
            state.phase == SpinPhase.GIMMICK_CRASH ||
            state.phase == SpinPhase.BONUS_UPGRADE ||
            state.phase == SpinPhase.BLACKOUT_FREEZE ||
            state.phase == SpinPhase.ZENKAITEN_FREEZE
        val nextDenchuTimer = if (isRightBonusPhase) 0f else (state.denchuOpenTimer - dt).coerceAtLeast(0f)
        val nextDenchuOpen = (state.phase == SpinPhase.RUSH_ST) || (!isRightBonusPhase && nextDenchuTimer > 0f)
        val nextLeftWarnTimer = if (state.phase in RIGHT_SHOOT_ALLOWED_PHASES) {
            0f
        } else {
            (state.leftShootWarningTimer - dt).coerceAtLeast(0f)
        }
        val nextLeftWarnActive = nextLeftWarnTimer > 0f && state.phase !in RIGHT_SHOOT_ALLOWED_PHASES

        var nextPhase = state.phase
        var nextElapsed = state.phaseElapsed + dt
        var nextDigits = state.reelDigits
        var nextScroll = (state.reelScrollOffset + dt * 6.8f) % 1.0f
        var nextPseudo = state.pseudoCount
        var nextGimmick = state.gimmickDropProgress
        var nextShutter = (state.shutterCloseProgress - dt * 4.2f).coerceAtLeast(0f)
        var nextOchiburu = (state.ochiburuDrop - dt * 3.0f).coerceAtLeast(0f)
        var nextBlackout = (state.blackoutAlpha - dt * 4.0f).coerceAtLeast(0f)
        var nextZenkaitenProgress = 0f
        var nextRainbowStrobe = state.rainbowStrobe
        var nextPushActive = state.pushPromptActive
        var nextPushCountdown = state.pushCountdown
        var nextHeadline = state.headlineText
        var nextSubline = state.sublineText
        var nextBgm = state.bgmMode

        when (state.phase) {
            SpinPhase.IDLE -> {
                nextScroll = 0f
                nextBgm = BGM_IDLE
                nextReelStopMask = 7
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                nextIsRevivalReveal = false
                nextStepUpLevel = 0
                nextSpArchetype = SpReachArchetype.BATTLE_CLASH
                nextSpBattleClashGauge = 0.5f
                nextSpStoryCaption = ""
                nextBonusRoundTitle = ""
                nextBonusVStockCount = 0
                nextGimmick = (nextGimmick - dt * 3.5f).coerceAtLeast(0f)
                if (state.reserveCount > 0) {
                    val reservesAtStart = state.reserveCount
                    val nextGrade = state.reserveGrades.first()
                    val rem = state.reserveGrades.drop(1)
                    val preRolled = reserveOutcomes.removeFirstOrNull() ?: (rng.nextFloat() < settings.normalWinProb)
                    state = state.copy(
                        reserveCount = rem.size,
                        reserveGrades = rem,
                        leftShootWarningActive = nextLeftWarnActive,
                        leftShootWarningTimer = nextLeftWarnTimer
                    )
                    val isHot = nextGrade == ReserveGrade.RED || nextGrade == ReserveGrade.GOLD_ONI
                    beginSpin(nextGrade, preRolledWin = preRolled, isHot = isHot, reservesAtStart = reservesAtStart)
                    return GameLoopTriggers()
                }
            }

            SpinPhase.SPINNING -> {
                nextGimmick = (nextGimmick - dt * 4.0f).coerceAtLeast(0f)
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                // Authentic 保3/保4 短縮変動: normal misses drain briskly when 3+ reserves are queued!
                val isShortenedNormalMiss = !currentWillWin && !currentIsHot &&
                    currentMaxPseudo < 2 && !currentHasSpReach &&
                    (currentStartedShortened || state.reserveCount >= 3)
                val spinDuration = when {
                    !isShortenedNormalMiss -> NORMAL_SPIN_DURATION_SEC
                    state.reserveCount >= MAX_RESERVES -> 0.38f
                    else -> 0.48f
                }
                val d1LockTime = spinDuration * 0.34f
                val d3LockTime = spinDuration * 0.72f

                var d1 = nextDigits.first
                var d2 = nextDigits.second
                var d3 = nextDigits.third

                if (nextElapsed >= d1LockTime && (nextReelStopMask and 1) == 0) {
                    nextReelStopMask = nextReelStopMask or 1
                    nextBounceL = 1.0f
                    d1 = targetDigit
                }
                if (nextElapsed >= d3LockTime && (nextReelStopMask and 4) == 0) {
                    nextReelStopMask = nextReelStopMask or 4
                    nextBounceR = 1.0f
                    d3 = lockedRightDigit
                    if ((currentMaxPseudo >= 2 || currentHasSpReach) && nextHeadline.isEmpty()) {
                        nextHeadline = "リーチ!!"
                    }
                }

                reelTickAccum += dt
                if (reelTickAccum >= 0.055f) {
                    reelTickAccum = 0f
                    if ((nextReelStopMask and 1) == 0) d1 = (d1 % 9) + 1
                    if ((nextReelStopMask and 4) == 0) d3 = (d3 % 9) + 1
                    d2 = (d2 % 9) + 1
                }
                nextDigits = Triple(d1, d2, d3)

                val escalatedSpin = advanceStepUp(SpinPhase.SPINNING, nextElapsed, spinDuration, nextStepUpLevel)
                if (escalatedSpin > nextStepUpLevel) {
                    nextStepUpLevel = escalatedSpin
                    stepUpTriggeredLevel = escalatedSpin
                    if (escalatedSpin >= 3) {
                        nextShake = maxOf(nextShake, if (escalatedSpin >= 4) 0.36f else 0.20f)
                    }
                }

                if (nextElapsed >= spinDuration) {
                    if (currentMaxPseudo >= 2) {
                        nextPhase = SpinPhase.PSEUDO_2
                        nextElapsed = 0f
                        nextPseudo = 2
                        nextReelStopMask = 5
                        nextDigits = Triple(targetDigit, nextDigits.second, targetDigit)
                        glassShattered = true
                        shutterSlammed = true
                        nextShutter = 1.0f
                        nextShatter = 1.0f
                        nextShake = maxOf(nextShake, 0.55f)
                        nextBgm = BGM_SP_BATTLE
                        nextHeadline = "擬似連 ×2"
                        nextSubline = "デュアルシャッター閉鎖!!"
                        nextBannerText = "擬似連 ×2!!"
                        nextBannerTimer = 1.25f
                        tryMidSpinReserveUpgrade(nextReserveGrades, stage = 1)?.let { up ->
                            nextReserveGrades = up.nextGrades
                            nextReserveUpgradeFlash = 1.0f
                            nextReserveUpgradedTo = up.upgradedTo
                            reserveUpgraded = true
                            reserveUpgradeTier = up.tier
                            nextBannerText = "保留変化!! ${up.upgradedTo.label}保留!!"
                            nextBannerTimer = 1.35f
                        }
                    } else if (currentHasSpReach) {
                        val spInit = prepareSpReachEntry(m)
                        nextPhase = SpinPhase.SP_REACH_BATTLE
                        nextElapsed = 0f
                        nextReelStopMask = 5
                        nextDigits = Triple(targetDigit, nextDigits.second, targetDigit)
                        reachStarted = true
                        nextSpActStage = 1
                        nextSpArchetype = spInit.archetype
                        nextSpTitleColorTier = spInit.titleTier
                        nextSpBattleClashGauge = spInit.gauge
                        nextSpStoryCaption = spInit.caption
                        nextBgm = BGM_SP_BATTLE
                        nextSpExpectationStars = computeSpExpectationStars(SpinPhase.SP_REACH_BATTLE, spInit.archetype)
                        nextHeadline = spInit.headline
                        nextSubline = spInit.subline
                        nextBannerText = spInit.banner
                        nextBannerTimer = 1.4f
                        if (m.hasFishSwarm && !fishSwarmFiredThisSpin && (currentWillWin || currentIsHot)) {
                            nextFishSwarm = 0.02f
                            fishSwarmFiredThisSpin = true
                        }
                    } else {
                        val missCenter = shiftDigit(targetDigit, 4)
                        nextDigits = Triple(targetDigit, missCenter, lockedRightDigit)
                        nextReelStopMask = 7
                        nextBounceC = 1.0f
                        nextPhase = SpinPhase.IDLE
                        nextElapsed = 0f
                        nextStepUpLevel = 0
                        nextSpArchetype = SpReachArchetype.BATTLE_CLASH
                        nextSpBattleClashGauge = 0.5f
                        nextSpStoryCaption = ""
                        nextSpExpectationStars = 0
                        nextHeadline = ""
                        nextSubline = ""
                    }
                }
            }

            SpinPhase.PSEUDO_2 -> {
                nextReelStopMask = 5
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                reelTickAccum += dt
                if (reelTickAccum >= 0.06f) {
                    reelTickAccum = 0f
                    nextDigits = Triple(targetDigit, (nextDigits.second % 9) + 1, targetDigit)
                }
                val escalatedP2 = advanceStepUp(SpinPhase.PSEUDO_2, nextElapsed, PSEUDO_2_DURATION_SEC, nextStepUpLevel)
                if (escalatedP2 > nextStepUpLevel) {
                    nextStepUpLevel = escalatedP2
                    stepUpTriggeredLevel = escalatedP2
                    if (escalatedP2 >= 3) {
                        nextShake = maxOf(nextShake, if (escalatedP2 >= 4) 0.38f else 0.22f)
                    }
                }
                if (nextElapsed >= PSEUDO_2_DURATION_SEC) {
                    if (currentMaxPseudo >= 3) {
                        nextPhase = SpinPhase.PSEUDO_3
                        nextElapsed = 0f
                        nextPseudo = 3
                        nextReelStopMask = 5
                        glassShattered = true
                        shutterSlammed = true
                        nextShutter = 1.0f
                        nextShatter = 1.0f
                        nextCutIn = 1.0f
                        nextShake = maxOf(nextShake, 0.78f)
                        nextHeadline = "擬似連 ×3 · 激アツ覚醒!!"
                        nextSubline = m.cutInCallout
                        nextBannerText = "擬似 ×3 激アツ!!"
                        nextBannerTimer = 1.45f
                        tryMidSpinReserveUpgrade(nextReserveGrades, stage = 2)?.let { up ->
                            nextReserveGrades = up.nextGrades
                            nextReserveUpgradeFlash = 1.0f
                            nextReserveUpgradedTo = up.upgradedTo
                            reserveUpgraded = true
                            reserveUpgradeTier = up.tier
                            nextBannerText = "保留変化!! ${up.upgradedTo.label}保留!!"
                            nextBannerTimer = 1.45f
                        }
                        nextSpExpectationStars = computeSpExpectationStars(SpinPhase.PSEUDO_3)
                        if (m.hasFishSwarm && !fishSwarmFiredThisSpin) {
                            nextFishSwarm = 0.02f
                            fishSwarmFiredThisSpin = true
                        }
                    } else {
                        val spInit = prepareSpReachEntry(m)
                        nextPhase = SpinPhase.SP_REACH_BATTLE
                        nextElapsed = 0f
                        nextReelStopMask = 5
                        reachStarted = true
                        nextSpActStage = 1
                        nextSpArchetype = spInit.archetype
                        nextSpTitleColorTier = spInit.titleTier
                        nextSpBattleClashGauge = spInit.gauge
                        nextSpStoryCaption = spInit.caption
                        if (!upgradedThisSpin) {
                            tryMidSpinReserveUpgrade(nextReserveGrades, stage = 2)?.let { up ->
                                nextReserveGrades = up.nextGrades
                                nextReserveUpgradeFlash = 1.0f
                                nextReserveUpgradedTo = up.upgradedTo
                                reserveUpgraded = true
                                reserveUpgradeTier = up.tier
                            }
                        }
                        if (m.hasFishSwarm && !fishSwarmFiredThisSpin && (currentWillWin || currentIsHot)) {
                            nextFishSwarm = 0.02f
                            fishSwarmFiredThisSpin = true
                        }
                        nextSpExpectationStars = computeSpExpectationStars(SpinPhase.SP_REACH_BATTLE, spInit.archetype)
                        nextHeadline = spInit.headline
                        nextSubline = spInit.subline
                        nextBannerText = spInit.banner
                        nextBannerTimer = 1.5f
                    }
                }
            }

            SpinPhase.PSEUDO_3 -> {
                nextReelStopMask = 5
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                reelTickAccum += dt
                if (reelTickAccum >= 0.065f) {
                    reelTickAccum = 0f
                    nextDigits = Triple(targetDigit, (nextDigits.second % 9) + 1, targetDigit)
                }
                val escalatedP3 = advanceStepUp(SpinPhase.PSEUDO_3, nextElapsed, PSEUDO_3_DURATION_SEC, nextStepUpLevel)
                if (escalatedP3 > nextStepUpLevel) {
                    nextStepUpLevel = escalatedP3
                    stepUpTriggeredLevel = escalatedP3
                    if (escalatedP3 >= 3) {
                        nextShake = maxOf(nextShake, if (escalatedP3 >= 4) 0.40f else 0.24f)
                    }
                }
                if (nextElapsed >= PSEUDO_3_DURATION_SEC) {
                    val spInit = prepareSpReachEntry(m)
                    nextPhase = SpinPhase.SP_REACH_BATTLE
                    nextElapsed = 0f
                    nextReelStopMask = 5
                    reachStarted = true
                    nextSpActStage = 1
                    nextSpArchetype = spInit.archetype
                    nextSpTitleColorTier = spInit.titleTier
                    nextSpBattleClashGauge = spInit.gauge
                    nextSpStoryCaption = spInit.caption
                    if (m.hasFishSwarm && !fishSwarmFiredThisSpin) {
                        nextFishSwarm = 0.02f
                        fishSwarmFiredThisSpin = true
                    }
                    nextHeadline = spInit.headline
                    nextSubline = spInit.subline
                    nextBannerText = if (spInit.archetype == SpReachArchetype.STORY_CLIMAX) {
                        spInit.banner
                    } else {
                        "激アツ SP リーチ!!"
                    }
                    nextBannerTimer = 1.5f
                    tryMidSpinReserveUpgrade(nextReserveGrades, stage = 3)?.let { up ->
                        nextReserveGrades = up.nextGrades
                        nextReserveUpgradeFlash = 1.0f
                        nextReserveUpgradedTo = up.upgradedTo
                        reserveUpgraded = true
                        reserveUpgradeTier = up.tier
                        nextBannerText = "保留変化!! ${up.upgradedTo.label}保留!!"
                        nextBannerTimer = 1.4f
                    }
                    nextSpExpectationStars = maxOf(
                        nextSpExpectationStars,
                        computeSpExpectationStars(SpinPhase.SP_REACH_BATTLE, spInit.archetype)
                    ).coerceIn(2, 5)
                }
            }

            SpinPhase.SP_REACH_BATTLE -> {
                nextReelStopMask = 5
                if (nextSpActStage == 0) nextSpActStage = 1

                // ~25% of hot NORMAL_LONG reaches evolve mid-way (t = 1.60s) into BATTLE_CLASH with chanceUpFlash = 1f!
                if (nextSpArchetype == SpReachArchetype.NORMAL_LONG &&
                    currentNormalLongWillEvolve &&
                    !normalLongEvolved &&
                    nextElapsed >= SP_NORMAL_LONG_EVOLVE_SEC
                ) {
                    normalLongEvolved = true
                    nextSpArchetype = SpReachArchetype.BATTLE_CLASH
                    nextSpActStage = 2
                    spAct2Triggered = true
                    spAct2ChanceUpFired = true
                    nextChanceUpFlash = 1.0f
                    nextCutIn = maxOf(nextCutIn, 0.78f)
                    nextShake = maxOf(nextShake, 0.62f)
                    val starCap = if (currentWillWin) 5 else 4
                    nextSpExpectationStars = (nextSpExpectationStars + 1).coerceIn(2, starCap)
                    nextHeadline = m.spReachTitle
                    nextSubline = "発展!! ${m.spReachTitle}!!"
                    nextBannerText = "★ 発展!! バトルリーチへ!! ★"
                    nextBannerTimer = 1.45f
                    nextSpStoryCaption = "★ 発展!! 決戦ステージへ突入!! ★"
                }

                val dur = spDurationFor(nextSpArchetype)
                val act1End = dur * (SP_ACT1_END_SEC / SP_REACH_DURATION_SEC)
                val act2End = dur * (SP_ACT2_END_SEC / SP_REACH_DURATION_SEC)
                val ratio = (nextElapsed / dur).coerceIn(0f, 1f)

                // Act 2: Mid-reach Chance-Up / Counter-Attack branch!
                if (nextElapsed >= act1End && !spAct2Triggered) {
                    spAct2Triggered = true
                    nextSpActStage = 2
                    val hotMiss = !currentWillWin && (
                        currentIsHot || currentMaxPseudo >= 2 || currentSpinGrade.ordinal >= ReserveGrade.GREEN.ordinal
                    )
                    val fireChanceUp = when {
                        state.isPracticeShowcase -> true
                        nextSpArchetype == SpReachArchetype.STORY_CLIMAX && currentWillWin -> rng.nextFloat() < 0.88f
                        currentWillWin -> rng.nextFloat() < 0.82f
                        hotMiss -> rng.nextFloat() < 0.55f
                        else -> rng.nextFloat() < 0.25f
                    }
                    spAct2ChanceUpFired = fireChanceUp
                    if (fireChanceUp) {
                        nextChanceUpFlash = 1.0f
                        val starCap = if (currentWillWin) 5 else 4
                        nextSpExpectationStars = (nextSpExpectationStars + 1).coerceIn(2, starCap)
                        when (nextSpArchetype) {
                            SpReachArchetype.BATTLE_CLASH -> {
                                nextSubline = "★ 反撃チャンスアップ!! 期待度急上昇!! ★"
                                nextBannerText = "★ 反撃チャンスアップ!! ★"
                            }
                            SpReachArchetype.STORY_CLIMAX -> {
                                nextSubline = "★ 覚醒チャンスアップ!! 物語が加速する!! ★"
                                nextBannerText = "★ 覚醒チャンスアップ!! ★"
                            }
                            SpReachArchetype.NORMAL_LONG -> {
                                nextSubline = "★ チャンスアップ!! 期待度急上昇!! ★"
                                nextBannerText = "★ チャンスアップ!! ★"
                            }
                        }
                        nextBannerTimer = 1.35f
                        nextShake = maxOf(nextShake, 0.48f)
                        tryMidSpinReserveUpgrade(nextReserveGrades, stage = 3)?.let { up ->
                            nextReserveGrades = up.nextGrades
                            nextReserveUpgradeFlash = 1.0f
                            nextReserveUpgradedTo = up.upgradedTo
                            reserveUpgraded = true
                            reserveUpgradeTier = up.tier
                            nextBannerText = "保留変化!! ${up.upgradedTo.label}保留!!"
                            nextBannerTimer = 1.4f
                        }
                    } else {
                        nextSubline = when (nextSpArchetype) {
                            SpReachArchetype.STORY_CLIMAX -> "運命の歯車が噛み合う…!!"
                            SpReachArchetype.BATTLE_CLASH -> "攻防白熱!! 運命の分岐点…!!"
                            SpReachArchetype.NORMAL_LONG -> "図柄急接近!! 運命のライン…!!"
                        }
                    }
                    nextSpStoryCaption = spStoryCaptionFor(
                        archetype = nextSpArchetype,
                        actStage = 2,
                        m = m,
                        chanceUpFired = fireChanceUp,
                        finalCutInFired = false
                    )
                }

                // Act 3: Final Climax Cut-In & agonizing center-reel deceleration!
                if (nextElapsed >= act2End && !spAct3Triggered) {
                    spAct3Triggered = true
                    nextSpActStage = 3
                    val hotMiss = !currentWillWin && (
                        currentIsHot || currentMaxPseudo >= 2 || currentSpinGrade.ordinal >= ReserveGrade.GREEN.ordinal
                    )
                    val fireFinalCutIn = when {
                        state.isPracticeShowcase -> true
                        nextSpArchetype == SpReachArchetype.STORY_CLIMAX && currentWillWin -> rng.nextFloat() < 0.92f
                        currentWillWin -> rng.nextFloat() < 0.88f
                        hotMiss -> rng.nextFloat() < 0.58f
                        else -> rng.nextFloat() < 0.22f
                    }
                    if (fireFinalCutIn) {
                        nextCutIn = 1.0f
                        nextShatter = maxOf(nextShatter, 0.55f)
                        nextShake = maxOf(nextShake, 0.62f)
                        nextSubline = if (nextSpArchetype == SpReachArchetype.STORY_CLIMAX) {
                            "最終章カットイン!! ${m.cutInCallout}"
                        } else {
                            "最終決戦カットイン!! ${m.cutInCallout}"
                        }
                        nextBannerText = if (nextSpArchetype == SpReachArchetype.STORY_CLIMAX) {
                            "最終章 · 奇跡の刻!!"
                        } else {
                            "最終決戦!!"
                        }
                        nextBannerTimer = 1.4f
                    } else {
                        nextSubline = if (nextSpArchetype == SpReachArchetype.STORY_CLIMAX) {
                            "最終章!! 運命の扉の向こうへ…!!"
                        } else {
                            "最終決戦!! 運命の瞬間…!!"
                        }
                    }
                    nextSpStoryCaption = spStoryCaptionFor(
                        archetype = nextSpArchetype,
                        actStage = 3,
                        m = m,
                        chanceUpFired = spAct2ChanceUpFired,
                        finalCutInFired = fireFinalCutIn
                    )
                }

                // Live battle clash gauge oscillation (strictly 0.42..0.78 during BATTLE_CLASH — never spoils a loss!)
                nextSpBattleClashGauge = when (nextSpArchetype) {
                    SpReachArchetype.BATTLE_CLASH -> {
                        if (nextSpActStage <= 1) {
                            (0.50f + 0.05f * sin(nextElapsed * 6.0f)).coerceIn(0.42f, 0.78f)
                        } else {
                            val base = if (spAct2ChanceUpFired) 0.62f else 0.56f
                            val wave = 0.12f * sin(nextElapsed * 7.4f) + 0.045f * sin(nextElapsed * 13.1f + 0.8f)
                            val act3Surge = if (nextSpActStage >= 3) 0.035f * sin(nextElapsed * 10.5f) else 0f
                            (base + wave + act3Surge).coerceIn(0.42f, 0.78f)
                        }
                    }
                    SpReachArchetype.STORY_CLIMAX -> (0.55f + 0.20f * ratio).coerceIn(0.55f, 0.75f)
                    SpReachArchetype.NORMAL_LONG -> 0.50f
                }

                // Center reel decelerates smoothly up to 0.36s/step, approaching targetDigit - 1 right before PUSH!
                val interval = 0.075f + ratio * ratio * 0.285f
                reelTickAccum += dt
                if (reelTickAccum >= interval) {
                    reelTickAccum = 0f
                    val nextCenter = if (nextElapsed >= dur - 0.42f) {
                        shiftDigit(targetDigit, -1)
                    } else {
                        (nextDigits.second % 9) + 1
                    }
                    nextDigits = Triple(targetDigit, nextCenter, targetDigit)
                    reachTickProgress = ratio
                }

                if (nextElapsed >= dur) {
                    val useMash = m.prefersMashPush ||
                        (currentWillWin && rng.nextFloat() < 0.45f) ||
                        (!currentWillWin && currentIsHot && rng.nextFloat() < 0.35f)
                    currentOchiburuActive = settings.ochiburuEnabled && when {
                        state.isPracticeShowcase -> true
                        currentWillWin -> rng.nextFloat() < 0.85f
                        currentIsHot || currentMaxPseudo >= 2 -> rng.nextFloat() < 0.12f
                        else -> false
                    }
                    nextPhase = SpinPhase.PUSH_CLIMAX
                    nextElapsed = 0f
                    nextSpActStage = 0
                    nextSpTitleColorTier = 0
                    nextSpStoryCaption = ""
                    nextSpBattleClashGauge = 0.5f
                    nextReelStopMask = 5
                    nextDigits = Triple(targetDigit, shiftDigit(targetDigit, -1), targetDigit)
                    nextPushActive = true
                    nextPushCountdown = 1.0f
                    pushPromptStarted = true
                    nextSpExpectationStars = maxOf(
                        nextSpExpectationStars,
                        computeSpExpectationStars(SpinPhase.PUSH_CLIMAX, nextSpArchetype)
                    ).coerceIn(2, 5)
                    nextHeadline = if (useMash) "連打 PUSH!!" else "一撃 PUSH!!"
                    nextSubline = if (useMash) "クリスタルボタンを連打せよ!!" else "クリスタルボタンを押せ!!"
                    nextBannerText = if (useMash) "連打 PUSH!!" else "激押し PUSH!!"
                    nextBannerTimer = 2.6f
                    if (currentWillWin || currentIsHot || currentMaxPseudo >= 2) {
                        nextCutIn = maxOf(nextCutIn, 0.85f)
                    }
                    if (currentOchiburuActive) {
                        nextOchiburu = 1.0f
                        nextShake = maxOf(nextShake, 0.65f)
                    }
                    state = state.copy(
                        pushIsMashMode = useMash,
                        pushMashGauge = 0f
                    )
                }
            }

            SpinPhase.PUSH_CLIMAX -> {
                nextPushActive = true
                nextReelStopMask = 5
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                if (currentOchiburuActive) {
                    nextOchiburu = 1.0f
                }
                val pushWindow = if (state.pushIsMashMode) 3.60f else 3.20f
                nextPushCountdown = (1f - nextElapsed / pushWindow).coerceIn(0f, 1f)
                nextDigits = Triple(targetDigit, shiftDigit(targetDigit, -1), targetDigit)
                if (nextElapsed >= pushWindow) {
                    return resolvePushClimax()
                }
            }

            SpinPhase.NEAR_MISS_REVEAL -> {
                nextPushActive = false
                nextScroll = 0f
                nextReelStopMask = 7
                nextSpActStage = 0
                nextSpTitleColorTier = 0
                nextBgm = BGM_IDLE
                nextDigits = Triple(targetDigit, nearMissCenterDigit, targetDigit)
                if (currentWillRevive) {
                    if (nextElapsed >= REVIVAL_LINGER_DURATION_SEC) {
                        currentWillRevive = false
                        return triggerGimmickCrashAndBonus(
                            balls = currentBonusBalls,
                            entersRush = currentEntersRush,
                            digit = targetDigit,
                            isRevival = true
                        )
                    }
                } else {
                    if (nextElapsed >= NEAR_MISS_DURATION_SEC) {
                        nextPhase = SpinPhase.IDLE
                        nextElapsed = 0f
                        nextHeadline = "残念... 次回に期待!"
                        nextSubline = ""
                        nextBannerText = ""
                        nextBannerTimer = 0f
                        nextSpExpectationStars = 0
                    }
                }
            }

            SpinPhase.BLACKOUT_FREEZE -> {
                nextPushActive = false
                nextReelStopMask = 7
                nextBlackout = 1.0f
                nextBgm = BGM_SILENCE_FREEZE
                if (nextElapsed >= BLACKOUT_FREEZE_DURATION_SEC) {
                    return triggerGimmickCrashAndBonus(
                        balls = currentBonusBalls,
                        entersRush = currentEntersRush,
                        digit = targetDigit
                    )
                }
            }

            SpinPhase.ZENKAITEN_FREEZE -> {
                nextPushActive = false
                nextBlackout = 0f
                nextGimmick = 0f
                nextShutter = 0f
                val progress = (nextElapsed / ZENKAITEN_FREEZE_DURATION_SEC).coerceIn(0f, 1f)
                nextZenkaitenProgress = progress
                nextRainbowStrobe = true
                nextBgm = BGM_SILENCE_FREEZE
                if (progress < 0.78f) {
                    val step = (1 + (progress / 0.78f * 6f).toInt()).coerceIn(1, 7)
                    nextDigits = Triple(step, step, step)
                    nextReelStopMask = 0
                } else {
                    nextDigits = Triple(7, 7, 7)
                    if (nextReelStopMask != 7) {
                        nextReelStopMask = 7
                        nextBounceL = 1.0f
                        nextBounceC = 1.0f
                        nextBounceR = 1.0f
                    }
                }
                if (nextElapsed >= ZENKAITEN_FREEZE_DURATION_SEC) {
                    return triggerGimmickCrashAndBonus(
                        balls = currentBonusBalls,
                        entersRush = true,
                        digit = 7
                    )
                }
            }

            SpinPhase.GIMMICK_CRASH -> {
                nextPushActive = false
                nextReelStopMask = 7
                // Authentic Extended 3D Gimmick Cycle (2.35s):
                // 0.00..0.22s SLAM -> 0.22..1.65s RADIANT HOLD -> 1.65..2.35s SMOOTH RETRACT!
                nextGimmick = when {
                    nextElapsed < 0.22f -> (nextElapsed / 0.22f).coerceIn(0f, 1f)
                    nextElapsed < 1.65f -> 1.0f
                    else -> (1f - (nextElapsed - 1.65f) / 0.70f).coerceIn(0f, 1f)
                }
                nextShutter = 0f
                nextBgm = BGM_BONUS
                if (nextElapsed >= GIMMICK_CRASH_DURATION_SEC) {
                    // If >= 3000 BONUS with multiple distinct upgrade tiers, play thrilling Upgrade Roulette!
                    val upgradeLadder = m.bonusTiers.filter { it <= state.bonusTargetBalls }.distinct()
                    if (state.bonusTargetBalls >= 3000 && upgradeLadder.size > 1) {
                        nextPhase = SpinPhase.BONUS_UPGRADE
                        nextElapsed = 0f
                        currentUpgradeStep = 0
                        upgradeStepTimer = 0f
                        nextGimmick = 0.0f
                        state = state.copy(
                            phase = SpinPhase.BONUS_UPGRADE,
                            phaseElapsed = 0f,
                            gimmickDropProgress = 0.0f,
                            shutterCloseProgress = 0.0f,
                            isRevivalReveal = false,
                            reelStopMask = 7,
                            bonusDisplayBalls = m.bonusTiers.first(),
                            denchuOpen = false,
                            denchuOpenTimer = 0f,
                            attackerOpen = true,
                            rightShootGuided = true,
                            leftShootWarningActive = false,
                            leftShootWarningTimer = 0f,
                            headlineText = "昇格チャンス!!",
                            sublineText = "まだまだ上乗せ!!"
                        )
                        return GameLoopTriggers(rainbowUpgradeStep = true)
                    } else {
                        enterBonusPayout()
                        return GameLoopTriggers()
                    }
                }
            }

            SpinPhase.BONUS_UPGRADE -> {
                nextReelStopMask = 7
                nextIsRevivalReveal = false
                nextGimmick = (nextGimmick - dt * 3.0f).coerceAtLeast(0f)
                upgradeStepTimer += dt
                if (upgradeStepTimer >= BONUS_UPGRADE_STEP_DURATION_SEC) {
                    upgradeStepTimer = 0f
                    val ladder = m.bonusTiers.filter { it <= state.bonusTargetBalls }.distinct()
                    currentUpgradeStep++
                    if (currentUpgradeStep < ladder.size) {
                        val valNow = ladder[currentUpgradeStep]
                        rainbowUpgradeStep = true
                        val upgradeHeadline = if (valNow >= 6000) {
                            when (m.id) {
                                MachineId.STELLAR_ANGEL -> "蒼星∞ 超昇格!! $valNow!!"
                                MachineId.SENGOKU_ZAN -> "覇刀乱舞 超昇格!! $valNow!!"
                                MachineId.RAIJIN_GOD -> "雷神GOD 超昇格!! $valNow!!"
                                MachineId.DRAGON_PHOENIX -> "龍凰Ω 超昇格!! $valNow!!"
                                MachineId.CRIMSON_VALKYRIE -> "紅蓮00 超昇格!! $valNow!!"
                                MachineId.PRISM_AURORA -> "プリズム∞ 超昇格!! $valNow!!"
                                MachineId.ABYSSAL_TIDE -> "深淵海皇 超昇格!! $valNow!!"
                                MachineId.SOLAR_EMPEROR -> "天照777 超昇格!! $valNow!!"
                                MachineId.COSMIC_LEVIATHAN -> "星海神Ω 超昇格!! $valNow!!"
                                MachineId.MIDNIGHT_JAZZ_CASINO -> "紅玉カジノ 超昇格!! $valNow!!"
                                MachineId.CHRONOS_OVERDRIVE -> "クロノスX 超昇格!! $valNow!!"
                                MachineId.GOLD_TOWER_DESTINY -> "2段塔V 超昇格!! $valNow!!"
                                else -> "超昇格!! $valNow!!"
                            }
                        } else {
                            when (m.id) {
                                MachineId.ONIGAKARI_2 -> "鬼神昇格!! $valNow!!"
                                MachineId.EVA_IMPACT -> "IMPACT昇格!! $valNow!!"
                                MachineId.GARO_GOLD -> "黄金昇格!! $valNow!!"
                                MachineId.OCEAN_PARADISE -> "南国昇格!! $valNow!!"
                                MachineId.NEON_CYBER -> "共鳴昇格!! $valNow!!"
                                MachineId.HANEMONO_CLASSIC -> "V昇格!! $valNow!!"
                                MachineId.HAOU_FIST -> "覇王昇格!! $valNow!!"
                                MachineId.LUPIN_TRIGGER -> "怪盗GOLD昇格!! $valNow!!"
                                MachineId.SENGOKU_ZAN -> "覇刀昇格!! $valNow!!"
                                MachineId.STELLAR_ANGEL -> "蒼星∞ 昇格!! $valNow!!"
                                MachineId.RAIJIN_GOD -> "雷神昇格!! $valNow!!"
                                MachineId.DRAGON_PHOENIX -> "龍凰Ω 昇格!! $valNow!!"
                                MachineId.CRIMSON_VALKYRIE -> "紅蓮00 昇格!! $valNow!!"
                                MachineId.ROYAL_PHARAOH -> "ファラオV昇格!! $valNow!!"
                                MachineId.PRISM_AURORA -> "プリズム∞ 昇格!! $valNow!!"
                                MachineId.ABYSSAL_TIDE -> "深淵海皇 昇格!! $valNow!!"
                                MachineId.SOLAR_EMPEROR -> "天照777 昇格!! $valNow!!"
                                MachineId.CYBER_KRUUN -> "電脳V昇格!! $valNow!!"
                                MachineId.COSMIC_LEVIATHAN -> "星海神Ω 昇格!! $valNow!!"
                                MachineId.MIDNIGHT_JAZZ_CASINO -> "紅玉カジノ 昇格!! $valNow!!"
                                MachineId.CHRONOS_OVERDRIVE -> "クロノスX 昇格!! $valNow!!"
                                MachineId.GOLD_TOWER_DESTINY -> "2段塔V 昇格!! $valNow!!"
                            }
                        }
                        nextHeadline = upgradeHeadline
                        nextSubline = "極限出玉爆増!!"
                        nextShake = maxOf(nextShake, 0.85f)
                        nextShatter = maxOf(nextShatter, 0.7f)
                        nextRainbowStrobe = valNow >= 6000
                        state = state.copy(
                            bonusDisplayBalls = valNow,
                            cameraShake = nextShake,
                            glassShatterFlash = nextShatter,
                            rainbowStrobe = nextRainbowStrobe,
                            headlineText = nextHeadline,
                            sublineText = nextSubline
                        )
                    } else {
                        enterBonusPayout()
                        return GameLoopTriggers()
                    }
                }
            }

            SpinPhase.BONUS_PAYOUT -> {
                nextReelStopMask = 7
                nextIsRevivalReveal = false
                nextGimmick = (nextGimmick - dt * 4.5f).coerceAtLeast(0f)
                nextShutter = 0f
                nextBgm = BGM_BONUS
                nextBonusVStockCount = countQueuedWinningReserves()
                nextBonusRoundTitle = computeBonusRoundTitle(state.bonusRoundNow, state.bonusRoundMax, nextBonusVStockCount)
                // Slow safety progress drip ONLY after idle grace so real Attacker balls drive rounds
                // during active right-shooting while automated tests / idle practice never deadlock!
                bonusIdleAccum += dt
                if (bonusIdleAccum >= BONUS_SAFETY_IDLE_GRACE_SEC) {
                    bonusAutoTickAccum += dt
                    if (bonusAutoTickAccum >= 0.42f) {
                        bonusAutoTickAccum = 0f
                        val prevPaid = state.bonusPaidBalls
                        val paid = (prevPaid + (state.bonusTargetBalls / 16).coerceAtLeast(95))
                            .coerceAtMost(state.bonusTargetBalls)
                        creditPayoutBalls += (paid - prevPaid).coerceAtLeast(0)
                        val maxR = state.bonusRoundMax.coerceAtLeast(1)
                        val totalSlots = (maxR * BALLS_PER_ATTACKER_ROUND).coerceAtLeast(1)
                        val approxSlots = ((paid.toFloat() / state.bonusTargetBalls.coerceAtLeast(1)) * totalSlots)
                            .toInt().coerceIn(0, totalSlots)
                        val roundNow = ((approxSlots / BALLS_PER_ATTACKER_ROUND) + 1).coerceIn(1, maxR)
                        val inRound = if (paid >= state.bonusTargetBalls) {
                            BALLS_PER_ATTACKER_ROUND
                        } else {
                            approxSlots % BALLS_PER_ATTACKER_ROUND
                        }
                        nextBonusRoundTitle = computeBonusRoundTitle(roundNow, maxR, nextBonusVStockCount)
                        nextSubline = "ROUND $roundNow/$maxR ($inRound/${BALLS_PER_ATTACKER_ROUND}C) · +${paid} / ${state.bonusTargetBalls} 発"
                        state = state.copy(
                            bonusPaidBalls = paid,
                            bonusRoundNow = roundNow,
                            attackerBallCountInRound = inRound,
                            bonusVStockCount = nextBonusVStockCount,
                            bonusRoundTitle = nextBonusRoundTitle,
                            denchuOpen = false,
                            denchuOpenTimer = 0f,
                            attackerOpen = true,
                            sublineText = nextSubline
                        )
                        if (paid >= state.bonusTargetBalls) {
                            finishBonusToRushOrNormal()
                            return GameLoopTriggers(creditPayoutBalls = creditPayoutBalls)
                        }
                    }
                }
            }

            SpinPhase.RUSH_ST -> {
                nextReelStopMask = 0
                nextIsRevivalReveal = false
                nextGimmick = (nextGimmick - dt * 3.0f).coerceAtLeast(0f)
                nextBgm = BGM_RUSH
                rushSpinAccum += dt
                if (rushSpinAccum >= 0.075f) {
                    rushSpinAccum = 0f
                    nextDigits = Triple(
                        (nextDigits.first % 9) + 1,
                        (nextDigits.second % 9) + 1,
                        (nextDigits.third % 9) + 1
                    )
                }
            }
        }

        val finalLeftWarnActive = nextLeftWarnActive && nextPhase !in RIGHT_SHOOT_ALLOWED_PHASES
        val finalLeftWarnTimer = if (finalLeftWarnActive) nextLeftWarnTimer else 0f
        val finalSpExpectationStars = when (nextPhase) {
            SpinPhase.PSEUDO_3, SpinPhase.SP_REACH_BATTLE, SpinPhase.PUSH_CLIMAX ->
                nextSpExpectationStars.coerceIn(2, 5)
            else -> 0
        }

        state = state.copy(
            phase = nextPhase,
            phaseElapsed = nextElapsed,
            reserveGrades = nextReserveGrades,
            reelDigits = nextDigits,
            reelScrollOffset = nextScroll,
            pseudoCount = nextPseudo,
            gimmickDropProgress = nextGimmick,
            shutterCloseProgress = nextShutter,
            ochiburuDrop = nextOchiburu,
            blackoutAlpha = nextBlackout,
            zenkaitenProgress = nextZenkaitenProgress,
            rainbowStrobe = nextRainbowStrobe,
            denchuOpen = nextDenchuOpen,
            denchuOpenTimer = nextDenchuTimer,
            leftShootWarningActive = finalLeftWarnActive,
            leftShootWarningTimer = finalLeftWarnTimer,
            pushPromptActive = nextPushActive,
            pushCountdown = nextPushCountdown,
            sakiBareFlash = nextSakiFlash,
            cutInFlash = nextCutIn,
            fishSwarmProgress = nextFishSwarm,
            glassShatterFlash = maxOf(nextShatter, state.glassShatterFlash - dt * 2.2f).coerceAtLeast(0f),
            cameraShake = maxOf(nextShake, state.cameraShake - dt * 2.3f).coerceAtLeast(0f),
            bgmMode = nextBgm,
            headlineText = nextHeadline,
            sublineText = nextSubline,
            bannerText = nextBannerText,
            bannerTimer = nextBannerTimer,
            reserveUpgradeFlash = nextReserveUpgradeFlash,
            reserveUpgradedTo = nextReserveUpgradedTo,
            spExpectationStars = finalSpExpectationStars,
            reelStopMask = nextReelStopMask,
            reelBounceTimers = Triple(nextBounceL, nextBounceC, nextBounceR),
            spActStage = if (nextPhase == SpinPhase.SP_REACH_BATTLE) nextSpActStage else 0,
            spTitleColorTier = if (nextPhase == SpinPhase.SP_REACH_BATTLE) nextSpTitleColorTier else 0,
            chanceUpFlash = nextChanceUpFlash,
            isRevivalReveal = nextIsRevivalReveal,
            stepUpLevel = if (nextPhase == SpinPhase.IDLE) 0 else nextStepUpLevel,
            spArchetype = nextSpArchetype,
            spBattleClashGauge = if (nextPhase == SpinPhase.SP_REACH_BATTLE) nextSpBattleClashGauge else 0.5f,
            spStoryCaption = if (nextPhase == SpinPhase.SP_REACH_BATTLE) nextSpStoryCaption else "",
            bonusRoundTitle = if (nextPhase == SpinPhase.BONUS_PAYOUT) nextBonusRoundTitle else "",
            bonusVStockCount = if (nextPhase == SpinPhase.BONUS_PAYOUT) nextBonusVStockCount else 0
        )

        return GameLoopTriggers(
            glassShattered = glassShattered,
            shutterSlammed = shutterSlammed,
            reachStarted = reachStarted,
            reachTickProgress = reachTickProgress,
            pushPromptStarted = pushPromptStarted,
            blackoutTriggered = blackoutTriggered,
            gimmickCrashed = gimmickCrashed,
            rainbowUpgradeStep = rainbowUpgradeStep,
            jackpotWon = jackpotWon,
            creditPayoutBalls = creditPayoutBalls,
            reserveUpgraded = reserveUpgraded,
            reserveUpgradeTier = reserveUpgradeTier,
            stepUpTriggeredLevel = stepUpTriggeredLevel
        )
    }

    private data class ReserveUpgradeResult(
        val nextGrades: List<ReserveGrade>,
        val upgradedTo: ReserveGrade,
        val tier: Float
    )

    private fun nextReserveGrade(grade: ReserveGrade): ReserveGrade? = when (grade) {
        ReserveGrade.BLUE -> ReserveGrade.GREEN
        ReserveGrade.GREEN -> ReserveGrade.RED
        ReserveGrade.RED -> ReserveGrade.GOLD_ONI
        ReserveGrade.GOLD_ONI -> null
    }

    private fun upgradeTierFor(grade: ReserveGrade): Float = when (grade) {
        ReserveGrade.BLUE -> 0f
        ReserveGrade.GREEN -> 0.33f
        ReserveGrade.RED -> 0.67f
        ReserveGrade.GOLD_ONI -> 1.0f
    }

    /**
     * Triggers mid-spin 保留変化 (BLUE -> GREEN -> RED -> GOLD_ONI) on winning or hot escalations
     * without ever modifying the pre-rolled lottery outcome!
     */
    private fun tryMidSpinReserveUpgrade(
        currentGrades: List<ReserveGrade>,
        stage: Int
    ): ReserveUpgradeResult? {
        if (!currentWillWin && !currentIsHot) return null
        val triggerChance = when {
            state.isPracticeShowcase -> 1.0f
            currentWillWin -> when (stage) {
                1 -> 0.78f
                2 -> 0.84f
                else -> 0.90f
            }
            else -> when (stage) {
                1 -> 0.48f
                2 -> 0.56f
                else -> 0.62f
            }
        }
        if (triggerChance < 1.0f && rng.nextFloat() >= triggerChance) return null

        val frontOrb = currentGrades.firstOrNull()
        val frontNext = frontOrb?.let { nextReserveGrade(it) }
        if (frontNext != null) {
            val updatedGrades = listOf(frontNext) + currentGrades.drop(1)
            if (frontNext.ordinal > currentSpinGrade.ordinal) {
                currentSpinGrade = frontNext
            }
            upgradedThisSpin = true
            return ReserveUpgradeResult(
                nextGrades = updatedGrades,
                upgradedTo = frontNext,
                tier = upgradeTierFor(frontNext)
            )
        }

        val activeNext = nextReserveGrade(currentSpinGrade) ?: return null
        currentSpinGrade = activeNext
        upgradedThisSpin = true
        return ReserveUpgradeResult(
            nextGrades = currentGrades,
            upgradedTo = activeNext,
            tier = upgradeTierFor(activeNext)
        )
    }

    private fun shiftDigit(digit: Int, delta: Int): Int {
        val zeroBased = ((digit - 1 + delta) % 9 + 9) % 9
        return zeroBased + 1
    }

    private data class SpEntryInit(
        val archetype: SpReachArchetype,
        val titleTier: Int,
        val headline: String,
        val subline: String,
        val banner: String,
        val caption: String,
        val gauge: Float
    )

    private fun countQueuedWinningReserves(): Int = reserveOutcomes.count { it }

    private fun computeBonusRoundTitle(roundNow: Int, roundMax: Int, vStockCount: Int): String {
        if (vStockCount > 0) {
            return if (vStockCount > 1) {
                "★ V-STOCK ×$vStockCount 保留連濃厚!! ★"
            } else {
                "★ V-STOCK 保留連濃厚!! ★"
            }
        }
        val maxR = roundMax.coerceAtLeast(1)
        val halfRound = ((maxR + 1) / 2).coerceAtLeast(2)
        return when {
            roundNow <= 1 -> "ROUND 1 · 覚醒開眼!!"
            roundNow >= maxR -> "FINAL ROUND · RUSH突入ジャッジ!!"
            roundNow == halfRound -> "ROUND $roundNow · HALFWAY!!"
            roundNow == maxR - 1 -> "ROUND $roundNow · クライマックス突入!!"
            else -> "ROUND $roundNow · 出玉加速中!!"
        }
    }

    private fun rollTargetStepUp(shortenNormalMiss: Boolean, isHot: Boolean, hasSpReach: Boolean, maxPseudo: Int): Int {
        if (shortenNormalMiss) return 0
        val r = rng.nextFloat()
        return when {
            currentWillWin -> when {
                r < 0.48f -> 4
                r < 0.90f -> 3
                else -> 2
            }
            isHot -> when {
                r < 0.14f -> 4
                r < 0.72f -> 3
                else -> 2
            }
            hasSpReach || maxPseudo >= 2 -> when {
                r < 0.04f -> 4
                r < 0.34f -> 3
                r < 0.82f -> 2
                else -> 1
            }
            else -> when {
                r < 0.22f -> 2
                r < 0.58f -> 1
                else -> 0
            }
        }
    }

    private fun advanceStepUp(phase: SpinPhase, elapsed: Float, duration: Float, currentLevel: Int): Int {
        if (currentLevel >= currentTargetStepUp) return currentLevel
        val nextWanted = currentLevel + 1
        val threshold = when (phase) {
            SpinPhase.SPINNING -> if (currentMaxPseudo <= 1) {
                when (nextWanted) {
                    1 -> duration * 0.18f
                    2 -> duration * 0.44f
                    3 -> duration * 0.68f
                    else -> duration * 0.86f
                }
            } else {
                when (nextWanted) {
                    1 -> duration * 0.22f
                    2 -> duration * 0.60f
                    else -> Float.POSITIVE_INFINITY
                }
            }
            SpinPhase.PSEUDO_2 -> if (currentMaxPseudo >= 3) {
                when (nextWanted) {
                    1 -> 0.18f
                    2 -> 0.45f
                    3 -> 0.78f
                    else -> Float.POSITIVE_INFINITY
                }
            } else {
                when (nextWanted) {
                    1 -> 0.15f
                    2 -> 0.42f
                    3 -> 0.75f
                    else -> 1.22f
                }
            }
            SpinPhase.PSEUDO_3 -> when (nextWanted) {
                1 -> 0.22f
                2 -> 0.60f
                3 -> 1.05f
                else -> 1.48f
            }
            else -> Float.POSITIVE_INFINITY
        }
        return if (elapsed >= threshold) nextWanted else currentLevel
    }

    private fun spDurationFor(archetype: SpReachArchetype): Float = when (archetype) {
        SpReachArchetype.NORMAL_LONG -> SP_NORMAL_LONG_DURATION_SEC
        SpReachArchetype.BATTLE_CLASH -> SP_BATTLE_CLASH_DURATION_SEC
        SpReachArchetype.STORY_CLIMAX -> SP_STORY_CLIMAX_DURATION_SEC
    }

    private fun rollSpArchetype(): SpReachArchetype {
        if (state.isPracticeShowcase) return SpReachArchetype.BATTLE_CLASH
        val r = rng.nextFloat()
        return when {
            currentWillWin -> when {
                r < 0.34f -> SpReachArchetype.STORY_CLIMAX
                r < 0.84f -> SpReachArchetype.BATTLE_CLASH
                else -> SpReachArchetype.NORMAL_LONG
            }
            currentIsHot || currentMaxPseudo >= 3 || currentSpinGrade.ordinal >= ReserveGrade.RED.ordinal -> when {
                r < 0.22f -> SpReachArchetype.STORY_CLIMAX
                r < 0.72f -> SpReachArchetype.BATTLE_CLASH
                else -> SpReachArchetype.NORMAL_LONG
            }
            else -> when {
                r < 0.08f -> SpReachArchetype.STORY_CLIMAX
                r < 0.46f -> SpReachArchetype.BATTLE_CLASH
                else -> SpReachArchetype.NORMAL_LONG
            }
        }
    }

    private fun prepareSpReachEntry(m: MachineDefinition): SpEntryInit {
        val arch = rollSpArchetype()
        currentNormalLongWillEvolve = arch == SpReachArchetype.NORMAL_LONG &&
            (currentWillWin || currentIsHot || currentMaxPseudo >= 2) &&
            rng.nextFloat() < 0.25f
        normalLongEvolved = false
        spAct2Triggered = false
        spAct3Triggered = false
        spAct2ChanceUpFired = false
        val titleTier = rollSpTitleColorTier(arch)
        val headline = when (arch) {
            SpReachArchetype.STORY_CLIMAX -> "ストーリー · ${m.spReachTitle}"
            SpReachArchetype.BATTLE_CLASH -> m.spReachTitle
            SpReachArchetype.NORMAL_LONG -> "ロングリーチ · ${m.shortTitle}"
        }
        val banner = when (arch) {
            SpReachArchetype.STORY_CLIMAX -> "★ ストーリーリーチ!! ★"
            SpReachArchetype.BATTLE_CLASH -> "${m.spReachTitle}!!"
            SpReachArchetype.NORMAL_LONG -> "ロングリーチ!!"
        }
        val gauge = when (arch) {
            SpReachArchetype.BATTLE_CLASH -> 0.50f
            SpReachArchetype.STORY_CLIMAX -> 0.55f
            SpReachArchetype.NORMAL_LONG -> 0.50f
        }
        return SpEntryInit(
            archetype = arch,
            titleTier = titleTier,
            headline = headline,
            subline = spAct1Subline(m, titleTier, arch),
            banner = banner,
            caption = spStoryCaptionFor(arch, actStage = 1, m = m, chanceUpFired = false, finalCutInFired = false),
            gauge = gauge
        )
    }

    private fun spStoryCaptionFor(
        archetype: SpReachArchetype,
        actStage: Int,
        m: MachineDefinition,
        chanceUpFired: Boolean,
        finalCutInFired: Boolean
    ): String = when (archetype) {
        SpReachArchetype.STORY_CLIMAX -> when (actStage) {
            1 -> "第一章 · 運命の扉が開く…"
            2 -> if (chanceUpFired) "第二章 · 限界を超えた共鳴!! ★覚醒★" else "第二章 · 限界を超えた共鳴!!"
            else -> "最終章 · 奇跡を掴み取れ!!"
        }
        SpReachArchetype.BATTLE_CLASH -> when (actStage) {
            1 -> "開戦 · ${m.spReachTitle} 激突!!"
            2 -> if (chanceUpFired) "★ 反撃チャンスアップ!! 形勢逆転の一撃!! ★" else "拮抗する攻防!! 押し返せ!!"
            else -> if (finalCutInFired) "最終決戦!! ${m.cutInCallout}" else "限界突破の最終衝突!! 勝利を掴め!!"
        }
        SpReachArchetype.NORMAL_LONG -> when (actStage) {
            1 -> "ロングリーチ · 静寂の刻が張り詰める…"
            2 -> if (chanceUpFired) "★ 気配急変!! 図柄が脈動し始めた!! ★" else "図柄加速… 運命のラインへ迫る!!"
            else -> if (finalCutInFired) "最終局面!! 覚醒の閃光が走る!!" else "あと一押し… 運命の瞬間!!"
        }
    }

    private fun rollSpTitleColorTier(archetype: SpReachArchetype = SpReachArchetype.BATTLE_CLASH): Int {
        if (state.isPracticeShowcase) return 2
        val r = rng.nextFloat()
        if (archetype == SpReachArchetype.STORY_CLIMAX) {
            return when {
                currentWillWin -> when {
                    r < 0.24f -> 3 // 虹 (プレミア)
                    r < 0.80f -> 2 // 金
                    else -> 1      // 赤
                }
                else -> when {
                    r < 0.52f -> 2 // 金
                    else -> 1      // 赤
                }
            }
        }
        return when {
            currentWillWin -> when {
                r < 0.14f -> 3 // 虹 (プレミア)
                r < 0.60f -> 2 // 金
                r < 0.92f -> 1 // 赤
                else -> 0      // 白
            }
            currentIsHot || currentSpinGrade.ordinal >= ReserveGrade.RED.ordinal || currentMaxPseudo >= 2 -> when {
                r < 0.36f -> 2 // 金 (熱ハズレでも頻出し早バレ防止!)
                r < 0.82f -> 1 // 赤
                else -> 0      // 白
            }
            else -> when {
                r < 0.12f -> 2 // 金
                r < 0.50f -> 1 // 赤
                else -> 0      // 白
            }
        }
    }

    private fun spAct1Subline(
        m: MachineDefinition,
        titleTier: Int,
        archetype: SpReachArchetype = SpReachArchetype.BATTLE_CLASH
    ): String = when {
        archetype == SpReachArchetype.STORY_CLIMAX && titleTier >= 3 -> "★ 虹ストーリー!! 奇跡の刻が訪れる!? ★"
        archetype == SpReachArchetype.STORY_CLIMAX && titleTier == 2 -> "金ストーリーリーチ!! 期待度極大!!"
        archetype == SpReachArchetype.STORY_CLIMAX -> "ストーリーリーチ突入!! 運命が動き出す!!"
        titleTier == 3 -> "★ 虹タイトル出現!! 歓喜濃厚!? ★"
        titleTier == 2 -> "金タイトル!! 大チャンス到来!!"
        titleTier == 1 -> "赤タイトル!! 期待度上昇!!"
        else -> if (m.id.isHanemono) "V入賞で大当り!!" else "撃破で大当り!!"
    }

    private fun computeSpExpectationStars(
        phase: SpinPhase,
        archetype: SpReachArchetype = state.spArchetype
    ): Int {
        if (phase != SpinPhase.PSEUDO_3 && phase != SpinPhase.SP_REACH_BATTLE && phase != SpinPhase.PUSH_CLIMAX) {
            return 0
        }
        val base = when {
            state.isPracticeShowcase -> if (phase == SpinPhase.PUSH_CLIMAX) 5 else 4
            currentWillBlackout && phase == SpinPhase.PUSH_CLIMAX -> 5
            currentWillWin && currentSpinGrade == ReserveGrade.GOLD_ONI -> if (phase == SpinPhase.PUSH_CLIMAX) 5 else 4
            currentWillWin && (currentSpinGrade == ReserveGrade.RED || currentMaxPseudo >= 3) ->
                if (phase == SpinPhase.PUSH_CLIMAX) 5 else 4
            currentWillWin -> if (phase == SpinPhase.PSEUDO_3) 3 else 4
            currentIsHot && currentSpinGrade == ReserveGrade.GOLD_ONI -> 4
            currentIsHot && currentSpinGrade == ReserveGrade.RED -> 3
            phase == SpinPhase.PSEUDO_3 -> 3
            currentMaxPseudo >= 2 || currentSpinGrade == ReserveGrade.GREEN -> 3
            else -> 2
        }
        val boosted = if (archetype == SpReachArchetype.STORY_CLIMAX && phase != SpinPhase.PSEUDO_3) {
            minOf(base + 1, if (currentWillWin) 5 else 4)
        } else {
            base
        }
        return boosted.coerceIn(2, 5)
    }

    private fun beginSpin(
        grade: ReserveGrade,
        preRolledWin: Boolean,
        isHot: Boolean,
        reservesAtStart: Int = state.reserveCount
    ) {
        val m = settings.machine
        currentWillWin = preRolledWin
        currentIsHot = isHot
        currentSpinGrade = grade
        upgradedThisSpin = false
        currentWillRevive = false
        currentOchiburuActive = false
        spAct2Triggered = false
        spAct3Triggered = false
        spAct2ChanceUpFired = false
        currentTargetStepUp = 0
        currentNormalLongWillEvolve = false
        normalLongEvolved = false
        fishSwarmFiredThisSpin = false
        val shortenNormalMiss = !currentWillWin && !isHot && reservesAtStart >= 3
        currentStartedShortened = shortenNormalMiss
        currentHasSpReach = if (shortenNormalMiss) {
            false
        } else {
            currentWillWin || isHot || grade == ReserveGrade.GREEN || rng.nextFloat() < 0.16f
        }
        currentMaxPseudo = when {
            shortenNormalMiss -> 1
            currentWillWin && rng.nextFloat() < 0.74f -> 3
            currentWillWin -> 2
            isHot -> {
                val r = rng.nextFloat()
                when {
                    r < 0.30f -> 3
                    r < 0.85f -> 2
                    else -> 1
                }
            }
            grade == ReserveGrade.GREEN -> {
                val r = rng.nextFloat()
                when {
                    r < 0.15f -> 3
                    r < 0.70f -> 2
                    else -> 1
                }
            }
            currentHasSpReach && rng.nextFloat() < 0.55f -> 2
            else -> 1
        }
        val roll = rng.nextFloat()
        currentBonusBalls = if (m.bonusTiers.size >= 4) {
            when {
                roll < 0.10f -> m.bonusTiers[3]
                roll < 0.26f -> m.bonusTiers[2]
                roll < 0.56f -> m.bonusTiers[1]
                else -> m.bonusTiers[0]
            }
        } else {
            when {
                roll < 0.16f -> m.bonusTiers.last()
                roll < 0.52f -> m.bonusTiers[minOf(1, m.bonusTiers.lastIndex)]
                else -> m.bonusTiers.first()
            }
        }
        currentWillBlackout = currentWillWin && currentBonusBalls >= 6000 && rng.nextFloat() < 0.55f
        currentEntersRush = (settings.specMode == MachineSpecMode.PRACTICE) || (roll < m.rushEntryRate)
        targetDigit = if (currentWillWin) {
            if (currentBonusBalls >= 3000) 7 else listOf(3, 5, 7)[rng.nextInt(3)]
        } else {
            rng.nextInt(1, 10)
        }
        lockedRightDigit = if (currentMaxPseudo >= 2 || currentHasSpReach) {
            targetDigit
        } else {
            shiftDigit(targetDigit, 2)
        }
        currentTargetStepUp = rollTargetStepUp(shortenNormalMiss, isHot, currentHasSpReach, currentMaxPseudo)
        reelTickAccum = 0f
        state = state.copy(
            machineId = m.id,
            phase = SpinPhase.SPINNING,
            phaseElapsed = 0f,
            pseudoCount = 1,
            totalSpins = state.totalSpins + 1,
            pushPromptActive = false,
            reelStopMask = 0,
            reelBounceTimers = Triple(0f, 0f, 0f),
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spArchetype = SpReachArchetype.BATTLE_CLASH,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 0,
            headlineText = if (isHot) m.sakiBareCallout else "",
            sublineText = ""
        )
    }

    private fun beginNearMissReveal(willRevive: Boolean): GameLoopTriggers {
        currentWillRevive = willRevive
        currentOchiburuActive = false
        val offset = if (willRevive) -1 else if (rng.nextBoolean()) 1 else -1
        nearMissCenterDigit = shiftDigit(targetDigit, offset)
        state = state.copy(
            phase = SpinPhase.NEAR_MISS_REVEAL,
            phaseElapsed = 0f,
            pushPromptActive = false,
            pushMashGauge = 0f,
            ochiburuDrop = 0f,
            bgmMode = BGM_IDLE,
            reelDigits = Triple(targetDigit, nearMissCenterDigit, targetDigit),
            reelStopMask = 7,
            reelBounceTimers = Triple(0f, 1.0f, 0f),
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            headlineText = "…あと1コマ!!",
            sublineText = "まだ終わらない…!?",
            bannerText = "",
            bannerTimer = 0f,
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 0
        )
        return GameLoopTriggers()
    }

    private fun resolvePushClimax(): GameLoopTriggers {
        currentOchiburuActive = false
        return if (currentWillWin) {
            val isTopTier = currentBonusBalls >= settings.machine.bonusTiers.last()
            if (!state.isPracticeShowcase &&
                !settings.machineId.isHanemono &&
                isTopTier &&
                rng.nextFloat() < 0.22f
            ) {
                beginZenkaitenFreeze(balls = currentBonusBalls, digit = 7)
            } else if (!state.isPracticeShowcase &&
                !currentWillBlackout &&
                rng.nextFloat() < 0.22f
            ) {
                beginNearMissReveal(willRevive = true)
            } else if (currentWillBlackout) {
                beginBlackoutFreeze(
                    balls = currentBonusBalls,
                    entersRush = currentEntersRush,
                    digit = targetDigit
                )
            } else {
                triggerGimmickCrashAndBonus(
                    balls = currentBonusBalls,
                    entersRush = currentEntersRush,
                    digit = targetDigit
                )
            }
        } else {
            beginNearMissReveal(willRevive = false)
        }
    }

    private fun beginBlackoutFreeze(balls: Int, entersRush: Boolean, digit: Int): GameLoopTriggers {
        currentBonusBalls = balls
        currentEntersRush = entersRush
        targetDigit = digit
        currentWillRevive = false
        state = state.copy(
            phase = SpinPhase.BLACKOUT_FREEZE,
            phaseElapsed = 0f,
            pushPromptActive = false,
            ochiburuDrop = 0f,
            blackoutAlpha = 1.0f,
            reelStopMask = 7,
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            denchuOpen = false,
            denchuOpenTimer = 0f,
            leftShootWarningActive = false,
            leftShootWarningTimer = 0f,
            bgmMode = BGM_SILENCE_FREEZE,
            headlineText = "プチュン...",
            sublineText = "",
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 0
        )
        return GameLoopTriggers(blackoutTriggered = true)
    }

    private fun beginZenkaitenFreeze(balls: Int, digit: Int = 7): GameLoopTriggers {
        currentBonusBalls = balls
        currentEntersRush = true
        targetDigit = digit
        currentWillRevive = false
        state = state.copy(
            machineId = settings.machineId,
            phase = SpinPhase.ZENKAITEN_FREEZE,
            phaseElapsed = 0f,
            zenkaitenProgress = 0f,
            reelDigits = Triple(1, 1, 1),
            reelStopMask = 0,
            reelBounceTimers = Triple(0f, 0f, 0f),
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            rainbowStrobe = true,
            vLampLit = true,
            rightShootGuided = true,
            bgmMode = BGM_SILENCE_FREEZE,
            headlineText = "★ プレミア全回転フリーズ ★",
            sublineText = "全図柄同期回転 · 超大当り＋RUSH濃厚!!",
            bannerText = "★ 全回転フリーズ降臨!! ★",
            bannerTimer = ZENKAITEN_FREEZE_DURATION_SEC,
            cameraShake = 0.45f,
            pushPromptActive = false,
            pushMashGauge = 0f,
            ochiburuDrop = 0f,
            blackoutAlpha = 0f,
            denchuOpen = false,
            denchuOpenTimer = 0f,
            leftShootWarningActive = false,
            leftShootWarningTimer = 0f,
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 0
        )
        return GameLoopTriggers(zenkaitenTriggered = true)
    }

    private fun triggerGimmickCrashAndBonus(
        balls: Int,
        entersRush: Boolean,
        digit: Int,
        isRevival: Boolean = false
    ): GameLoopTriggers {
        val m = settings.machine
        currentEntersRush = entersRush
        currentWillRevive = false
        val nextCombo = state.feverCombo + 1
        val label = when {
            balls >= 12000 -> when (m.id) {
                MachineId.PRISM_AURORA -> "プリズム∞ 12000 AURORA BONUS!!"
                MachineId.SOLAR_EMPEROR -> "天照 12000 SOLAR BONUS!!"
                MachineId.COSMIC_LEVIATHAN -> "星海神Ω 12000 COSMIC BONUS!!"
                MachineId.CHRONOS_OVERDRIVE -> "クロノスX 12000 OVERDRIVE BONUS!!"
                else -> "超12000 BONUS!!"
            }
            balls >= 10500 -> if (m.id == MachineId.DRAGON_PHOENIX) "龍凰Ω 10500 MILLENNIUM BONUS!!" else "極限 10500 BONUS!!"
            balls >= 9000 -> when (m.id) {
                MachineId.STELLAR_ANGEL -> "蒼星 9000 INFINITY BONUS!!"
                MachineId.ABYSSAL_TIDE -> "深淵海皇 9000 ABYSSAL BONUS!!"
                else -> "極限 9000 BONUS!!"
            }
            balls >= 7500 -> if (m.id == MachineId.RAIJIN_GOD) "雷神 7500 GOD BONUS!!" else "超 7500 BONUS!!"
            balls >= 6000 -> when (m.id) {
                MachineId.SENGOKU_ZAN -> "覇刀乱舞 6000 BONUS!!"
                MachineId.STELLAR_ANGEL -> "蒼星 6000 BONUS!!"
                MachineId.CRIMSON_VALKYRIE -> "紅蓮 6000 VALKYRIE BONUS!!"
                MachineId.SOLAR_EMPEROR -> "天照 6000 SOLAR BONUS!!"
                MachineId.COSMIC_LEVIATHAN -> "星海神Ω 6000 COSMIC BONUS!!"
                MachineId.MIDNIGHT_JAZZ_CASINO -> "紅玉カジノ 6000 VIP JACKPOT!!"
                MachineId.CHRONOS_OVERDRIVE -> "クロノスX 6000 CHRONOS BONUS!!"
                MachineId.GOLD_TOWER_DESTINY -> "ゴールドタワー 一撃 6000 DESTINY BONUS!!"
                else -> "超 6000 BONUS!!"
            }
            balls >= 4800 -> when (m.id) {
                MachineId.CYBER_KRUUN -> "電脳16R 4800 CYBER BONUS!!"
                else -> "16R 4800 BONUS!!"
            }
            balls >= 4500 -> when (m.id) {
                MachineId.LUPIN_TRIGGER -> "怪盗 4500 GOLD BONUS!!"
                MachineId.HAOU_FIST -> "覇王 4500 BONUS!!"
                MachineId.EVA_IMPACT -> "IMPACT 4500 BONUS!!"
                else -> "超 4500 BONUS!!"
            }
            balls >= 3000 -> "3000 BONUS!!"
            else -> "${balls} BONUS!!"
        }
        val maxRounds = when {
            m.id.isHanemono && balls >= 2400 -> 16
            m.id.isHanemono && balls >= 1200 -> 10
            m.id.isHanemono -> 6
            balls >= 9000 -> 10
            balls >= 6000 -> 10
            balls >= 3000 -> 10
            balls >= 1500 -> 10
            else -> 6
        }
        val nextHits = (state.hitHistoryIsRush + entersRush).takeLast(12)
        bonusIdleAccum = 0f
        bonusAutoTickAccum = 0f
        state = state.copy(
            machineId = m.id,
            phase = SpinPhase.GIMMICK_CRASH,
            phaseElapsed = 0f,
            reelDigits = Triple(digit, digit, digit),
            reelStopMask = 7,
            reelBounceTimers = Triple(1.0f, 1.0f, 1.0f),
            spActStage = 0,
            spTitleColorTier = 0,
            chanceUpFlash = 0f,
            isRevivalReveal = isRevival,
            stepUpLevel = 0,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = "",
            bonusVStockCount = 0,
            feverCombo = nextCombo,
            totalJackpots = state.totalJackpots + 1,
            hitHistoryIsRush = nextHits,
            attackerCombo = 0,
            bonusTypeLabel = label,
            bonusTargetBalls = balls,
            bonusDisplayBalls = balls,
            bonusPaidBalls = 0,
            bonusRoundNow = 1,
            bonusRoundMax = maxRounds,
            attackerBallCountInRound = 0,
            pushPromptActive = false,
            blackoutAlpha = 0f,
            zenkaitenProgress = 0f,
            gimmickDropProgress = 0.08f,
            shutterCloseProgress = 0.0f,
            ochiburuDrop = 0f,
            cameraShake = 1.0f,
            glassShatterFlash = if (isRevival) 1.0f else 0.92f,
            cutInFlash = if (isRevival) 1.0f else 0.95f,
            denchuOpen = false,
            denchuOpenTimer = 0f,
            attackerOpen = true,
            vLampLit = balls >= 3000,
            rainbowStrobe = balls >= 6000,
            rightShootGuided = true,
            leftShootWarningActive = false,
            leftShootWarningTimer = 0f,
            bgmMode = BGM_BONUS,
            headlineText = if (isRevival) "★ 衝撃!! 復活大当り!! ★" else label,
            sublineText = when {
                isRevival -> label
                nextCombo > 1 -> "${nextCombo}連チャン!! 出玉覚醒!!"
                else -> "巨大役物落下!! 大当り!!"
            },
            bannerText = if (isRevival) "★ 衝撃!! 復活大当り!! ★" else label,
            bannerTimer = 3.2f,
            reserveUpgradeFlash = 0f,
            reserveUpgradedTo = null,
            spExpectationStars = 0
        )
        return GameLoopTriggers(
            glassShattered = isRevival,
            gimmickCrashed = true,
            shutterSlammed = true,
            jackpotWon = true,
            revivalTriggered = isRevival
        )
    }

    private fun enterBonusPayout() {
        val isHanemono = settings.machineId.isHanemono
        val vStockCount = countQueuedWinningReserves()
        val roundTitle = computeBonusRoundTitle(1, state.bonusRoundMax, vStockCount)
        bonusIdleAccum = 0f
        bonusAutoTickAccum = 0f
        state = state.copy(
            phase = SpinPhase.BONUS_PAYOUT,
            phaseElapsed = 0f,
            gimmickDropProgress = 0.0f,
            reelStopMask = 7,
            isRevivalReveal = false,
            stepUpLevel = 0,
            spBattleClashGauge = 0.5f,
            spStoryCaption = "",
            bonusRoundTitle = roundTitle,
            bonusVStockCount = vStockCount,
            bonusDisplayBalls = state.bonusTargetBalls,
            bonusRoundNow = 1,
            attackerBallCountInRound = 0,
            denchuOpen = false,
            denchuOpenTimer = 0f,
            attackerOpen = true,
            rightShootGuided = true,
            leftShootWarningActive = false,
            leftShootWarningTimer = 0f,
            bgmMode = BGM_BONUS,
            headlineText = state.bonusTypeLabel,
            sublineText = if (isHanemono) {
                "▶▶ 機械羽根フル開放!! 16R出玉消化中!! ▶▶"
            } else {
                "▶▶ 右打ちで大型アタッカーを狙え!! ▶▶"
            }
        )
    }

    private fun finishBonusToRushOrNormal() {
        val m = settings.machine
        bonusIdleAccum = 0f
        bonusAutoTickAccum = 0f
        if (currentEntersRush) {
            state = state.copy(
                phase = SpinPhase.RUSH_ST,
                phaseElapsed = 0f,
                reelStopMask = 0,
                isRevivalReveal = false,
                stepUpLevel = 0,
                spBattleClashGauge = 0.5f,
                spStoryCaption = "",
                bonusRoundTitle = "",
                bonusVStockCount = 0,
                rushSpinsLeft = m.stSpins,
                attackerBallCountInRound = 0,
                denchuOpen = true,
                denchuOpenTimer = 6.0f,
                attackerOpen = false,
                vLampLit = false,
                rainbowStrobe = false,
                rightShootGuided = true,
                leftShootWarningActive = false,
                leftShootWarningTimer = 0f,
                bgmMode = BGM_RUSH,
                headlineText = "${m.rushTitle} 突入!!",
                sublineText = "右打ち継続 · ST ${m.stSpins}回 (${settings.rushStyle.label})",
                bannerText = "${m.rushTitle} 突入!!",
                bannerTimer = 2.4f
            )
        } else {
            state = state.copy(
                phase = SpinPhase.IDLE,
                feverCombo = 0,
                phaseElapsed = 0f,
                reelStopMask = 7,
                isRevivalReveal = false,
                stepUpLevel = 0,
                spArchetype = SpReachArchetype.BATTLE_CLASH,
                spBattleClashGauge = 0.5f,
                spStoryCaption = "",
                bonusRoundTitle = "",
                bonusVStockCount = 0,
                attackerBallCountInRound = 0,
                denchuOpen = false,
                denchuOpenTimer = 0f,
                attackerOpen = false,
                vLampLit = false,
                rainbowStrobe = false,
                rightShootGuided = false,
                leftShootWarningActive = false,
                leftShootWarningTimer = 0f,
                bgmMode = BGM_IDLE,
                headlineText = "BONUS 終了",
                sublineText = "左打ちに戻してください",
                bannerText = "左打ちに戻してください",
                bannerTimer = 2.0f
            )
        }
    }
}
