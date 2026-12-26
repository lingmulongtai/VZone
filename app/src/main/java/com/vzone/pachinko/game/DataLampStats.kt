package com.vzone.pachinko.game

/**
 * Live parlor Data Lamp analytics:
 * - Tracks 回転率 (/1,000円 = Heso spins per 250 balls spent)
 * - Tracks total spins, Kruun entries, V-Zone hits, max Rush chain, and net ball slump curve!
 */
data class DataLampSnapshot(
    val totalSpins: Int = 0,
    val totalBallsSpent: Int = 0,
    val netBalanceBalls: Int = 0,
    val spinsPer1k: Float = 0f,
    val kruunEntries: Int = 0,
    val vZoneHits: Int = 0,
    val maxRushChain: Int = 0,
    val slumpHistory: List<Int> = listOf(0)
)

class DataLampTracker {
    companion object {
        private const val INITIAL_CREDITS = 250
        private const val MAX_HISTORY_POINTS = 64
    }

    private val history = ArrayList<Int>(MAX_HISTORY_POINTS).apply { add(0) }
    private var lastSampledFired = 0
    private var maxChain = 0

    var snapshot: DataLampSnapshot = DataLampSnapshot()
        private set

    fun reset() {
        history.clear()
        history.add(0)
        lastSampledFired = 0
        maxChain = 0
        snapshot = DataLampSnapshot()
    }

    fun record(
        credits: Int,
        ballsFired: Int,
        hesoHits: Int,
        vZoneHits: Int,
        kruunEntries: Int,
        currentRushChain: Int
    ) {
        if (currentRushChain > maxChain) maxChain = currentRushChain
        val net = credits - INITIAL_CREDITS
        val spinsPer1k = if (ballsFired >= 10) {
            (hesoHits.toFloat() / ballsFired.toFloat()) * 250f
        } else {
            0f
        }

        // Sample slump curve every 4 fired balls or on major balance swing
        if (ballsFired - lastSampledFired >= 4 || kotlin.math.abs(net - history.last()) >= 40) {
            lastSampledFired = ballsFired
            history.add(net)
            if (history.size > MAX_HISTORY_POINTS) {
                history.removeAt(0)
            }
        }

        snapshot = DataLampSnapshot(
            totalSpins = hesoHits,
            totalBallsSpent = ballsFired,
            netBalanceBalls = net,
            spinsPer1k = spinsPer1k,
            kruunEntries = kruunEntries,
            vZoneHits = vZoneHits,
            maxRushChain = maxChain,
            slumpHistory = history.toList()
        )
    }
}
