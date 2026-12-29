package com.vzone.pachinko.telemetry

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Six-Act Full-Screen 3D Dive State Machine & Real-Time Telemetry Ledger for
 * VZone's 3rd pillar: `V-METRIC // PROTOCOL-0` (100% original VZone IP).
 *
 * Seamlessly bridges real 480 Hz C++20 pachinko ball physics into full-screen 3D spatial choreography:
 * 0. `CABINET_IDLE`           — 3/4 CAD wireframe cabinet, multi-ball trails, live scatter radar & RNG log
 * 1. `SPIN_ACTIVE`            — 3D dot-matrix reels spinning; fracture cracks appear on hot reserve
 * 2. `REACH_NODE_DIVE`        — Camera punches straight through glass into 3D Node Network -> Polyhedron Cage
 *                               -> Red Laser Caliper -> Millimeter Ruler & `押 PUSH` climax
 * 3. `DOUBLING_STATIC_JACKPOT`— Radial web -> `倍加 DOUBLING (1->16)` -> full-screen `砂嵐 STATIC` & overflow
 *                               logs -> 220 ms dead-silent `プツン` cut -> white/emerald detonation
 * 4. `CONDUIT_PAYOUT_FLIGHT`  — First-person high-speed dive (`00 地表 -> 06 導管層 -> A6 電光筒 -> A7 軌条`)
 *                               counting up `+15` PCS per right-shoot hit -> `門 GATE 99%` -> `R U S H` slam
 * 5. `HORIZON_RUSH`           — `事象地平 HORIZON` (720-particle rotating 3D torus ST, 70 spins, 85% chain)
 * 6. `BRIDGE_SYNC_REACH`      — `架橋 BRIDGE // 同期 SYNC (01/15 -> 15/15)` high-speed neon highway rhythm sprint!
 */
enum class TelemetryAct {
    CABINET_IDLE,
    SPIN_ACTIVE,
    REACH_NODE_DIVE,
    DOUBLING_STATIC_JACKPOT,
    CONDUIT_PAYOUT_FLIGHT,
    HORIZON_RUSH,
    BRIDGE_SYNC_REACH
}

data class TelemetryLogEntry(
    val timestampText: String,
    val message: String,
    val accent: Int // 0 = dim white, 1 = emerald, 2 = crimson, 3 = cyan
)

data class TelemetryTriggers(
    val bgmMode: Int = 0, // 0=Idle, 1=SpBattle, 2=Bonus, 3=Rush, 4=SilenceFreeze
    val nodePingProgress: Float = -1f,
    val doublingStep: Int = 0,
    val staticBurstIntensity: Float = 0f,
    val conduitWhooshDepth: Float = -1f,
    val rushSlamFired: Boolean = false,
    val bridgeSyncStep: Int = 0,
    val pushSlamFired: Boolean = false,
    val attackerPayoutCreditBalls: Int = 0,
    val denchuOpen: Boolean = false,
    val attackerOpen: Boolean = false
)

data class TelemetrySnapshot(
    val act: TelemetryAct = TelemetryAct.CABINET_IDLE,
    val actProgress: Float = 0f,
    val actElapsedSec: Float = 0f,
    val diveBlend: Float = 0f, // 0 = outside 3/4 cabinet, 1 = full-screen inside 3D dive
    val depthLayerIndex: Int = 0, // 0..5 (地表 -> 境界膜 -> 散乱林 -> 軌道面 -> 環門 -> 事象地平)
    val depthMeters: Float = 0f,
    val credits: Int = 300,
    val totalSpins: Int = 0,
    val totalHits: Int = 0,
    val rushChain: Int = 0,
    val reserveCount: Int = 0,
    val reelDigits: IntArray = intArrayOf(7, 8, 9),
    val reelsLockedMask: Int = 7, // bit0=L, bit1=C, bit2=R
    val fractureIntensity: Float = 0f,
    val remainingNodesFloat: Float = 17f,
    val caliperMm: Float = 0.20f,
    val pushPromptActive: Boolean = false,
    val doublingCount: Int = 1,
    val staticIntensity: Float = 0f,
    val silenceBlackout: Boolean = false,
    val conduitStageIndex: Int = 0, // 0=地表, 1=06導管層, 2=A6電光筒, 3=A7軌条
    val payoutEarned: Int = 0,
    val payoutTarget: Int = 1500,
    val payoutRound: Int = 1,
    val payoutMaxRounds: Int = 10,
    val gateSlamPhase: Float = 0f, // >0 during final GATE 99% -> RUSH slam at end of conduit
    val rushSpinsLeft: Int = 0,
    val rushMaxSpins: Int = 70,
    val bridgeSyncStep: Int = 0, // 0..15
    val lastRngCode: Int = 669166,
    val balanceDelta: Int = 0,
    val ballsOut: Int = 0,
    val ballsIn: Int = 0,
    val spinsPer1K: Float = 18.4f,
    val isRightShootPhase: Boolean = false,
    val highRatePractice: Boolean = true,
    val statusBanner: String = "PROTOCOL-0 // STANDBY",
    val logs: List<TelemetryLogEntry> = emptyList()
)

class TelemetryDiveEngine(seed: Long = 0x564D4554L) {

    companion object {
        const val MAX_RESERVES = 4
        const val PAYOUT_TARGET_NORMAL = 1500
        const val PAYOUT_TARGET_RUSH = 3000
        const val RUSH_MAX_SPINS = 70
        const val AUTHENTIC_WIN_PROB = 1f / 319.7f
        const val PRACTICE_WIN_PROB = 1f / 7.5f
        const val RUSH_HIT_PROB_AUTHENTIC = 1f / 37.5f // 1 - (1 - 1/37.5)^70 ≈ 85.0%
        const val RUSH_HIT_PROB_PRACTICE = 1f / 8.0f

        val DEPTH_LAYER_NAMES = arrayOf(
            "0. 地表",
            "1. 境界膜",
            "2. 散乱林",
            "3. 軌道面",
            "4. 環門",
            "5. 事象地平"
        )
    }

    private val rng = Random(seed)
    private var act = TelemetryAct.CABINET_IDLE
    private var actElapsed = 0f
    private var totalElapsed = 0f
    private var diveBlend = 0f

    // Reserve queue: each entry is (isWin, isReach, rngCode, targetDigit)
    private data class ReserveTicket(
        val isWin: Boolean,
        val isReach: Boolean,
        val rngCode: Int,
        val digit: Int,
        val isDemo: Boolean = false
    )

    private val reserveQueue = ArrayDeque<ReserveTicket>(MAX_RESERVES + 2)
    private var currentTicket: ReserveTicket? = null

    private var totalSpins = 0
    private var totalHits = 0
    private var rushChain = 0
    private var rushSpinsLeft = 0
    private var creditsSnapshot = 300
    private var startCredits = 300
    private var ballsOut = 0
    private var ballsIn = 0

    private val reels = intArrayOf(7, 8, 9)
    private var reelsLockedMask = 7
    private var fractureIntensity = 0f

    // Dive / Climax tracking
    private var lastNodePingBucket = -1
    private var pushResolved = false
    private var pushPressedByUser = false
    private var lastDoublingStage = 0
    private var lastStaticBurstBucket = -1
    private var payoutEarned = 0
    private var payoutTarget = PAYOUT_TARGET_NORMAL
    private var lastConduitStage = -1
    private var rushSlamSent = false
    private var bridgeBeatTimer = 0f
    private var bridgeSyncStep = 0
    private var rushSpinTimer = 0f
    private var lastRngCode = 669166
    private var highRatePractice = true

    // Real-time physical instrumentation
    val scatterSectors = FloatArray(6) { 0.30f }
    val deltaHistory = FloatArray(48) { 0f }
    private var deltaCursor = 0
    private var deltaSampleAccum = 0f
    private val logRing = ArrayDeque<TelemetryLogEntry>(10)

    init {
        pushLog("SYSTEM BOOT // V-METRIC P-0", 3)
        pushLog("PHYSICS 480HZ SYNC OK", 1)
    }

    fun setHighRatePractice(enabled: Boolean) {
        highRatePractice = enabled
        pushLog(if (enabled) "MODE > 演習確率 1/7.5" else "MODE > 実機確率 1/319.7", 3)
    }

    fun isHighRatePractice(): Boolean = highRatePractice

    fun reset() {
        act = TelemetryAct.CABINET_IDLE
        actElapsed = 0f
        diveBlend = 0f
        reserveQueue.clear()
        currentTicket = null
        totalSpins = 0
        totalHits = 0
        rushChain = 0
        rushSpinsLeft = 0
        creditsSnapshot = 300
        startCredits = 300
        ballsOut = 0
        ballsIn = 0
        reels[0] = 7; reels[1] = 8; reels[2] = 9
        reelsLockedMask = 7
        fractureIntensity = 0f
        lastNodePingBucket = -1
        pushResolved = false
        pushPressedByUser = false
        lastDoublingStage = 0
        lastStaticBurstBucket = -1
        payoutEarned = 0
        payoutTarget = PAYOUT_TARGET_NORMAL
        lastConduitStage = -1
        rushSlamSent = false
        bridgeSyncStep = 0
        bridgeBeatTimer = 0f
        rushSpinTimer = 0f
        scatterSectors.fill(0.30f)
        deltaHistory.fill(0f)
        logRing.clear()
        pushLog("RESET // PROTOCOL-0 READY", 3)
    }

    /** Records a real physical pin collision into the 6-axis hexagonal scatter radar (A..F). */
    fun recordPinImpact(boardX: Float, boardY: Float, speed: Float) {
        if (speed < 0.25f) return
        val nx = (boardX / 0.20f).coerceIn(-1f, 1f)
        val ny = ((boardY - 0.27f) / 0.22f).coerceIn(-1f, 1f)
        val sector = when {
            ny >= 0.30f && nx < 0f -> 0  // A: Upper-Left Bukkomi
            ny >= 0.30f && nx >= 0f -> 1 // B: Upper-Right Ten/Shoulder
            ny in -0.25f..0.30f && nx < 0f -> 2  // C: Mid-Left Michi
            ny in -0.25f..0.30f && nx >= 0f -> 3 // D: Mid-Right Highway
            nx < 0f -> 4                          // E: Lower-Left Inochi
            else -> 5                             // F: Lower-Right Attacker
        }
        scatterSectors[sector] = (scatterSectors[sector] + (speed * 0.085f).coerceAtMost(0.28f)).coerceAtMost(1.0f)
    }

    fun recordBallLaunched(count: Int) {
        if (count > 0) ballsOut += count
    }

    fun onHesoEntry(count: Int = 1) {
        repeat(count.coerceAtLeast(0)) {
            ballsIn += 3
            if (reserveQueue.size < MAX_RESERVES) {
                val code = 100_000 + rng.nextInt(899_999)
                lastRngCode = code
                val winProb = if (highRatePractice) PRACTICE_WIN_PROB else AUTHENTIC_WIN_PROB
                val isWin = rng.nextFloat() < winProb
                val isReach = isWin || rng.nextFloat() < (if (highRatePractice) 0.38f else 0.14f)
                val digit = if (isWin) intArrayOf(1, 3, 7)[rng.nextInt(3)] else (1 + rng.nextInt(9))
                reserveQueue.addLast(ReserveTicket(isWin, isReach, code, digit))
                pushLog("球 捕捉 LOCK // 保留 ${reserveQueue.size}/$MAX_RESERVES", 1)
                if (isReach) {
                    fractureIntensity = (fractureIntensity + 0.45f).coerceAtMost(1f)
                }
            }
        }
    }

    /**
     * Immediately triggers a guaranteed full 6-Act showcase (Reach Node Dive -> Doubling -> Static
     * -> Conduit Flight -> RUSH Event Horizon -> Bridge Sync) so the player can experience the full
     * audiovisual spectacle on demand!
     */
    fun triggerDemoShowcase() {
        val code = 777_000 + rng.nextInt(999)
        lastRngCode = code
        when (act) {
            TelemetryAct.HORIZON_RUSH -> {
                // Inside RUSH -> jump straight into Bridge Sync Reach (guaranteed win!)
                currentTicket = ReserveTicket(isWin = true, isReach = true, rngCode = code, digit = 7, isDemo = true)
                reels[0] = 4; reels[2] = 4
                enterAct(TelemetryAct.BRIDGE_SYNC_REACH)
                pushLog("DEMO > 架橋 BRIDGE 同期開始", 1)
            }
            TelemetryAct.CABINET_IDLE, TelemetryAct.SPIN_ACTIVE -> {
                val digit = intArrayOf(1, 7)[rng.nextInt(2)]
                currentTicket = ReserveTicket(isWin = true, isReach = true, rngCode = code, digit = digit, isDemo = true)
                reels[0] = digit; reels[2] = digit; reelsLockedMask = 5
                fractureIntensity = 1.0f
                totalSpins++
                enterAct(TelemetryAct.REACH_NODE_DIVE)
                pushLog("LINK > 強制収束 DIVE #$digit$digit$digit", 2)
            }
            TelemetryAct.REACH_NODE_DIVE -> {
                // Fast-forward push slam if already diving
                pressPush()
            }
            TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> {
                // Top up remaining payout to enter GATE 99% -> RUSH right away!
                payoutEarned = payoutTarget
            }
            else -> Unit
        }
    }

    /** User slams PUSH (tapping screen or PUSH button during Reach Node Dive or Gate Climax). */
    fun pressPush(): Boolean {
        if (act == TelemetryAct.REACH_NODE_DIVE && actElapsed >= 2.2f && !pushResolved) {
            pushPressedByUser = true
            pushResolved = true
            return true
        }
        if (act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT && payoutEarned >= payoutTarget && !rushSlamSent) {
            pushPressedByUser = true
            return true
        }
        return false
    }

    fun step(
        dt: Float,
        currentCredits: Int,
        frameAttackerEntries: Int = 0,
        frameDenchuEntries: Int = 0
    ): TelemetryTriggers {
        val safeDt = dt.coerceIn(0.001f, 0.05f)
        totalElapsed += safeDt
        actElapsed += safeDt
        creditsSnapshot = currentCredits

        // Gentle radar decay so active impact zones pulse visibly
        for (i in scatterSectors.indices) {
            scatterSectors[i] = (scatterSectors[i] - safeDt * 0.085f).coerceAtLeast(0.18f)
        }
        fractureIntensity = (fractureIntensity - safeDt * 0.14f).coerceAtLeast(0f)

        deltaSampleAccum += safeDt
        if (deltaSampleAccum >= 0.35f) {
            deltaSampleAccum = 0f
            deltaHistory[deltaCursor] = (creditsSnapshot - startCredits).toFloat()
            deltaCursor = (deltaCursor + 1) % deltaHistory.size
        }

        // Smooth camera dive transition into/out of full-screen 3D space
        val targetDive = when (act) {
            TelemetryAct.CABINET_IDLE, TelemetryAct.SPIN_ACTIVE -> 0f
            else -> 1f
        }
        val blendSpeed = if (targetDive > diveBlend) 3.4f else 2.6f
        diveBlend += (targetDive - diveBlend) * (safeDt * blendSpeed).coerceAtMost(1f)
        if (abs(diveBlend - targetDive) < 0.002f) diveBlend = targetDive

        var nodePing = -1f
        var doublingStep = 0
        var staticBurst = 0f
        var conduitWhoosh = -1f
        var rushSlam = false
        var bridgeStepTrig = 0
        var pushSlam = false
        var payoutCreditBalls = 0

        when (act) {
            TelemetryAct.CABINET_IDLE -> {
                if (reserveQueue.isNotEmpty()) {
                    startNextNormalSpin()
                }
            }

            TelemetryAct.SPIN_ACTIVE -> {
                val tk = currentTicket
                val spinDur = if (tk?.isReach == true) 1.55f else 1.25f
                val u = (actElapsed / spinDur).coerceIn(0f, 1f)
                // Rapidly cycle unlocked dot-matrix digits
                val cycle = ((totalElapsed * 24f).toInt())
                if (u < 0.42f) {
                    reelsLockedMask = 0
                    reels[0] = 1 + (cycle % 9)
                    reels[1] = 1 + ((cycle + 3) % 9)
                    reels[2] = 1 + ((cycle + 6) % 9)
                } else if (u < 0.72f) {
                    reelsLockedMask = 1
                    reels[0] = tk?.digit ?: 3
                    reels[1] = 1 + ((cycle + 2) % 9)
                    reels[2] = 1 + ((cycle + 5) % 9)
                } else if (tk?.isReach == true) {
                    // Left & Right matched -> FRACTURE & DIVE THROUGH GLASS!!
                    reelsLockedMask = 5
                    reels[0] = tk.digit
                    reels[2] = tk.digit
                    reels[1] = 1 + ((cycle + 1) % 9)
                    fractureIntensity = (0.45f + (u - 0.72f) * 2.0f).coerceAtMost(1f)
                    if (u >= 0.98f) {
                        enterAct(TelemetryAct.REACH_NODE_DIVE)
                        pushLog("LINK > 経路網 DIVE // ${tk.digit}-${tk.digit}", 3)
                    }
                } else {
                    // Normal clean miss
                    reelsLockedMask = 7
                    val d = tk?.digit ?: 4
                    reels[0] = d
                    reels[1] = 1 + ((d + 2) % 9)
                    reels[2] = 1 + ((d + 5) % 9)
                    if (u >= 0.99f) {
                        pushLog("乱数 ${tk?.rngCode ?: lastRngCode} 不一致", 0)
                        currentTicket = null
                        enterAct(TelemetryAct.CABINET_IDLE)
                    }
                }
            }

            TelemetryAct.REACH_NODE_DIVE -> {
                val tk = currentTicket
                val totalDur = 5.40f
                val u = (actElapsed / totalDur).coerceIn(0f, 1f)
                // Accelerating sonar node pings as remaining nodes converge toward 0.00!
                val bucket = floor(u * 14f).toInt().coerceIn(0, 13)
                if (bucket != lastNodePingBucket && u < 0.86f) {
                    lastNodePingBucket = bucket
                    nodePing = (bucket / 13f).coerceIn(0f, 1f)
                }
                if (pushPressedByUser) {
                    pushPressedByUser = false
                    pushSlam = true
                    resolveReachOutcome(tk)
                } else if (u >= 0.95f && !pushResolved) {
                    pushResolved = true
                    pushSlam = true
                    resolveReachOutcome(tk)
                }
            }

            TelemetryAct.DOUBLING_STATIC_JACKPOT -> {
                val totalDur = 5.60f
                val u = (actElapsed / totalDur).coerceIn(0f, 1f)
                // Phase 1 (0.14..0.46): 倍加 DOUBLING (1 -> 2 -> 4 -> 8 -> 16)
                if (u in 0.14f..0.46f) {
                    val stage = (1 + ((u - 0.14f) / 0.32f * 5f).toInt()).coerceIn(1, 5)
                    if (stage > lastDoublingStage) {
                        lastDoublingStage = stage
                        doublingStep = stage
                        pushLog("倍加 DOUBLING x${1 shl (stage - 1)}", 1)
                    }
                }
                // Phase 2 (0.46..0.85): 砂嵐 STATIC + terminal overflow databend
                if (u in 0.46f..0.85f) {
                    val sb = floor((u - 0.46f) / 0.095f).toInt()
                    if (sb != lastStaticBurstBucket) {
                        lastStaticBurstBucket = sb
                        staticBurst = (0.72f + 0.07f * sb).coerceAtMost(1f)
                        if (sb == 0) pushLog("砂嵐 STATIC // OVERFLOW 4", 2)
                    }
                }
                if (u >= 0.995f) {
                    payoutEarned = 0
                    payoutTarget = if (rushChain > 1) PAYOUT_TARGET_RUSH else PAYOUT_TARGET_NORMAL
                    lastConduitStage = -1
                    rushSlamSent = false
                    enterAct(TelemetryAct.CONDUIT_PAYOUT_FLIGHT)
                    conduitWhoosh = 0.25f
                    pushLog("放出許可 $payoutTarget PCS // 導管層", 1)
                }
            }

            TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> {
                // Real right-shoot Attacker physics hits grant +150 PCS each (10 hits = 1500 PCS!),
                // plus steady automated conduit progress (~340 PCS/sec) so the flight never stalls if player watches!
                if (frameAttackerEntries > 0 && payoutEarned < payoutTarget) {
                    val add = frameAttackerEntries * 150
                    payoutEarned = (payoutEarned + add).coerceAtMost(payoutTarget)
                    payoutCreditBalls += frameAttackerEntries * 15
                    ballsIn += frameAttackerEntries * 15
                }
                if (payoutEarned < payoutTarget) {
                    val autoStep = (safeDt * 340f).toInt().coerceAtLeast(if (actElapsed > 0.2f) 4 else 0)
                    val prev = payoutEarned
                    payoutEarned = (payoutEarned + autoStep).coerceAtMost(payoutTarget)
                    if ((payoutEarned / 150) > (prev / 150)) {
                        payoutCreditBalls += 15
                        ballsIn += 15
                    }
                    val stage = ((payoutEarned.toFloat() / payoutTarget) * 4f).toInt().coerceIn(0, 3)
                    if (stage != lastConduitStage) {
                        lastConduitStage = stage
                        conduitWhoosh = (stage + 1) / 4f
                        val label = when (stage) {
                            0 -> "00 地表 SURFACE"
                            1 -> "06 導管層 CONDUIT"
                            2 -> "A6 電光筒 LED TUBE"
                            else -> "A7 軌条 RAILWAY"
                        }
                        pushLog("層通過 > $label", 3)
                    }
                    // Reset timer once payout finishes so GATE 99% -> RUSH slam has crisp 2.2s beat
                    if (payoutEarned >= payoutTarget) {
                        actElapsed = 0f
                        pushLog("門 GATE 99% // -6 MM", 2)
                    }
                } else {
                    // Climax GATE 99% -> RUSH Slam -> Enter 事象地平 HORIZON!
                    if ((actElapsed >= 0.85f || pushPressedByUser) && !rushSlamSent) {
                        pushPressedByUser = false
                        rushSlamSent = true
                        rushSlam = true
                        pushLog("突入 > 事象地平 HORIZON RUSH", 1)
                    }
                    if (actElapsed >= 2.25f) {
                        rushSpinsLeft = RUSH_MAX_SPINS
                        rushSpinTimer = 0f
                        enterAct(TelemetryAct.HORIZON_RUSH)
                    }
                }
            }

            TelemetryAct.HORIZON_RUSH -> {
                // High-speed 720-particle 3D Torus ST (both real right-shoot Denchu hits & rapid auto-tempo!)
                val speedMult = if (frameDenchuEntries > 0) 2.2f else 1.0f
                if (frameDenchuEntries > 0) {
                    ballsIn += frameDenchuEntries * 3
                }
                rushSpinTimer += safeDt * speedMult
                val cycle = ((totalElapsed * 28f).toInt())
                reels[0] = 1 + (cycle % 9)
                reels[1] = 1 + ((cycle + 3) % 9)
                reels[2] = 1 + ((cycle + 6) % 9)
                reelsLockedMask = 0

                if (rushSpinTimer >= 0.82f) {
                    rushSpinTimer = 0f
                    if (rushSpinsLeft > 0) {
                        rushSpinsLeft--
                        totalSpins++
                        val code = 100_000 + rng.nextInt(899_999)
                        lastRngCode = code
                        val hitProb = if (highRatePractice) RUSH_HIT_PROB_PRACTICE else RUSH_HIT_PROB_AUTHENTIC
                        val isWin = rng.nextFloat() < hitProb
                        val isBridgeReach = isWin || (rng.nextFloat() < 0.14f)
                        if (isBridgeReach) {
                            val d = if (isWin) intArrayOf(1, 3, 7)[rng.nextInt(3)] else (2 + rng.nextInt(7))
                            currentTicket = ReserveTicket(isWin = isWin, isReach = true, rngCode = code, digit = d)
                            reels[0] = d; reels[2] = d; reelsLockedMask = 5
                            enterAct(TelemetryAct.BRIDGE_SYNC_REACH)
                            pushLog("架橋 BRIDGE // 同期開始 $d-$d", 1)
                        } else if (rushSpinsLeft == 0) {
                            pushLog("事象地平 終了 // 連鎖 $rushChain", 0)
                            rushChain = 0
                            enterAct(TelemetryAct.CABINET_IDLE)
                        }
                    }
                }
            }

            TelemetryAct.BRIDGE_SYNC_REACH -> {
                // 15-beat neon wireframe highway sync sprint (架橋 BRIDGE // 同期 SYNC 01/15 -> 15/15)!
                bridgeBeatTimer += safeDt
                val beatPeriod = 0.185f
                if (bridgeBeatTimer >= beatPeriod && bridgeSyncStep < 15) {
                    bridgeBeatTimer -= beatPeriod
                    bridgeSyncStep++
                    bridgeStepTrig = bridgeSyncStep
                }
                if (bridgeSyncStep >= 15 && actElapsed >= 3.25f) {
                    val tk = currentTicket
                    if (tk?.isWin == true) {
                        val d = tk.digit
                        reels[0] = d; reels[1] = d; reels[2] = d; reelsLockedMask = 7
                        totalHits++
                        rushChain++
                        enterAct(TelemetryAct.DOUBLING_STATIC_JACKPOT)
                        pushLog("完全同期 15/15 // 連鎖 $rushChain!!", 1)
                    } else {
                        pushLog("同期喪失 // 事象地平 継続", 0)
                        currentTicket = null
                        if (rushSpinsLeft > 0) {
                            enterAct(TelemetryAct.HORIZON_RUSH)
                        } else {
                            rushChain = 0
                            enterAct(TelemetryAct.CABINET_IDLE)
                        }
                    }
                }
            }
        }

        val desiredBgm = when (act) {
            TelemetryAct.CABINET_IDLE, TelemetryAct.SPIN_ACTIVE -> 0
            TelemetryAct.REACH_NODE_DIVE -> 1
            TelemetryAct.DOUBLING_STATIC_JACKPOT -> {
                val u = (actElapsed / 5.60f).coerceIn(0f, 1f)
                if (u in 0.86f..0.94f) 4 else 2 // Dead-silent 220ms プツン freeze before Conduit detonation!
            }
            TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> 2
            TelemetryAct.HORIZON_RUSH, TelemetryAct.BRIDGE_SYNC_REACH -> 3
        }

        return TelemetryTriggers(
            bgmMode = desiredBgm,
            nodePingProgress = nodePing,
            doublingStep = doublingStep,
            staticBurstIntensity = staticBurst,
            conduitWhooshDepth = conduitWhoosh,
            rushSlamFired = rushSlam,
            bridgeSyncStep = bridgeStepTrig,
            pushSlamFired = pushSlam,
            attackerPayoutCreditBalls = payoutCreditBalls,
            denchuOpen = (act == TelemetryAct.HORIZON_RUSH || act == TelemetryAct.BRIDGE_SYNC_REACH),
            attackerOpen = (act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT && payoutEarned < payoutTarget)
        )
    }

    fun snapshot(): TelemetrySnapshot {
        val (progress, depthLayer, depthM, status) = when (act) {
            TelemetryAct.CABINET_IDLE -> Quad(0f, 0, 0f, "V-METRIC // PROTOCOL-0")
            TelemetryAct.SPIN_ACTIVE -> Quad((actElapsed / 1.4f).coerceIn(0f, 1f), 1, 14.2f, "乱数照合 // SCANNING")
            TelemetryAct.REACH_NODE_DIVE -> {
                val u = (actElapsed / 5.40f).coerceIn(0f, 1f)
                Quad(u, (2 + (u * 2f).toInt()).coerceIn(2, 4), 80f + u * 640f, "経路網 // NODE DIVE")
            }
            TelemetryAct.DOUBLING_STATIC_JACKPOT -> {
                val u = (actElapsed / 5.60f).coerceIn(0f, 1f)
                val label = when {
                    u < 0.46f -> "倍加 // DOUBLING"
                    u < 0.86f -> "砂嵐 // STATIC OVERFLOW"
                    else -> "零点収束 // CONVERGENCE"
                }
                Quad(u, 4, 820f + u * 480f, label)
            }
            TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> {
                val u = if (payoutTarget > 0) (payoutEarned.toFloat() / payoutTarget).coerceIn(0f, 1f) else 1f
                val lbl = if (payoutEarned >= payoutTarget) "門 GATE 99% // RUSH 突入" else "導管層 // 放出許可 $payoutTarget"
                Quad(u, 4, 800f + u * 1650f, lbl)
            }
            TelemetryAct.HORIZON_RUSH -> {
                val u = (1f - rushSpinsLeft.toFloat() / RUSH_MAX_SPINS).coerceIn(0f, 1f)
                Quad(u, 5, 2930f + sin(totalElapsed * 0.7f) * 35f, "05 事象地平 // HORIZON RUSH")
            }
            TelemetryAct.BRIDGE_SYNC_REACH -> {
                val u = (bridgeSyncStep / 15f).coerceIn(0f, 1f)
                Quad(u, 5, 3120f + u * 240f, "架橋 BRIDGE // 同期 SYNC")
            }
        }

        val remNodes = when (act) {
            TelemetryAct.REACH_NODE_DIVE -> {
                val u = (actElapsed / 5.40f).coerceIn(0f, 1f)
                if (u < 0.50f) (17f * (1f - u * 1.80f)).coerceAtLeast(1.9f)
                else (1.90f * (1f - ((u - 0.50f) / 0.44f).coerceIn(0f, 1f))).coerceAtLeast(0.05f)
            }
            else -> 0f
        }
        val caliper = when (act) {
            TelemetryAct.REACH_NODE_DIVE -> {
                val u = (actElapsed / 5.40f).coerceIn(0f, 1f)
                (0.20f * (1f - ((u - 0.65f) / 0.25f).coerceIn(0f, 1f))).coerceAtLeast(0.01f)
            }
            else -> 0.20f
        }
        val pushActive = (act == TelemetryAct.REACH_NODE_DIVE && actElapsed in 3.65f..5.25f && !pushResolved) ||
            (act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT && payoutEarned >= payoutTarget && !rushSlamSent)

        val doublingVal = if (act == TelemetryAct.DOUBLING_STATIC_JACKPOT) {
            1 shl (lastDoublingStage.coerceIn(1, 5) - 1)
        } else 1
        val staticInt = if (act == TelemetryAct.DOUBLING_STATIC_JACKPOT) {
            val u = (actElapsed / 5.60f).coerceIn(0f, 1f)
            if (u in 0.46f..0.86f) (0.65f + 0.35f * sin(totalElapsed * 42f)).coerceIn(0f, 1f) else 0f
        } else 0f
        val blackout = (act == TelemetryAct.DOUBLING_STATIC_JACKPOT && (actElapsed / 5.60f) in 0.86f..0.935f)
        val gatePhase = if (act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT && payoutEarned >= payoutTarget) {
            (actElapsed / 2.25f).coerceIn(0f, 1f)
        } else 0f

        val spinsPer1K = if (ballsOut >= 25) {
            (totalSpins.toFloat() * 250f / ballsOut.toFloat()).coerceIn(0f, 99.9f)
        } else 18.4f

        val round = if (payoutTarget > 0) {
            (1 + (payoutEarned * 10 / payoutTarget)).coerceIn(1, 10)
        } else 1

        return TelemetrySnapshot(
            act = act,
            actProgress = progress,
            actElapsedSec = actElapsed,
            diveBlend = diveBlend,
            depthLayerIndex = depthLayer,
            depthMeters = depthM,
            credits = creditsSnapshot,
            totalSpins = totalSpins,
            totalHits = totalHits,
            rushChain = rushChain,
            reserveCount = reserveQueue.size,
            reelDigits = reels.copyOf(),
            reelsLockedMask = reelsLockedMask,
            fractureIntensity = fractureIntensity,
            remainingNodesFloat = remNodes,
            caliperMm = caliper,
            pushPromptActive = pushActive,
            doublingCount = doublingVal,
            staticIntensity = staticInt,
            silenceBlackout = blackout,
            conduitStageIndex = lastConduitStage.coerceIn(0, 3),
            payoutEarned = payoutEarned,
            payoutTarget = payoutTarget,
            payoutRound = round,
            payoutMaxRounds = 10,
            gateSlamPhase = gatePhase,
            rushSpinsLeft = rushSpinsLeft,
            rushMaxSpins = RUSH_MAX_SPINS,
            bridgeSyncStep = bridgeSyncStep,
            lastRngCode = lastRngCode,
            balanceDelta = creditsSnapshot - startCredits,
            ballsOut = ballsOut,
            ballsIn = ballsIn,
            spinsPer1K = spinsPer1K,
            isRightShootPhase = (act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT ||
                act == TelemetryAct.HORIZON_RUSH ||
                act == TelemetryAct.BRIDGE_SYNC_REACH),
            highRatePractice = highRatePractice,
            statusBanner = status,
            logs = logRing.toList()
        )
    }

    private fun startNextNormalSpin() {
        val tk = reserveQueue.removeFirstOrNull() ?: return
        currentTicket = tk
        totalSpins++
        lastRngCode = tk.rngCode
        reelsLockedMask = 0
        enterAct(TelemetryAct.SPIN_ACTIVE)
    }

    private fun resolveReachOutcome(tk: ReserveTicket?) {
        if (tk?.isWin == true) {
            val d = tk.digit
            reels[0] = d; reels[1] = d; reels[2] = d; reelsLockedMask = 7
            totalHits++
            rushChain = maxOf(1, rushChain + 1)
            enterAct(TelemetryAct.DOUBLING_STATIC_JACKPOT)
            pushLog("収束 LOCKED // $d-$d-$d 確定!!", 1)
        } else {
            val d = tk?.digit ?: 3
            reels[0] = d; reels[2] = d; reels[1] = 1 + (d % 9); reelsLockedMask = 7
            pushLog("誤差 -0.02MM // 不一致 REJECT", 0)
            currentTicket = null
            enterAct(TelemetryAct.CABINET_IDLE)
        }
    }

    private fun enterAct(next: TelemetryAct) {
        act = next
        actElapsed = 0f
        lastNodePingBucket = -1
        pushResolved = false
        pushPressedByUser = false
        lastDoublingStage = 0
        lastStaticBurstBucket = -1
        bridgeSyncStep = 0
        bridgeBeatTimer = 0f
    }

    private fun pushLog(msg: String, accent: Int) {
        val sec = totalElapsed.toInt()
        val m = (sec / 60) % 60
        val s = sec % 60
        val ts = "%02d:%02d".format(m, s)
        if (logRing.size >= 8) logRing.removeFirst()
        logRing.addLast(TelemetryLogEntry(ts, msg, accent))
    }

    private data class Quad(val a: Float, val b: Int, val c: Float, val d: String)
}
