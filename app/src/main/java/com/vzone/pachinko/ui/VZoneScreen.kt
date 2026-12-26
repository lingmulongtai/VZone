package com.vzone.pachinko.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vzone.pachinko.BuildConfig
import com.vzone.pachinko.game.CreditScaleMode
import com.vzone.pachinko.game.GameCustomSettings
import com.vzone.pachinko.game.IcCardSandController
import com.vzone.pachinko.game.MachineId
import com.vzone.pachinko.game.MachineSpecMode
import com.vzone.pachinko.game.NailLabState
import com.vzone.pachinko.game.ParlorTrophy
import com.vzone.pachinko.game.SessionStatsRepository
import com.vzone.pachinko.game.UnlimitedCreditLedger
import com.vzone.pachinko.game.formatFullText
import com.vzone.pachinko.game.formatJapaneseUnit
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.VZoneNative
import com.vzone.pachinko.render.CameraViewMode
import com.vzone.pachinko.render.PachinkoSceneRenderer
import com.vzone.pachinko.render.RenderFrameUiSnapshot
import com.vzone.pachinko.update.GitHubApkUpdater
import java.math.BigInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
fun VZoneScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val nativeSim = remember { VZoneNative() }
    val haptics = remember { HapticsController(context) }
    val statsRepo = remember { SessionStatsRepository(context) }

    var uiSnapshot by remember { mutableStateOf(RenderFrameUiSnapshot()) }
    var handlePower by remember { mutableFloatStateOf(0.50f) }
    var isShooting by remember { mutableStateOf(false) }
    var isHoldLocked by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var gyroEnabled by remember { mutableStateOf(statsRepo.loadGyroEnabled()) }
    var freeOrbitEnabled by remember { mutableStateOf(false) }
    var cameraMode by remember { mutableStateOf(CameraViewMode.PARLOR_3D) }
    var rendererRef by remember { mutableStateOf<PachinkoSceneRenderer?>(null) }

    // Parlor Drawers: 14-Machine Island, IC Card Sand, Custom, Data Graph, 0.1 mm Nail Lab, Settings & OTA Updater
    var showMachineSheet by remember { mutableStateOf(false) }
    var showSandSheet by remember { mutableStateOf(false) }
    var showDataLamp by remember { mutableStateOf(false) }
    var showCustomSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var customSettings by remember { mutableStateOf(statsRepo.loadSettings()) }
    var sandState by remember { mutableStateOf(IcCardSandController.initialState()) }
    var creditLedger by remember {
        mutableStateOf(UnlimitedCreditLedger(balanceBalls = BigInteger.valueOf(250L)))
    }
    var prevNativeCreditsLong by remember { mutableLongStateOf(250L) }
    var pendingManualNativeTopUp by remember { mutableLongStateOf(0L) }
    var lastLedgerJackpots by remember { mutableIntStateOf(0) }
    var bgmOverrideIndex by remember { mutableStateOf(statsRepo.loadBgmOverrideIndex()) }
    var bgmVolume by remember { mutableFloatStateOf(statsRepo.loadBgmVolume()) }
    var sfxVolume by remember { mutableFloatStateOf(statsRepo.loadSfxVolume()) }
    var unlockedTrophies by remember { mutableStateOf(statsRepo.loadUnlockedTrophies()) }
    var trophyToastQueue by remember { mutableStateOf<List<ParlorTrophy>>(emptyList()) }
    val activeTrophyToast = trophyToastQueue.firstOrNull()
    var lifetimeRecords by remember { mutableStateOf(statsRepo.loadAllRecords()) }
    var seatedMachineCount by remember { mutableStateOf(maxOf(1, statsRepo.loadSeatedMachines().size)) }
    val lifetimeTotalJackpots = remember(lifetimeRecords) {
        lifetimeRecords.values.sumOf { it.totalJackpots }
    }
    val lifetimeMaxBonus = remember(lifetimeRecords) {
        lifetimeRecords.values.maxOfOrNull { it.maxBonusBalls } ?: 0
    }
    val lifetimeMaxCombo = remember(lifetimeRecords) {
        lifetimeRecords.values.maxOfOrNull { it.maxCombo } ?: 0
    }
    var lastRecordedJackpots by remember { mutableStateOf(0) }
    var lastRecordedSpins by remember { mutableStateOf(0) }
    var nailLabState by remember { mutableStateOf(NailLabState()) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var githubAuthToken by remember { mutableStateOf(GitHubApkUpdater.loadAuthToken(context)) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }

    val latestUpdateState by rememberUpdatedState(updateState)

    LaunchedEffect(Unit) {
        updateState = UpdateUiState.Checking
        updateState = when (val res = GitHubApkUpdater.checkForUpdate(BuildConfig.VERSION_NAME, githubAuthToken)) {
            is GitHubApkUpdater.CheckResult.Available -> UpdateUiState.Available(res.update)
            is GitHubApkUpdater.CheckResult.UpToDate -> UpdateUiState.UpToDate
            is GitHubApkUpdater.CheckResult.NeedsAuth -> UpdateUiState.NeedsAuth(res.message)
            is GitHubApkUpdater.CheckResult.Error -> UpdateUiState.Idle
        }
    }

    // Subtle real-device Gyroscope 3D Glass Parallax (clamped ±5.5° yaw / ±3.5° pitch!)
    DisposableEffect(context, gyroEnabled, rendererRef) {
        val r = rendererRef
        if (!gyroEnabled || r == null) {
            r?.setGyroTilt(0f, 0f)
            onDispose { }
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (sm == null || sensor == null) {
                onDispose { }
            } else {
                val rotMat = FloatArray(9)
                val orient = FloatArray(3)
                var baseRoll = Float.NaN
                var basePitch = Float.NaN
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        SensorManager.getRotationMatrixFromVector(rotMat, event.values)
                        SensorManager.getOrientation(rotMat, orient)
                        val pitchDeg = (orient[1] * 180.0 / PI).toFloat()
                        val rollDeg = (orient[2] * 180.0 / PI).toFloat()
                        if (baseRoll.isNaN()) {
                            baseRoll = rollDeg
                            basePitch = pitchDeg
                        }
                        val dYaw = ((rollDeg - baseRoll) * 0.24f).coerceIn(-5.5f, 5.5f)
                        val dPitch = ((pitchDeg - basePitch) * 0.16f).coerceIn(-3.5f, 3.5f)
                        r.setGyroTilt(dYaw, dPitch)
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                onDispose {
                    sm.unregisterListener(listener)
                    r.setGyroTilt(0f, 0f)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.destroy()
            rendererRef = null
            nativeSim.close()
        }
    }

    DisposableEffect(lifecycleOwner, rendererRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    rendererRef?.resume()
                    val pending = latestUpdateState as? UpdateUiState.NeedsPermission
                    if (pending != null && pending.apkFile.isFile &&
                        context.packageManager.canRequestPackageInstalls()
                    ) {
                        updateState = when (val outcome = GitHubApkUpdater.launchApkInstaller(context, pending.apkFile)) {
                            is GitHubApkUpdater.InstallOutcome.Launched -> UpdateUiState.Available(pending.update)
                            is GitHubApkUpdater.InstallOutcome.NeedsPermission -> pending
                            is GitHubApkUpdater.InstallOutcome.Error -> UpdateUiState.Error(outcome.message)
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> rendererRef?.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val telemetry = uiSnapshot.telemetry
    val gameLoop = uiSnapshot.gameLoop
    val dataLamp = uiSnapshot.dataLamp
    val hasUpdateAvailable = updateState is UpdateUiState.Available
    val isHanemonoActive = customSettings.machineId.isHanemono
    val topSlotOccupied = gameLoop.phase == com.vzone.pachinko.game.SpinPhase.BONUS_PAYOUT ||
        gameLoop.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE ||
        gameLoop.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH ||
        gameLoop.sakiBareFlash > 0.25f
    // Codex P1: Unified Hanemono wing-scoop range (0.50..0.66 around target 0.58) vs Digipachi right-shoot (>=0.84)
    val isRightShootingActive = isShooting && (if (isHanemonoActive) handlePower in 0.50f..0.66f else handlePower >= 0.84f)
    val anyDrawerOpen = showMachineSheet || showSandSheet || showCustomSheet || showDataLamp || showSettingsSheet || showUpdateSheet
    val (creditsDisplayText, creditsUnitLabel) = formatJapaneseUnit(creditLedger.balanceBalls)

    // Sync IC Card Sand state -> native physics auto-refill (card ejected => no free silent top-up!)
    val allowNativeAutoRefill = sandState.cardInserted &&
        (sandState.infiniteSpendEnabled || sandState.cardBalanceYen >= IcCardSandController.LEND_UNIT_COST_YEN)
    LaunchedEffect(allowNativeAutoRefill) {
        nativeSim.setAutoRefill(allowNativeAutoRefill)
    }

    // Sync native 64-bit ball deltas seamlessly into uncapped BigInteger UnlimitedCreditLedger
    LaunchedEffect(telemetry.creditsLong) {
        val currentNative = telemetry.creditsLong
        val rawDelta = currentNative - prevNativeCreditsLong
        prevNativeCreditsLong = currentNative
        val netDelta = rawDelta - pendingManualNativeTopUp
        pendingManualNativeTopUp = 0L
        if (netDelta < 0L) {
            creditLedger = creditLedger.spendBalls(-netDelta)
        } else if (netDelta > 0L) {
            creditLedger = creditLedger.addScaledBalls(netDelta)
        }
    }

    // Escalate Zimbabwe hyper-inflation chain multiplier on every new jackpot hit
    LaunchedEffect(gameLoop.totalJackpots) {
        if (gameLoop.totalJackpots > lastLedgerJackpots) {
            val newHits = gameLoop.totalJackpots - lastLedgerJackpots
            lastLedgerJackpots = gameLoop.totalJackpots
            repeat(newHits) {
                creditLedger = creditLedger.onJackpotHit()
            }
        } else if (gameLoop.totalJackpots < lastLedgerJackpots) {
            lastLedgerJackpots = gameLoop.totalJackpots
        }
    }

    // Immediate & sustained normal-play right-shoot guard when firing right (>= 0.84) on Digipachi
    val rightShootingInNormalPlay = !isHanemonoActive && isShooting && handlePower >= 0.84f && !gameLoop.isRightShootPhase
    LaunchedEffect(rightShootingInNormalPlay) {
        while (rightShootingInNormalPlay) {
            rendererRef?.notifyRightShootInputInNormalPlay()
            delay(900L)
        }
    }

    // Persist new jackpots, spin counts, and FIFO-queue persistent Hall Achievement Trophies (zero dropped toasts!)
    fun tryUnlockTrophy(trophy: ParlorTrophy) {
        if (statsRepo.unlockTrophy(trophy)) {
            unlockedTrophies = unlockedTrophies + trophy
            if (trophy !in trophyToastQueue) {
                trophyToastQueue = trophyToastQueue + trophy
            }
        }
    }

    val canShowTrophyToast = activeTrophyToast != null && !anyDrawerOpen && !nailLabState.isOpen && !topSlotOccupied
    LaunchedEffect(activeTrophyToast, canShowTrophyToast) {
        if (canShowTrophyToast) {
            delay(2600L)
            trophyToastQueue = trophyToastQueue.drop(1)
        }
    }

    LaunchedEffect(customSettings.machineId) {
        val seated = statsRepo.recordMachineSeated(customSettings.machineId)
        seatedMachineCount = seated.size
        if (seated.size >= MachineId.entries.size) {
            tryUnlockTrophy(ParlorTrophy.ALL_7_MACHINES)
        }
    }

    LaunchedEffect(
        gameLoop.machineId,
        gameLoop.totalJackpots,
        gameLoop.totalSpins,
        gameLoop.feverCombo,
        gameLoop.bonusTargetBalls,
        telemetry.credits,
        telemetry.vZoneHits
    ) {
        if (gameLoop.totalJackpots > lastRecordedJackpots) {
            lastRecordedJackpots = gameLoop.totalJackpots
            // Codex P1: Practice showcase demos NEVER pollute authentic lifetime records or unlock Hall Trophies!
            if (!gameLoop.isPracticeShowcase) {
                val updated = statsRepo.recordJackpot(
                    machineId = gameLoop.machineId,
                    combo = gameLoop.feverCombo,
                    bonusBalls = gameLoop.bonusTargetBalls
                )
                lifetimeRecords = lifetimeRecords + (gameLoop.machineId to updated)
                tryUnlockTrophy(ParlorTrophy.FIRST_HIT)
                if (gameLoop.bonusTargetBalls >= 12000) tryUnlockTrophy(ParlorTrophy.MEGA_12000)
                if (gameLoop.feverCombo >= 5) tryUnlockTrophy(ParlorTrophy.FIVE_CHAIN)
            }
        } else if (gameLoop.totalJackpots < lastRecordedJackpots) {
            lastRecordedJackpots = gameLoop.totalJackpots
        }
        if (telemetry.credits >= 10000 && !gameLoop.isPracticeShowcase) {
            tryUnlockTrophy(ParlorTrophy.TEN_THOUSAND_BALLS)
        }
        if (gameLoop.machineId.isHanemono && telemetry.vZoneHits > 0 && !gameLoop.isPracticeShowcase) {
            tryUnlockTrophy(ParlorTrophy.HANEMONO_V_ZONE)
        }
        if (gameLoop.totalSpins > lastRecordedSpins) {
            val delta = gameLoop.totalSpins - lastRecordedSpins
            lastRecordedSpins = gameLoop.totalSpins
            // Codex P0-2: Do NOT persist Practice Showcase spins into authentic lifetime stats!
            if (!gameLoop.isPracticeShowcase) {
                val updated = statsRepo.addSpins(gameLoop.machineId, delta)
                lifetimeRecords = lifetimeRecords + (gameLoop.machineId to updated)
            }
        } else if (gameLoop.totalSpins < lastRecordedSpins) {
            lastRecordedSpins = gameLoop.totalSpins
        }
    }

    fun setPowerAndHandle(p: Float, shooting: Boolean) {
        handlePower = p.coerceIn(0.05f, 1f)
        isShooting = shooting
        rendererRef?.setHandleVisualPower(handlePower)
        nativeSim.setHandle(handlePower, shooting)
        if (!isHanemonoActive && shooting && handlePower >= 0.84f && !gameLoop.isRightShootPhase) {
            rendererRef?.notifyRightShootInputInNormalPlay()
        }
    }

    fun performSandLend() {
        val result = IcCardSandController.lendUnit(
            state = sandState,
            scaleMode = creditLedger.scaleMode,
            zimbabweChain = creditLedger.zimbabweChain
        )
        sandState = result.state
        if (result.succeeded) {
            creditLedger = creditLedger.addExactBalls(result.ballsGranted)
            val physicalTopUp = IcCardSandController.LEND_UNIT_BASE_BALLS.toLong()
            pendingManualNativeTopUp += physicalTopUp
            nativeSim.addCreditsLong(physicalTopUp)
            if (!isMuted) {
                nativeSim.triggerNailHammerAudio(0.85f)
            }
            haptics.onSidePocketEntry()
        } else {
            if (!isMuted) {
                nativeSim.triggerLeftShootWarningAudio()
            }
            haptics.onLeftShootWarning()
        }
    }

    fun startAutoRightShoot() {
        isHoldLocked = true
        setPowerAndHandle(if (isHanemonoActive) 0.58f else 0.92f, true)
        haptics.onHesoEntry()
    }

    fun applyNailLab(next: NailLabState, playHammer: Boolean) {
        nailLabState = next
        rendererRef?.applyNailLabState(next)
        if (playHammer) {
            nativeSim.triggerNailHammerAudio(0.45f)
            haptics.onNailHammerTap()
        }
    }

    fun closeAllDrawers(keepNailLab: Boolean = false) {
        showMachineSheet = false
        showSandSheet = false
        showCustomSheet = false
        showDataLamp = false
        showSettingsSheet = false
        showUpdateSheet = false
        if (!keepNailLab && nailLabState.isOpen) {
            applyNailLab(nailLabState.copy(isOpen = false), playHammer = false)
        }
    }

    fun applyCustomSettings(next: GameCustomSettings) {
        customSettings = next
        statsRepo.saveSettings(next)
        rendererRef?.updateCustomSettings(next)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060D))
    ) {
        val screenW = maxWidth
        val screenH = maxHeight

        // 1. 100% FULL-BLEED 3D MULTI-MACHINE PARLOR CABINET (Filament PBR 60 FPS)
        // Safe camera orbit: 2-finger drag ALWAYS orbits; 1-finger drag orbits ONLY in SIDE_3D or when enabled!
        val allowSingleFingerOrbit = freeOrbitEnabled || cameraMode == CameraViewMode.SIDE_3D
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(allowSingleFingerOrbit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var prevCenter: Offset? = null
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val canOrbit = pressed.size >= 2 || allowSingleFingerOrbit
                            if (canOrbit) {
                                var sx = 0f
                                var sy = 0f
                                pressed.forEach {
                                    sx += it.position.x
                                    sy += it.position.y
                                }
                                val center = Offset(sx / pressed.size, sy / pressed.size)
                                val last = prevCenter
                                if (last != null) {
                                    val dx = center.x - last.x
                                    val dy = center.y - last.y
                                    if (abs(dx) > 0.2f || abs(dy) > 0.2f) {
                                        rendererRef?.addUserOrbitDelta(
                                            deltaYawDeg = dx * 0.14f,
                                            deltaPitchDeg = dy * 0.10f
                                        )
                                    }
                                }
                                prevCenter = center
                            } else {
                                prevCenter = null
                            }
                        }
                    }
                },
            factory = { ctx ->
                SurfaceView(ctx).also { sv ->
                    val r = PachinkoSceneRenderer(
                        surfaceView = sv,
                        nativeSim = nativeSim,
                        haptics = haptics,
                        onUiSnapshot = { snap -> uiSnapshot = snap }
                    )
                    r.initialize()
                    r.updateCustomSettings(customSettings)
                    r.setBgmThemeOverride(bgmOverrideIndex)
                    r.setBgmVolume(bgmVolume)
                    r.setSfxVolume(sfxVolume)
                    r.setHandleVisualPower(handlePower)
                    r.resume()
                    rendererRef = r
                }
            }
        )

        // 2. Background Kinetic Dopamine FX (STRICTLY BEHIND DataLampBar, Drawers, Machine Modal & Handle Deck — P0-4!)
        DopamineBackgroundFx(
            gameLoop = gameLoop,
            suppressCelebration = anyDrawerOpen,
            pushScreenX = uiSnapshot.pushScreenX,
            pushScreenY = uiSnapshot.pushScreenY,
            attackerScreenX = uiSnapshot.attackerScreenX,
            attackerScreenY = uiSnapshot.attackerScreenY
        )

        // Dimming scrim behind open modal drawers so cards pop with zero background clutter!
        if (anyDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x8803050C))
                    .clickable { closeAllDrawers() }
            )
        }

        // Status bar & DataLampBar top-corner dark shield so bright 3D chrome/gold edges NEVER leak around top HUD corners!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFA04060D),
                        0.72f to Color(0xF004060D),
                        1.0f to Color.Transparent
                    )
                )
                .statusBarsPadding()
                .height(86.dp)
                .align(Alignment.TopCenter)
        )

        // 3. Overhead Parlor Data Lamp Unit & Drawers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ParlorDataLampBar(
                credits = telemetry.credits,
                gameLoop = gameLoop,
                dataLamp = dataLamp,
                customSettings = customSettings,
                cameraMode = cameraMode,
                hasUpdateAvailable = hasUpdateAvailable,
                showMachineSheet = showMachineSheet,
                showCustomSheet = showCustomSheet,
                showDataLamp = showDataLamp,
                nailLabOpen = nailLabState.isOpen,
                showSettingsSheet = showSettingsSheet || showUpdateSheet,
                isMuted = isMuted,
                onToggleMachines = {
                    val next = !showMachineSheet
                    closeAllDrawers()
                    showMachineSheet = next
                },
                onCycleCamera = {
                    val next = cameraMode.next()
                    cameraMode = next
                    rendererRef?.setCameraMode(next)
                },
                onToggleCustom = {
                    val next = !showCustomSheet
                    closeAllDrawers()
                    showCustomSheet = next
                },
                onToggleDataLamp = {
                    val next = !showDataLamp
                    closeAllDrawers()
                    showDataLamp = next
                },
                onToggleNailLab = {
                    val nextOpen = !nailLabState.isOpen
                    if (nextOpen) closeAllDrawers(keepNailLab = true)
                    applyNailLab(nailLabState.copy(isOpen = nextOpen), playHammer = false)
                },
                onToggleSettings = {
                    val next = !(showSettingsSheet || showUpdateSheet)
                    closeAllDrawers()
                    showSettingsSheet = next
                },
                onToggleMute = {
                    isMuted = !isMuted
                    nativeSim.setMuted(isMuted)
                    rendererRef?.setAudioMuted(isMuted)
                    haptics.enabled = !isMuted
                },
                creditsDisplayText = creditsDisplayText,
                creditsUnitLabel = creditsUnitLabel,
                onOpenSandUnit = {
                    val next = !showSandSheet
                    closeAllDrawers()
                    showSandSheet = next
                },
                showSandUnit = showSandSheet,
                sandCardInserted = sandState.cardInserted
            )

            // Compact Brass Hanemono 3-Hole Kruun & Mechanical Wing Status Ribbon (hidden while BONUS/Peak bar occupies top slot!)
            if (isHanemonoActive && !anyDrawerOpen && !nailLabState.isOpen && !topSlotOccupied) {
                val wingsOpen = telemetry.wingOpenAngle > 0.12f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xCC120B08))
                        .border(
                            1.dp,
                            if (wingsOpen) Color(0xEEFFD65C) else Color(0x88B88C3E),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (wingsOpen) "✦ 機械羽根: OPEN!!" else "◇ 機械羽根: 待機中",
                        color = if (wingsOpen) Color(0xFFFFE77A) else Color(0xFFCCB888),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoImpactFont
                    )
                    Text(
                        text = "3穴クルーン ${telemetry.kruunCount}回  |  物理V入賞 ${telemetry.vZoneHits}回",
                        color = if (telemetry.kruunActiveBalls > 0) Color(0xFF66FFB2) else Color(0xFFEBD9A8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoDisplayFont
                    )
                }
            }

            AnimatedVisibility(visible = showMachineSheet) {
                MachineSelectorSheet(
                    currentId = customSettings.machineId,
                    lifetimeRecords = lifetimeRecords,
                    onSelectMachine = { id ->
                        isHoldLocked = false
                        prevNativeCreditsLong = 250L
                        pendingManualNativeTopUp = 0L
                        setPowerAndHandle(0.50f, false)
                        applyCustomSettings(customSettings.copy(machineId = id))
                    },
                    onClose = { showMachineSheet = false }
                )
            }

            AnimatedVisibility(visible = showSandSheet) {
                val selectedScaleIdx = CreditScaleMode.entries.indexOf(creditLedger.scaleMode).coerceAtLeast(0)
                IcCardSandSheet(
                    cardInserted = sandState.cardInserted,
                    cardBalanceText = sandState.cardBalanceText,
                    totalInvestedText = sandState.totalInvestedText,
                    currentBallsText = "${formatFullText(creditLedger.balanceBalls)}発",
                    scaleModeLabel = "${creditLedger.scaleMode.shortLabel} (${creditLedger.multiplierBadge})",
                    scaleModes = CreditScaleMode.uiOptions(),
                    selectedScaleIndex = selectedScaleIdx,
                    lastReceipt = sandState.lastReceiptSummary,
                    onToggleCard = {
                        sandState = if (sandState.cardInserted) {
                            IcCardSandController.ejectCard(sandState, creditLedger.balanceBalls)
                        } else {
                            IcCardSandController.insertCard(sandState)
                        }
                        haptics.onSidePocketEntry()
                    },
                    onInsertBill = { yen ->
                        sandState = IcCardSandController.insertBill(sandState, BigInteger.valueOf(yen))
                        if (!isMuted) nativeSim.triggerNailHammerAudio(0.75f)
                        haptics.onSidePocketEntry()
                    },
                    onInsertHugeBill = { rawYen ->
                        sandState = IcCardSandController.insertHugeBill(sandState, rawYen)
                        if (!isMuted) nativeSim.triggerRainbowUpgradeAudio()
                        haptics.onHesoEntry()
                    },
                    onLendBalls = { performSandLend() },
                    onSelectScale = { idx ->
                        val mode = CreditScaleMode.entries.getOrElse(idx) { CreditScaleMode.NORMAL_1X }
                        creditLedger = creditLedger.withScaleMode(mode)
                        haptics.onNailHammerTap()
                    },
                    onClose = { showSandSheet = false }
                )
            }

            AnimatedVisibility(visible = showCustomSheet) {
                ParlorCustomSheet(
                    settings = customSettings,
                    bgmOverrideIndex = bgmOverrideIndex,
                    bgmVolume = bgmVolume,
                    sfxVolume = sfxVolume,
                    onSelectBgmOverride = { idx ->
                        bgmOverrideIndex = idx
                        statsRepo.saveBgmOverrideIndex(idx)
                        rendererRef?.setBgmThemeOverride(idx)
                    },
                    onChangeBgmVolume = { vol ->
                        bgmVolume = vol
                        statsRepo.saveBgmVolume(vol)
                        rendererRef?.setBgmVolume(vol)
                    },
                    onChangeSfxVolume = { vol ->
                        sfxVolume = vol
                        statsRepo.saveSfxVolume(vol)
                        rendererRef?.setSfxVolume(vol)
                    },
                    onUpdate = { applyCustomSettings(it) },
                    onTriggerPracticeShowcase = { rendererRef?.triggerPracticeHotShowcase() },
                    onClose = { showCustomSheet = false }
                )
            }

            AnimatedVisibility(visible = showDataLamp) {
                DataLampOverlay(
                    stats = dataLamp,
                    unlockedTrophies = unlockedTrophies,
                    seatedMachineCount = seatedMachineCount,
                    totalMachineCount = MachineId.entries.size,
                    lifetimeTotalJackpots = lifetimeTotalJackpots,
                    lifetimeMaxBonus = lifetimeMaxBonus,
                    lifetimeMaxCombo = lifetimeMaxCombo,
                    activeBalls = telemetry.activeBalls,
                    ballsFired = telemetry.ballsFired,
                    fps = uiSnapshot.fps,
                    frameTimeP95Ms = uiSnapshot.frameTimeP95Ms,
                    onClose = { showDataLamp = false }
                )
            }

            // Sleek compact Trophy Unlock Toast — strictly queued until top slot is clear (ZERO overlap with BONUS/Peak bars!)
            AnimatedVisibility(visible = canShowTrophyToast) {
                activeTrophyToast?.let { trophy ->
                    val col = Color(trophy.accentHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xEA0B1020))
                            .border(1.3.dp, col, RoundedCornerShape(11.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🏆 実績解除!! ${trophy.title}",
                            color = col,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoImpactFont
                        )
                        Text(
                            text = trophy.desc,
                            color = Color(0xFFD8E4FA),
                            fontSize = 9.5.sp,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showSettingsSheet) {
                ParlorSettingsSheet(
                    fps = uiSnapshot.fps,
                    frameTimeP95Ms = uiSnapshot.frameTimeP95Ms,
                    versionName = BuildConfig.VERSION_NAME,
                    hasUpdateAvailable = hasUpdateAvailable,
                    gyroEnabled = gyroEnabled,
                    freeOrbitEnabled = freeOrbitEnabled,
                    isMuted = isMuted,
                    onToggleGyro = {
                        gyroEnabled = !gyroEnabled
                        statsRepo.saveGyroEnabled(gyroEnabled)
                    },
                    onToggleFreeOrbit = { freeOrbitEnabled = !freeOrbitEnabled },
                    onTestSakiBare = {
                        if (!isMuted) {
                            nativeSim.triggerSakiBareAudio()
                            haptics.onSakiBareAlert()
                        }
                    },
                    onTestBlackout = {
                        if (!isMuted) {
                            nativeSim.triggerBlackoutPuchunAudio()
                            haptics.onSakiBareAlert()
                        }
                    },
                    onTestFever = {
                        if (!isMuted) {
                            nativeSim.triggerFeverFanfareAudio()
                            haptics.onVZoneFever()
                        }
                    },
                    onTestRainbow = {
                        if (!isMuted) {
                            nativeSim.triggerRainbowUpgradeAudio()
                            haptics.onVZoneFever()
                        }
                    },
                    onOpenUpdater = {
                        showSettingsSheet = false
                        showUpdateSheet = true
                    },
                    onResetMachine = {
                        isHoldLocked = false
                        creditLedger = UnlimitedCreditLedger(
                            balanceBalls = BigInteger.valueOf(250L),
                            scaleMode = creditLedger.scaleMode
                        )
                        prevNativeCreditsLong = 250L
                        pendingManualNativeTopUp = 0L
                        lastLedgerJackpots = 0
                        setPowerAndHandle(0.50f, false)
                        applyNailLab(NailLabState(), playHammer = false)
                        rendererRef?.resetGame()
                    },
                    onClose = { showSettingsSheet = false }
                )
            }

            AnimatedVisibility(visible = showUpdateSheet) {
                GitHubUpdateSheet(
                    currentVersion = BuildConfig.VERSION_NAME,
                    state = updateState,
                    savedTokenMask = GitHubApkUpdater.maskToken(githubAuthToken),
                    onSaveTokenAndCheck = { rawToken ->
                        GitHubApkUpdater.saveAuthToken(context, rawToken)
                        val saved = GitHubApkUpdater.loadAuthToken(context)
                        githubAuthToken = saved
                        coroutineScope.launch {
                            updateState = UpdateUiState.Checking
                            updateState = when (val res = GitHubApkUpdater.checkForUpdate(BuildConfig.VERSION_NAME, saved)) {
                                is GitHubApkUpdater.CheckResult.Available -> UpdateUiState.Available(res.update)
                                is GitHubApkUpdater.CheckResult.UpToDate -> UpdateUiState.UpToDate
                                is GitHubApkUpdater.CheckResult.NeedsAuth -> UpdateUiState.NeedsAuth(res.message)
                                is GitHubApkUpdater.CheckResult.Error -> UpdateUiState.Error(res.message)
                            }
                        }
                    },
                    onClearToken = {
                        GitHubApkUpdater.saveAuthToken(context, null)
                        githubAuthToken = null
                        updateState = UpdateUiState.Idle
                    },
                    onCheckNow = {
                        coroutineScope.launch {
                            updateState = UpdateUiState.Checking
                            updateState = when (val res = GitHubApkUpdater.checkForUpdate(BuildConfig.VERSION_NAME, githubAuthToken)) {
                                is GitHubApkUpdater.CheckResult.Available -> UpdateUiState.Available(res.update)
                                is GitHubApkUpdater.CheckResult.UpToDate -> UpdateUiState.UpToDate
                                is GitHubApkUpdater.CheckResult.NeedsAuth -> UpdateUiState.NeedsAuth(res.message)
                                is GitHubApkUpdater.CheckResult.Error -> UpdateUiState.Error(res.message)
                            }
                        }
                    },
                    onDownloadAndInstall = { avail ->
                        coroutineScope.launch {
                            val initTotalMb = (avail.artifact?.sizeBytes ?: 1L).coerceAtLeast(1L) / (1024f * 1024f)
                            updateState = UpdateUiState.Downloading(avail, 0f, 0f, initTotalMb)
                            val outcome = GitHubApkUpdater.downloadAndInstall(
                                context = context,
                                update = avail,
                                authToken = githubAuthToken
                            ) { frac, dl, total ->
                                updateState = UpdateUiState.Downloading(avail, frac, dl, total)
                            }
                            updateState = when (outcome) {
                                is GitHubApkUpdater.InstallOutcome.Launched -> UpdateUiState.Available(avail)
                                is GitHubApkUpdater.InstallOutcome.NeedsPermission ->
                                    UpdateUiState.NeedsPermission(avail, outcome.apkFile)
                                is GitHubApkUpdater.InstallOutcome.Error -> UpdateUiState.Error(outcome.message)
                            }
                        }
                    },
                    onRetryInstallAfterPermission = {
                        val pending = updateState as? UpdateUiState.NeedsPermission
                        if (pending != null) {
                            updateState = when (val res = GitHubApkUpdater.launchApkInstaller(context, pending.apkFile)) {
                                is GitHubApkUpdater.InstallOutcome.Launched -> UpdateUiState.Available(pending.update)
                                is GitHubApkUpdater.InstallOutcome.NeedsPermission -> pending
                                is GitHubApkUpdater.InstallOutcome.Error -> UpdateUiState.Error(res.message)
                            }
                        }
                    },
                    onClose = { showUpdateSheet = false }
                )
            }
        }

        // 4. DIRECT TRANSPARENT TOUCH HIT ZONES LOCKED ONTO 3D CRYSTAL PUSH TOWER & 3D ROTARY HANDLE
        // (ZERO misaligned 2D green circle rings! Disabled whenever Nail Lab or any parlor drawer is open!)
        if (!nailLabState.isOpen && !anyDrawerOpen) {
            val pushSize = 114.dp
            val pushOffsetX = (screenW * uiSnapshot.pushScreenX - pushSize / 2).coerceIn(0.dp, screenW - pushSize)
            val pushOffsetY = if (uiSnapshot.pushOnScreen) {
                (screenH * uiSnapshot.pushScreenY - pushSize / 2).coerceIn(95.dp, screenH - pushSize - 108.dp)
            } else {
                screenH - pushSize - 118.dp
            }

            Box(
                modifier = Modifier
                    .offset(x = pushOffsetX, y = pushOffsetY)
                    .size(pushSize)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                rendererRef?.setPushCapPressed(true)
                                rendererRef?.pressPushButton()
                                tryAwaitRelease()
                                rendererRef?.setPushCapPressed(false)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (gameLoop.pushPromptActive) {
                    Canvas(modifier = Modifier.size(pushSize)) {
                        val r = size.minDimension * 0.45f
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        drawArc(
                            color = Color(0xFFFF2455),
                            startAngle = -90f,
                            sweepAngle = 360f * gameLoop.pushCountdown.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(cx - r, cy - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        if (gameLoop.pushIsMashMode) {
                            val rIn = r - 7.dp.toPx()
                            val g = gameLoop.pushMashGauge.coerceIn(0f, 1f)
                            val gColor = when {
                                g >= 0.8f -> Color(0xFFFFE53B)
                                g >= 0.5f -> Color(0xFFFF2A55)
                                g >= 0.25f -> Color(0xFF3BE8B0)
                                else -> Color(0xFF45D2FF)
                            }
                            drawArc(
                                color = gColor,
                                startAngle = -90f,
                                sweepAngle = 360f * g,
                                useCenter = false,
                                topLeft = Offset(cx - rIn, cy - rIn),
                                size = Size(rIn * 2f, rIn * 2f),
                                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                    Text(
                        text = if (gameLoop.pushIsMashMode) "連打 PUSH!!" else "一撃 PUSH!!",
                        color = Color(0xFFFFEE88),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoImpactFont,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xE0990822))
                            .border(1.4.dp, Color(0xFFFFE57F), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            // Invisible direct touch target over the 3D GRAPHICA rotary handle knob (twisting it directly works too!)
            if (uiSnapshot.handleOnScreen) {
                val handleSize = 96.dp
                val handleOffsetX = (screenW * uiSnapshot.handleScreenX - handleSize / 2).coerceIn(0.dp, screenW - handleSize)
                val handleOffsetY = (screenH * uiSnapshot.handleScreenY - handleSize / 2).coerceIn(120.dp, screenH - handleSize - 104.dp)
                Box(
                    modifier = Modifier
                        .offset(x = handleOffsetX, y = handleOffsetY)
                        .size(handleSize)
                        .pointerInput(isHoldLocked) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    setPowerAndHandle(offsetToPower(offset, size.width.toFloat(), size.height.toFloat()), true)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    setPowerAndHandle(offsetToPower(change.position, size.width.toFloat(), size.height.toFloat()), true)
                                },
                                onDragEnd = { if (!isHoldLocked) setPowerAndHandle(handlePower, false) },
                                onDragCancel = { if (!isHoldLocked) setPowerAndHandle(handlePower, false) }
                            )
                        }
                        .pointerInput(isHoldLocked) {
                            detectTapGestures(
                                onPress = { offset ->
                                    setPowerAndHandle(offsetToPower(offset, size.width.toFloat(), size.height.toFloat()), true)
                                    tryAwaitRelease()
                                    if (!isHoldLocked) setPowerAndHandle(handlePower, false)
                                }
                            )
                        }
                )
            }
        }

        // 4c. Foreground Bonus Payout Board, Peak Callout Stamp, Left-Shoot Hazard Banner & Giant One-Tap CTA
        DopamineForegroundCta(
            gameLoop = gameLoop,
            isRightShootingActive = isRightShootingActive,
            suppressOverlays = anyDrawerOpen || nailLabState.isOpen,
            onAutoRightShoot = { startAutoRightShoot() },
            showLeftShootWarning = gameLoop.leftShootWarningActive
        )

        // 5. Ergonomic Single-Thumb Parlor Torque Handle Deck (tucked flush at the bottom of the cabinet!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            if (nailLabState.isOpen) {
                NailLabSheet(
                    state = nailLabState,
                    spinsPer1k = dataLamp.spinsPer1k,
                    onSelectGroup = { g -> applyNailLab(nailLabState.copy(selectedGroup = g), playHammer = false) },
                    onNudge = { g, step -> applyNailLab(nailLabState.nudge(g, step), playHammer = true) },
                    onApplyPreset = { p -> applyNailLab(nailLabState.applyPreset(p), playHammer = true) },
                    onClose = { applyNailLab(nailLabState.copy(isOpen = false), playHammer = false) }
                )
            } else {
                val accent = Color(customSettings.machine.theme.accentHex)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xEB0B0F1E), Color(0xF5050812))
                            )
                        )
                        .border(
                            1.2.dp,
                            if (gameLoop.rightShootGuided) Color(0xDDFFD24A) else accent.copy(alpha = 0.52f),
                            RoundedCornerShape(15.dp)
                        )
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Row 1: Tactile Parlor Torque Power Bar (with real detent notches: 50%左 / 56%ブッコミ / 70%天 / 92%右)
                    val deckAccent = Color(customSettings.machine.theme.accentHex)
                    val deckSecondary = Color(customSettings.machine.theme.secondaryHex)
                    ParlorTorqueSliderBar(
                        power = handlePower,
                        isShooting = isShooting,
                        rightShootGuided = gameLoop.rightShootGuided,
                        isHanemono = isHanemonoActive,
                        themeAccent = deckAccent,
                        themeSecondary = deckSecondary,
                        onPowerDrag = { p, firing ->
                            setPowerAndHandle(p, firing || isHoldLocked)
                        }
                    )

                    // Row 2: Instant Aim Chips (auto-fires on 右打ち or 羽根狙い during BONUS/RUSH!) + 固定 + 単発 + 玉貸し + 演習
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AimChip("左打ち", 0.50f, handlePower, deckAccent) { p ->
                                setPowerAndHandle(p, isShooting)
                            }
                            AimChip(
                                label = if (isHanemonoActive && gameLoop.rightShootGuided) "▶羽根狙い!!" else "天打ち",
                                targetPower = if (isHanemonoActive && gameLoop.rightShootGuided) 0.58f else 0.70f,
                                currentPower = handlePower,
                                accent = if (isHanemonoActive && gameLoop.rightShootGuided) Color(0xFF3BE8B0) else Color(0xFFFFC145)
                            ) { p ->
                                if (isHanemonoActive && gameLoop.rightShootGuided) {
                                    isHoldLocked = true
                                    setPowerAndHandle(p, true)
                                } else {
                                    setPowerAndHandle(p, isShooting)
                                }
                            }
                            AimChip(
                                label = if (!isHanemonoActive && gameLoop.rightShootGuided) "▶右打ち!!" else "右打ち",
                                targetPower = 0.92f,
                                currentPower = handlePower,
                                accent = Color(0xFFFF365E)
                            ) { p ->
                                if (!isHanemonoActive && gameLoop.rightShootGuided) {
                                    isHoldLocked = true
                                    setPowerAndHandle(p, true)
                                } else {
                                    setPowerAndHandle(p, isShooting)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ActionPill(
                                label = if (isHoldLocked && isShooting) "●発射中" else "打つ固定",
                                active = isHoldLocked && isShooting,
                                accent = if (isRightShootingActive) Color(0xFFFF365E) else Color(0xFF3BE8B0),
                                onClick = {
                                    if (isHoldLocked && isShooting) {
                                        isHoldLocked = false
                                        setPowerAndHandle(handlePower, false)
                                    } else {
                                        isHoldLocked = true
                                        setPowerAndHandle(handlePower, true)
                                    }
                                }
                            )
                            ActionPill(
                                label = "単発",
                                active = false,
                                accent = Color(0xFF45C9FF),
                                onClick = {
                                    rendererRef?.setHandleVisualPower(handlePower)
                                    nativeSim.fireOnce(handlePower)
                                    if (!isHanemonoActive && handlePower >= 0.84f && !gameLoop.isRightShootPhase) {
                                        rendererRef?.notifyRightShootInputInNormalPlay()
                                    }
                                }
                            )
                            ActionPill(
                                label = "玉貸し",
                                active = showSandSheet,
                                accent = Color(0xFFFFD046),
                                onClick = {
                                    if (sandState.cardInserted) {
                                        performSandLend()
                                    } else {
                                        closeAllDrawers()
                                        showSandSheet = true
                                    }
                                }
                            )
                            if (customSettings.specMode == MachineSpecMode.PRACTICE) {
                                ActionPill(
                                    label = "激アツ",
                                    active = gameLoop.isHotSpin || gameLoop.isFeverActive,
                                    accent = Color(0xFFFF3666),
                                    onClick = { rendererRef?.triggerPracticeHotShowcase() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParlorTorqueSliderBar(
    power: Float,
    isShooting: Boolean,
    rightShootGuided: Boolean,
    isHanemono: Boolean = false,
    themeAccent: Color = Color(0xFF3BE8B0),
    themeSecondary: Color = Color(0xFFFFC145),
    onPowerDrag: (Float, Boolean) -> Unit
) {
    val activeColor = when {
        power >= 0.84f -> Color(0xFFFF365E)
        power >= 0.64f -> Color(0xFFFFC145)
        power >= 0.42f -> themeAccent
        else -> Color(0xFF42C8F5)
    }
    val zoneLabel = when {
        power >= 0.84f -> "右打ち"
        isHanemono && power in 0.50f..0.66f -> "羽根狙い"
        power >= 0.64f -> "天打ち"
        power >= 0.53f -> "ブッコミ"
        else -> "左打ち"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "HANDLE",
            color = Color(0xFF8CA2CC),
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Accurate fractional zone tick labels aligned directly over 50%, 70%, 92% detents!
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val trackW = maxWidth
                Text(
                    text = if (isHanemono && rightShootGuided) "羽根 58%" else "左 50%",
                    color = if (isHanemono && rightShootGuided) Color(0xFF66FFB2) else themeAccent.copy(alpha = 0.85f),
                    fontSize = 7.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = if (isHanemono && rightShootGuided) FontWeight.Black else FontWeight.Bold,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(
                        x = (trackW * (if (isHanemono && rightShootGuided) 0.58f else 0.50f) - 16.dp).coerceIn(0.dp, trackW - 42.dp)
                    )
                )
                Text(
                    text = "天 70%",
                    color = Color(0xAAFFD066),
                    fontSize = 7.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(x = (trackW * 0.70f - 14.dp).coerceIn(0.dp, trackW - 38.dp))
                )
                Text(
                    text = "右 92%",
                    color = if (!isHanemono && rightShootGuided) Color(0xFFFFEA78) else Color(0xBBFF5A7E),
                    fontSize = 7.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(x = (trackW * 0.92f - 22.dp).coerceIn(0.dp, trackW - 36.dp))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { off ->
                                val p = (off.x / size.width.coerceAtLeast(1)).coerceIn(0.10f, 1.0f)
                                onPowerDrag(p, true)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.10f, 1.0f)
                                onPowerDrag(p, true)
                            },
                            onDragEnd = { onPowerDrag(power, false) },
                            onDragCancel = { onPowerDrag(power, false) }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = { off ->
                                val p = (off.x / size.width.coerceAtLeast(1)).coerceIn(0.10f, 1.0f)
                                onPowerDrag(p, true)
                                tryAwaitRelease()
                                onPowerDrag(p, false)
                            }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val barH = 8.dp.toPx()
                    val topY = (h - barH) * 0.5f

                    drawRoundRect(
                        color = Color(0xFF131B2E),
                        topLeft = Offset(0f, topY),
                        size = Size(w, barH),
                        cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
                    )
                    // Highlight target zone: 50..66% Wing Scoop on Hanemono, 84..98% Right-Shooting Highway on Digipachi!
                    if (rightShootGuided) {
                        if (isHanemono) {
                            drawRoundRect(
                                color = Color(0x993BE8B0),
                                topLeft = Offset(w * 0.50f, topY - 2.dp.toPx()),
                                size = Size(w * 0.16f, barH + 4.dp.toPx()),
                                cornerRadius = CornerRadius(barH * 0.6f, barH * 0.6f)
                            )
                        } else {
                            drawRoundRect(
                                color = Color(0x99FF365E),
                                topLeft = Offset(w * 0.84f, topY - 2.dp.toPx()),
                                size = Size(w * 0.14f, barH + 4.dp.toPx()),
                                cornerRadius = CornerRadius(barH * 0.6f, barH * 0.6f)
                            )
                        }
                    }
                    val fillW = (w * power).coerceAtLeast(barH)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(themeAccent.copy(alpha = 0.65f), themeAccent, themeSecondary, Color(0xFFFF365E))
                        ),
                        topLeft = Offset(0f, topY),
                        size = Size(fillW, barH),
                        cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
                    )
                    val ticks = floatArrayOf(0.50f, 0.58f, 0.70f, 0.92f)
                    ticks.forEach { t ->
                        val tx = w * t
                        val highlight = (isHanemono && rightShootGuided && t == 0.58f) ||
                            (!isHanemono && rightShootGuided && t > 0.85f)
                        drawLine(
                            color = if (highlight) Color(0xFFFFE57F) else Color(0xBBFFFFFF),
                            start = Offset(tx, topY - 2.5.dp.toPx()),
                            end = Offset(tx, topY + barH + 2.5.dp.toPx()),
                            strokeWidth = if (highlight) 2.2.dp.toPx() else 1.2.dp.toPx()
                        )
                    }
                    val knobX = (w * power).coerceIn(8.dp.toPx(), w - 8.dp.toPx())
                    val knobCy = h * 0.5f
                    drawCircle(
                        color = activeColor.copy(alpha = if (isShooting) 0.45f else 0.25f),
                        radius = 10.dp.toPx(),
                        center = Offset(knobX, knobCy)
                    )
                    drawCircle(
                        color = Color(0xFFF2F6FF),
                        radius = 6.5.dp.toPx(),
                        center = Offset(knobX, knobCy)
                    )
                    drawCircle(
                        color = activeColor,
                        radius = 3.2.dp.toPx(),
                        center = Offset(knobX, knobCy)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(activeColor.copy(alpha = 0.22f))
                .border(1.dp, activeColor.copy(alpha = 0.80f), RoundedCornerShape(7.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = "$zoneLabel ${(power * 100f).roundToInt()}%",
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont
            )
        }
    }
}

private fun offsetToPower(offset: Offset, width: Float, height: Float): Float {
    val dx = offset.x - width * 0.5f
    val dy = offset.y - height * 0.5f
    var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
    if (deg < 0f) deg += 360f
    var rel = deg - 135f
    if (rel < 0f) rel += 360f
    return when {
        rel <= 270f -> (rel / 270f).coerceIn(0.05f, 1f)
        rel > 315f -> 0.05f
        else -> 1f
    }
}

@Composable
private fun AimChip(
    label: String,
    targetPower: Float,
    currentPower: Float,
    accent: Color,
    onSelect: (Float) -> Unit
) {
    val selected = abs(currentPower - targetPower) < 0.06f
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.30f) else Color(0xAA0A0F1E))
            .border(
                1.1.dp,
                if (selected) accent else Color(0x38647CA8),
                RoundedCornerShape(8.dp)
            )
            .clickable { onSelect(targetPower) }
            .padding(horizontal = 7.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color(0xFFD0DCF2),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Black,
            fontFamily = if (label.startsWith("▶")) PachinkoImpactFont else PachinkoUiFont
        )
    }
}

@Composable
private fun ActionPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.32f) else Color(0xAA0D1426))
            .border(
                1.1.dp,
                if (active) accent else Color(0x447B96C7),
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFEAF1FF),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Black,
            fontFamily = if (label == "激アツ") PachinkoDisplayFont else PachinkoUiFont
        )
    }
}
