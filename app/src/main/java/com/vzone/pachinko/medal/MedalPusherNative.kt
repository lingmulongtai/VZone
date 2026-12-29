package com.vzone.pachinko.medal

/**
 * Snapshot of one simulation frame from C++20 `vzone::MedalWorld`.
 */
data class MedalTelemetrySnapshot(
    val credits: Long = 300L,
    val activeBodies: Int = 0,
    val totalDropped: Int = 0,
    val totalPaidOut: Int = 0,
    val framePayoutMedals: Int = 0,
    val framePayoutCount: Int = 0,
    val frameCheckerHits: Int = 0,
    val jackpotPool: Int = 300,
    val pusherZ: Float = -0.022f,
    val slotDigit0: Int = 7,
    val slotDigit1: Int = 7,
    val slotDigit2: Int = 7,
    val slotPhase: Int = SLOT_PHASE_IDLE,
    val slotGlow: Float = 0f,
    val towerRemainingCount: Int = 70
) {
    companion object {
        const val SLOT_PHASE_IDLE = 0
        const val SLOT_PHASE_SPINNING = 1
        const val SLOT_PHASE_WIN = 2
        const val SLOT_PHASE_JACKPOT = 3
    }
}

/**
 * Thread-safe JNI wrapper around the native C++20 3D arcade medal pusher engine (`vzone::MedalWorld`)
 * and low-latency Oboe metallic coin-clatter audio engine (`vzone::AudioEngine`).
 */
class MedalPusherNative : AutoCloseable {
    private val lock = Any()
    private var handle: Long = nativeCreate()
    private val telemetryBuffer = FloatArray(TELEMETRY_FLOATS)

    fun startAudio(): Boolean = synchronized(lock) {
        if (handle != 0L) nativeStartAudio(handle) else false
    }

    fun stopAudio() = synchronized(lock) {
        if (handle != 0L) nativeStopAudio(handle)
    }

    fun setMuted(muted: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetMuted(handle, muted)
    }

    fun reset() = synchronized(lock) {
        if (handle != 0L) nativeReset(handle)
    }

    fun dropMedal(aimNorm: Float): Boolean = synchronized(lock) {
        if (handle == 0L) return false
        val safeAim = if (aimNorm.isFinite()) aimNorm.coerceIn(-1f, 1f) else 0f
        nativeDropMedal(handle, safeAim)
    }

    fun spawnTowerBonus() = synchronized(lock) {
        if (handle != 0L) nativeSpawnTowerBonus(handle)
    }

    fun triggerJackpotShower(count: Int = 55) = synchronized(lock) {
        if (handle != 0L) nativeTriggerJackpotShower(handle, count.coerceIn(1, 200))
    }

    fun addCredits(delta: Long) = synchronized(lock) {
        if (handle != 0L) nativeAddCredits(handle, delta)
    }

    fun getCreditsLong(): Long = synchronized(lock) {
        if (handle != 0L) nativeGetCreditsLong(handle) else 0L
    }

    fun stepAndRead(
        dt: Float,
        bodiesOut: FloatArray
    ): Pair<Int, MedalTelemetrySnapshot> = synchronized(lock) {
        if (handle == 0L) return 0 to MedalTelemetrySnapshot()
        val safeDt = if (dt.isFinite()) dt.coerceIn(0f, 0.1f) else 0f
        val activeCount = nativeStepAndRead(handle, safeDt, bodiesOut, telemetryBuffer)
        val exactCredits = nativeGetCreditsLong(handle)
        val snapshot = MedalTelemetrySnapshot(
            credits = exactCredits,
            activeBodies = telemetryBuffer[1].toInt(),
            totalDropped = telemetryBuffer[2].toInt(),
            totalPaidOut = telemetryBuffer[3].toInt(),
            framePayoutMedals = telemetryBuffer[4].toInt(),
            framePayoutCount = telemetryBuffer[5].toInt(),
            frameCheckerHits = telemetryBuffer[6].toInt(),
            jackpotPool = telemetryBuffer[7].toInt(),
            pusherZ = telemetryBuffer[8],
            slotDigit0 = telemetryBuffer[9].toInt(),
            slotDigit1 = telemetryBuffer[10].toInt(),
            slotDigit2 = telemetryBuffer[11].toInt(),
            slotPhase = telemetryBuffer[12].toInt(),
            slotGlow = telemetryBuffer[13],
            towerRemainingCount = telemetryBuffer[14].toInt()
        )
        return activeCount to snapshot
    }

    override fun close() = synchronized(lock) {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    companion object {
        const val MAX_MEDALS = 360
        const val FLOATS_PER_BODY = 8
        const val TELEMETRY_FLOATS = 15

        const val KIND_SILVER_1 = 0
        const val KIND_GOLD_10 = 1
        const val KIND_CANDY_BLUE_25 = 2
        const val KIND_CANDY_RED_50 = 3

        fun decodeKind(packedKindFloat: Float): Int = packedKindFloat.toInt() and 0x03
        fun decodeVariant(packedKindFloat: Float): Int = (packedKindFloat.toInt() ushr 2) and 0x03

        init {
            System.loadLibrary("vzone_native")
        }

        @JvmStatic private external fun nativeCreate(): Long
        @JvmStatic private external fun nativeDestroy(handle: Long)
        @JvmStatic private external fun nativeStartAudio(handle: Long): Boolean
        @JvmStatic private external fun nativeStopAudio(handle: Long)
        @JvmStatic private external fun nativeSetMuted(handle: Long, muted: Boolean)
        @JvmStatic private external fun nativeReset(handle: Long)
        @JvmStatic private external fun nativeDropMedal(handle: Long, aimNorm: Float): Boolean
        @JvmStatic private external fun nativeSpawnTowerBonus(handle: Long)
        @JvmStatic private external fun nativeTriggerJackpotShower(handle: Long, count: Int)
        @JvmStatic private external fun nativeAddCredits(handle: Long, delta: Long)
        @JvmStatic private external fun nativeGetCreditsLong(handle: Long): Long
        @JvmStatic private external fun nativeStepAndRead(
            handle: Long,
            dt: Float,
            bodiesOut: FloatArray,
            telemetryOut: FloatArray
        ): Int
    }
}
