package com.vzone.pachinko.nativebridge

data class PinSpec(
    val x: Float,
    val y: Float,
    val shaftRadius: Float,
    val headRadius: Float,
    val group: Int
)

data class RailSpec(
    val ax: Float,
    val ay: Float,
    val bx: Float,
    val by: Float,
    val halfThickness: Float,
    val kind: Int
)

data class WindmillSpec(
    val x: Float,
    val y: Float,
    val radius: Float,
    val hubRadius: Float
)

data class PocketSpec(
    val x: Float,
    val y: Float,
    val radius: Float,
    val kind: Int
)

data class VGateSpec(
    val pivotX: Float,
    val pivotY: Float,
    val armLength: Float,
    val halfThickness: Float
)

data class BoardGeometry(
    val pins: List<PinSpec>,
    val rails: List<RailSpec>,
    val windmills: List<WindmillSpec>,
    val pockets: List<PocketSpec>,
    val vGate: VGateSpec
)

data class SimulationTelemetry(
    val credits: Int = 250,
    val ballsFired: Int = 0,
    val activeBalls: Int = 0,
    val hesoHits: Int = 0,
    val vZoneHits: Int = 0,
    val sideHits: Int = 0,
    val outCount: Int = 0,
    val handlePower: Float = 0.50f,
    val lastLaunchSpeed: Float = 0f,
    val gateAngle: Float = 0f,
    val leftWindmillAngle: Float = 0f,
    val rightWindmillAngle: Float = 0f,
    val vZoneGlow: Float = 0f,
    val hesoGlow: Float = 0f,
    val frameLaunches: Int = 0,
    val frameHesoEntries: Int = 0,
    val frameVZoneEntries: Int = 0,
    val frameSideEntries: Int = 0,
    val frameMaxPinImpact: Float = 0f,
    val frameMaxPinImpactX: Float = 0f,
    val frameMaxPinImpactY: Float = 0f,
    val kruunCount: Int = 0,
    val kruunActiveBalls: Int = 0,
    val kruunGlow: Float = 0f,
    val frameKruunEntries: Int = 0,
    val frameAttackerEntries: Int = 0,
    val throughGlow: Float = 0f,
    val denchuGlow: Float = 0f,
    val attackerGlow: Float = 0f,
    val frameThroughEntries: Int = 0,
    val frameDenchuEntries: Int = 0,
    val denchuHits: Int = 0,
    val attackerHits: Int = 0,
    val throughHits: Int = 0,
    val wingOpenAngle: Float = 0f,
    val frameRightHighwayDrops: Int = 0,
    val rightHighwayDrops: Int = 0,
    val creditsLong: Long = 250L,
    val thirdWindmillAngle: Float = 0f,
    val rouletteWheelAngle: Float = 0f,
    val frameBumperHits: Int = 0,
    val bumperGlow: Float = 0f,
    val frameUpperKruunDrops: Int = 0
)

class VZoneNative : AutoCloseable {
    private val lock = Any()
    private var handle: Long = nativeCreate()
    private val telemetryBuffer = FloatArray(42)

    fun startAudio(): Boolean = synchronized(lock) {
        if (handle != 0L) nativeStartAudio(handle) else false
    }

    fun stopAudio() = synchronized(lock) {
        if (handle != 0L) nativeStopAudio(handle)
    }

    fun setMuted(muted: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetMuted(handle, muted)
    }

    fun setBgmMode(mode: Int) = synchronized(lock) {
        if (handle != 0L) nativeSetBgmMode(handle, mode)
    }

    fun setBgmMuted(muted: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetBgmMuted(handle, muted)
    }

    fun setMachineTheme(themeIndex: Int) = synchronized(lock) {
        if (handle != 0L) nativeSetMachineTheme(handle, themeIndex.coerceIn(0, MACHINE_THEME_TELEMETRY_PROTOCOL))
    }

    fun setBgmTheme(themeIndex: Int) = synchronized(lock) {
        if (handle != 0L) {
            val safe = if (themeIndex < 0) BGM_THEME_FOLLOW_MACHINE else themeIndex.coerceIn(0, MACHINE_THEME_TELEMETRY_PROTOCOL)
            nativeSetBgmTheme(handle, safe)
        }
    }

    fun setBgmVolume(volume: Float) = synchronized(lock) {
        if (handle != 0L) {
            val safe = if (volume.isFinite()) volume.coerceIn(0f, 1.5f) else 1f
            nativeSetBgmVolume(handle, safe)
        }
    }

    fun setSfxVolume(volume: Float) = synchronized(lock) {
        if (handle != 0L) {
            val safe = if (volume.isFinite()) volume.coerceIn(0f, 1.5f) else 1f
            nativeSetSfxVolume(handle, safe)
        }
    }

    fun setParlorAmbienceEnabled(enabled: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetParlorAmbienceEnabled(handle, enabled)
    }

    fun triggerFx(fxKind: Int, param: Float = 0.5f) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, fxKind, param)
    }

    fun triggerSakiBareAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_SAKI_BARE, 0.5f)
    }

    fun triggerFeverFanfareAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_FEVER_FANFARE, 0.5f)
    }

    fun triggerReachTickAudio(progress: Float) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_REACH_TICK, progress.coerceIn(0f, 1f))
    }

    fun triggerNailHammerAudio(pitchSeed: Float = 0.5f) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_NAIL_HAMMER, pitchSeed.coerceIn(0f, 1f))
    }

    fun triggerGimmickCrashAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_GIMMICK_CRASH, 0.5f)
    }

    fun triggerGlassShatterAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_GLASS_SHATTER, 0.5f)
    }

    fun triggerPushSlamAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_PUSH_SLAM, 0.5f)
    }

    fun triggerBlackoutPuchunAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_BLACKOUT_PUCHUN, 0.5f)
    }

    fun triggerRainbowUpgradeAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_RAINBOW_UPGRADE, 0.5f)
    }

    fun triggerShutterSlamAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_SHUTTER_SLAM, 0.5f)
    }

    fun triggerPushMashAudio(chargeProgress: Float) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_PUSH_MASH, chargeProgress.coerceIn(0f, 1f))
    }

    fun triggerThroughZipAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_THROUGH_ZIP, 0.5f)
    }

    fun triggerAttackerComboAudio(comboStep: Int) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_ATTACKER_COMBO, comboStep.coerceIn(0, 15).toFloat())
    }

    fun triggerLeftShootWarningAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerLeftShootWarningAudio(handle)
    }

    fun triggerBillAcceptAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_BILL_ACCEPT_WHIR, 0.5f)
    }

    fun triggerIcCardSlideAudio(inserted: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_IC_CARD_SLIDE, if (inserted) 1f else 0f)
    }

    fun triggerBallTrayDispenseAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_BALL_TRAY_DISPENSE, 0.5f)
    }

    fun triggerStaffCallChimeAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_STAFF_CALL_CHIME, 0.5f)
    }

    fun triggerReserveUpgradeAudio(tier: Float) = synchronized(lock) {
        if (handle != 0L) {
            val safeTier = if (tier.isFinite()) tier.coerceIn(0f, 1f) else 0.5f
            nativeTriggerFx(handle, FX_RESERVE_UPGRADE, safeTier)
        }
    }

    fun triggerZenkaitenFanfareAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_ZENKAITEN_FANFARE, 0.5f)
    }

    fun triggerStepUpChimeAudio(level: Int) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_STEP_UP_CHIME, level.coerceIn(1, 4) / 4f)
    }

    fun triggerBumperKickAudio(intensity: Float = 2.5f) = synchronized(lock) {
        if (handle != 0L) {
            val safe = if (intensity.isFinite()) intensity.coerceIn(0.5f, 5.0f) else 2.5f
            nativeTriggerFx(handle, FX_BUMPER_KICK, safe)
        }
    }

    fun triggerTelemetryNodePingAudio(progress: Float) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_NODE_PING, progress.coerceIn(0f, 1f))
    }

    fun triggerTelemetryDoublingAudio(stepNorm: Float) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_DOUBLING_PULSE, stepNorm.coerceIn(0f, 1f))
    }

    fun triggerTelemetryStaticAudio(intensity: Float = 0.8f) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_STATIC_BURST, intensity.coerceIn(0f, 1f))
    }

    fun triggerTelemetryConduitAudio(depthNorm: Float = 0.5f) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_CONDUIT_WHOOSH, depthNorm.coerceIn(0f, 1f))
    }

    fun triggerTelemetryRushSlamAudio() = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_RUSH_SLAM, 1f)
    }

    fun triggerTelemetryBridgeSyncAudio(stepNorm: Float) = synchronized(lock) {
        if (handle != 0L) nativeTriggerFx(handle, FX_TELEMETRY_BRIDGE_SYNC, stepNorm.coerceIn(0f, 1f))
    }

    fun setBoardMode(mode: Int) = synchronized(lock) {
        if (handle != 0L) nativeSetBoardMode(handle, mode)
    }

    fun setDenchuOpen(open: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetDenchuOpen(handle, open)
    }

    fun setAttackerOpen(open: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetAttackerOpen(handle, open)
    }

    fun setHandle(power: Float, shooting: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetHandle(handle, power.coerceIn(0f, 1f), shooting)
    }

    fun setNailLabOffsets(
        inochiDeltaMm: Float,
        michiDeltaMm: Float,
        yoriDeltaMm: Float,
        rightWarpDeltaMm: Float
    ) = synchronized(lock) {
        if (handle != 0L) {
            nativeSetNailLabOffsets(handle, inochiDeltaMm, michiDeltaMm, yoriDeltaMm, rightWarpDeltaMm)
        }
    }

    fun fireOnce(powerOverride: Float = -1f): Boolean = synchronized(lock) {
        if (handle != 0L) nativeFireOnce(handle, powerOverride) else false
    }

    fun reset() = synchronized(lock) {
        if (handle != 0L) nativeReset(handle)
    }

    fun addCredits(delta: Int) = synchronized(lock) {
        if (handle != 0L) nativeAddCredits(handle, delta)
    }

    fun getCreditsLong(): Long = synchronized(lock) {
        if (handle != 0L) nativeGetCreditsLong(handle) else 0L
    }

    fun addCreditsLong(delta: Long) = synchronized(lock) {
        if (handle != 0L) nativeAddCreditsLong(handle, delta)
    }

    fun setAutoRefill(enabled: Boolean) = synchronized(lock) {
        if (handle != 0L) nativeSetAutoRefill(handle, enabled)
    }

    fun stepAndRead(deltaSeconds: Float, ballTransformsOut: FloatArray): Pair<Int, SimulationTelemetry> = synchronized(lock) {
        if (handle == 0L) return 0 to SimulationTelemetry()
        val active = nativeStepAndRead(handle, deltaSeconds, ballTransformsOut, telemetryBuffer)
        val exactCredits = nativeGetCreditsLong(handle)
        val telemetry = SimulationTelemetry(
            credits = exactCredits.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            ballsFired = telemetryBuffer[1].toInt(),
            activeBalls = telemetryBuffer[2].toInt(),
            hesoHits = telemetryBuffer[3].toInt(),
            vZoneHits = telemetryBuffer[4].toInt(),
            sideHits = telemetryBuffer[5].toInt(),
            outCount = telemetryBuffer[6].toInt(),
            handlePower = telemetryBuffer[7],
            lastLaunchSpeed = telemetryBuffer[8],
            gateAngle = telemetryBuffer[9],
            leftWindmillAngle = telemetryBuffer[10],
            rightWindmillAngle = telemetryBuffer[11],
            vZoneGlow = telemetryBuffer[12],
            hesoGlow = telemetryBuffer[13],
            frameLaunches = telemetryBuffer[14].toInt(),
            frameHesoEntries = telemetryBuffer[15].toInt(),
            frameVZoneEntries = telemetryBuffer[16].toInt(),
            frameSideEntries = telemetryBuffer[17].toInt(),
            frameMaxPinImpact = telemetryBuffer[18],
            frameMaxPinImpactX = telemetryBuffer[19],
            frameMaxPinImpactY = telemetryBuffer[20],
            kruunCount = telemetryBuffer[21].toInt(),
            kruunActiveBalls = telemetryBuffer[22].toInt(),
            kruunGlow = telemetryBuffer[23],
            frameKruunEntries = telemetryBuffer[24].toInt(),
            frameAttackerEntries = telemetryBuffer[25].toInt(),
            throughGlow = telemetryBuffer[26],
            denchuGlow = telemetryBuffer[27],
            attackerGlow = telemetryBuffer[28],
            frameThroughEntries = telemetryBuffer[29].toInt(),
            frameDenchuEntries = telemetryBuffer[30].toInt(),
            denchuHits = telemetryBuffer[31].toInt(),
            attackerHits = telemetryBuffer[32].toInt(),
            throughHits = telemetryBuffer[33].toInt(),
            wingOpenAngle = telemetryBuffer[34],
            frameRightHighwayDrops = telemetryBuffer[35].toInt(),
            rightHighwayDrops = telemetryBuffer[36].toInt(),
            creditsLong = exactCredits,
            thirdWindmillAngle = telemetryBuffer[37],
            rouletteWheelAngle = telemetryBuffer[38],
            frameBumperHits = telemetryBuffer[39].toInt(),
            bumperGlow = telemetryBuffer[40],
            frameUpperKruunDrops = telemetryBuffer[41].toInt()
        )
        return active to telemetry
    }

    fun readPins(): List<PinSpec> = synchronized(lock) {
        if (handle == 0L) return emptyList()
        val rawPins = nativeGetPins(handle)
        buildList(rawPins.size / 5) {
            var i = 0
            while (i + 4 < rawPins.size) {
                add(PinSpec(rawPins[i], rawPins[i + 1], rawPins[i + 2], rawPins[i + 3], rawPins[i + 4].toInt()))
                i += 5
            }
        }
    }

    fun readBoardGeometry(): BoardGeometry = synchronized(lock) {
        if (handle == 0L) {
            return BoardGeometry(emptyList(), emptyList(), emptyList(), emptyList(), VGateSpec(0f, 0.344f, 0.022f, 0.002f))
        }
        val pins = readPins()
        val rawRails = nativeGetRails(handle)
        val rails = buildList(rawRails.size / 6) {
            var i = 0
            while (i + 5 < rawRails.size) {
                add(RailSpec(rawRails[i], rawRails[i + 1], rawRails[i + 2], rawRails[i + 3], rawRails[i + 4], rawRails[i + 5].toInt()))
                i += 6
            }
        }
        val rawMills = nativeGetWindmills(handle)
        val windmills = buildList(rawMills.size / 4) {
            var i = 0
            while (i + 3 < rawMills.size) {
                add(WindmillSpec(rawMills[i], rawMills[i + 1], rawMills[i + 2], rawMills[i + 3]))
                i += 4
            }
        }
        val rawPockets = nativeGetPockets(handle)
        val pockets = buildList(rawPockets.size / 4) {
            var i = 0
            while (i + 3 < rawPockets.size) {
                add(PocketSpec(rawPockets[i], rawPockets[i + 1], rawPockets[i + 2], rawPockets[i + 3].toInt()))
                i += 4
            }
        }
        val rawGate = nativeGetVGate(handle)
        val vGate = if (rawGate.size >= 4) {
            VGateSpec(rawGate[0], rawGate[1], rawGate[2], rawGate[3])
        } else {
            VGateSpec(0f, 0.344f, 0.022f, 0.002f)
        }
        return BoardGeometry(pins, rails, windmills, pockets, vGate)
    }

    override fun close() = synchronized(lock) {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    companion object {
        const val MAX_ACTIVE_BALLS = 64
        const val FLOATS_PER_BALL = 7

        const val FX_SAKI_BARE = 1
        const val FX_FEVER_FANFARE = 2
        const val FX_REACH_TICK = 3
        const val FX_NAIL_HAMMER = 4
        const val FX_GIMMICK_CRASH = 5
        const val FX_GLASS_SHATTER = 6
        const val FX_PUSH_SLAM = 7
        const val FX_BLACKOUT_PUCHUN = 8
        const val FX_RAINBOW_UPGRADE = 9
        const val FX_SHUTTER_SLAM = 10
        const val FX_PUSH_MASH = 11
        const val FX_THROUGH_ZIP = 12
        const val FX_ATTACKER_COMBO = 13
        const val FX_LEFT_SHOOT_WARNING = 14
        const val FX_BILL_ACCEPT_WHIR = 15
        const val FX_IC_CARD_SLIDE = 16
        const val FX_BALL_TRAY_DISPENSE = 17
        const val FX_STAFF_CALL_CHIME = 18
        const val FX_RESERVE_UPGRADE = 19
        const val FX_ZENKAITEN_FANFARE = 20
        const val FX_STEP_UP_CHIME = 21
        const val FX_BUMPER_KICK = 22
        const val FX_TELEMETRY_NODE_PING = 23
        const val FX_TELEMETRY_DOUBLING_PULSE = 24
        const val FX_TELEMETRY_STATIC_BURST = 25
        const val FX_TELEMETRY_CONDUIT_WHOOSH = 26
        const val FX_TELEMETRY_RUSH_SLAM = 27
        const val FX_TELEMETRY_BRIDGE_SYNC = 28

        const val BGM_MODE_IDLE = 0
        const val BGM_MODE_SP_BATTLE = 1
        const val BGM_MODE_BONUS = 2
        const val BGM_MODE_RUSH = 3
        const val BGM_MODE_SILENCE_FREEZE = 4

        const val BGM_THEME_FOLLOW_MACHINE = -1

        const val MACHINE_THEME_ONIGAKARI_2 = 0
        const val MACHINE_THEME_EVA_IMPACT = 1
        const val MACHINE_THEME_GARO_GOLD = 2
        const val MACHINE_THEME_OCEAN_PARADISE = 3
        const val MACHINE_THEME_NEON_CYBER = 4
        const val MACHINE_THEME_HANEMONO_CLASSIC = 5
        const val MACHINE_THEME_HAOU_FIST = 6
        const val MACHINE_THEME_LUPIN_FUNK = 7
        const val MACHINE_THEME_SENGOKU_ZAN = 8
        const val MACHINE_THEME_STELLAR_ANGEL = 9
        const val MACHINE_THEME_RAIJIN_GOD = 10
        const val MACHINE_THEME_DRAGON_PHOENIX = 11
        const val MACHINE_THEME_CRIMSON_VALKYRIE = 12
        const val MACHINE_THEME_ROYAL_PHARAOH = 13
        const val MACHINE_THEME_PRISM_AURORA = 14
        const val MACHINE_THEME_ABYSSAL_TIDE = 15
        const val MACHINE_THEME_SOLAR_EMPEROR = 16
        const val MACHINE_THEME_CYBER_KRUUN = 17
        const val MACHINE_THEME_COSMIC_LEVIATHAN = 18
        const val MACHINE_THEME_MIDNIGHT_CASINO = 19
        const val MACHINE_THEME_CHRONOS_OVERDRIVE = 20
        const val MACHINE_THEME_GOLD_TOWER_DESTINY = 21
        const val MACHINE_THEME_TELEMETRY_PROTOCOL = 22

        const val BOARD_MODE_DIGIPACHI = 0
        const val BOARD_MODE_HANEMONO = 1
        const val BOARD_MODE_OCEAN_WIDE = 2
        const val BOARD_MODE_CYBER_SLALOM = 3
        const val BOARD_MODE_GOLD_MINIKRUUN = 4
        const val BOARD_MODE_HANEMONO_ROULETTE = 5
        const val BOARD_MODE_PINBALL_CHUTE = 6
        const val BOARD_MODE_TRIPLE_KRUUN_TOWER = 7

        init {
            System.loadLibrary("vzone_native")
        }

        @JvmStatic private external fun nativeCreate(): Long
        @JvmStatic private external fun nativeDestroy(handle: Long)
        @JvmStatic private external fun nativeStartAudio(handle: Long): Boolean
        @JvmStatic private external fun nativeStopAudio(handle: Long)
        @JvmStatic private external fun nativeSetMuted(handle: Long, muted: Boolean)
        @JvmStatic private external fun nativeSetBgmMode(handle: Long, mode: Int)
        @JvmStatic private external fun nativeSetBgmMuted(handle: Long, muted: Boolean)
        @JvmStatic private external fun nativeSetMachineTheme(handle: Long, themeIndex: Int)
        @JvmStatic private external fun nativeSetBgmTheme(handle: Long, themeIndex: Int)
        @JvmStatic private external fun nativeSetBgmVolume(handle: Long, volume: Float)
        @JvmStatic private external fun nativeSetSfxVolume(handle: Long, volume: Float)
        @JvmStatic private external fun nativeSetParlorAmbienceEnabled(handle: Long, enabled: Boolean)
        @JvmStatic private external fun nativeTriggerFx(handle: Long, fxKind: Int, param: Float)
        @JvmStatic private external fun nativeTriggerLeftShootWarningAudio(handle: Long)
        @JvmStatic private external fun nativeSetBoardMode(handle: Long, mode: Int)
        @JvmStatic private external fun nativeSetDenchuOpen(handle: Long, open: Boolean)
        @JvmStatic private external fun nativeSetAttackerOpen(handle: Long, open: Boolean)
        @JvmStatic private external fun nativeSetHandle(handle: Long, power: Float, shooting: Boolean)
        @JvmStatic private external fun nativeSetNailLabOffsets(
            handle: Long,
            inochiDeltaMm: Float,
            michiDeltaMm: Float,
            yoriDeltaMm: Float,
            rightWarpDeltaMm: Float
        )
        @JvmStatic private external fun nativeFireOnce(handle: Long, powerOverride: Float): Boolean
        @JvmStatic private external fun nativeReset(handle: Long)
        @JvmStatic private external fun nativeAddCredits(handle: Long, delta: Int)
        @JvmStatic private external fun nativeGetCreditsLong(handle: Long): Long
        @JvmStatic private external fun nativeAddCreditsLong(handle: Long, delta: Long)
        @JvmStatic private external fun nativeSetAutoRefill(handle: Long, enabled: Boolean)
        @JvmStatic private external fun nativeStepAndRead(
            handle: Long,
            deltaSeconds: Float,
            ballTransformsOut: FloatArray,
            telemetryOut: FloatArray
        ): Int
        @JvmStatic private external fun nativeGetPins(handle: Long): FloatArray
        @JvmStatic private external fun nativeGetRails(handle: Long): FloatArray
        @JvmStatic private external fun nativeGetWindmills(handle: Long): FloatArray
        @JvmStatic private external fun nativeGetPockets(handle: Long): FloatArray
        @JvmStatic private external fun nativeGetVGate(handle: Long): FloatArray
    }
}
