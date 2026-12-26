package com.vzone.pachinko.ui

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vzone.pachinko.BuildConfig
import com.vzone.pachinko.game.GameCustomSettings
import com.vzone.pachinko.game.NailLabState
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.VZoneNative
import com.vzone.pachinko.render.CameraViewMode
import com.vzone.pachinko.render.PachinkoSceneRenderer
import com.vzone.pachinko.render.RenderFrameUiSnapshot
import com.vzone.pachinko.update.GitHubApkUpdater
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2

@Composable
fun VZoneScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val nativeSim = remember { VZoneNative() }
    val haptics = remember { HapticsController(context) }

    var uiSnapshot by remember { mutableStateOf(RenderFrameUiSnapshot()) }
    var handlePower by remember { mutableFloatStateOf(0.50f) }
    var isShooting by remember { mutableStateOf(false) }
    var isHoldLocked by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var cameraMode by remember { mutableStateOf(CameraViewMode.PARLOR_3D) }
    var rendererRef by remember { mutableStateOf<PachinkoSceneRenderer?>(null) }

    // Interactive Drawers: Data Lamp, 0.1 mm Nail Lab, Real-Machine Custom/Guide, GitHub OTA Updater
    var showDataLamp by remember { mutableStateOf(false) }
    var showCustomSheet by remember { mutableStateOf(false) }
    var customSettings by remember { mutableStateOf(GameCustomSettings()) }
    var nailLabState by remember { mutableStateOf(NailLabState()) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }

    val latestUpdateState by rememberUpdatedState(updateState)

    // Silent background GitHub Release check on launch (GlassCode-style OTA)
    LaunchedEffect(Unit) {
        updateState = UpdateUiState.Checking
        updateState = when (val res = GitHubApkUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
            is GitHubApkUpdater.CheckResult.Available -> UpdateUiState.Available(res.update)
            is GitHubApkUpdater.CheckResult.UpToDate -> UpdateUiState.UpToDate
            is GitHubApkUpdater.CheckResult.Error -> UpdateUiState.Idle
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

    fun setPowerAndHandle(p: Float, shooting: Boolean) {
        handlePower = p.coerceIn(0.05f, 1f)
        isShooting = shooting
        rendererRef?.setHandleVisualPower(handlePower)
        nativeSim.setHandle(handlePower, shooting)
    }

    fun applyNailLab(next: NailLabState, playHammer: Boolean) {
        nailLabState = next
        rendererRef?.applyNailLabState(next)
        if (playHammer) {
            nativeSim.triggerNailHammerAudio(0.45f)
            haptics.onNailHammerTap()
        }
    }

    fun applyCustomSettings(next: GameCustomSettings) {
        customSettings = next
        rendererRef?.updateCustomSettings(next)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060D))
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        // 1. 100% FULL-BLEED 3D FULL-BODY GRAPHICA PACHINKO CABINET (208 mm depth, pearl-white armor,
        //    protruding 3D Crystal PUSH Tower, 3D Rotary Handle, Dedicated Right-Shooting Highway!)
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        rendererRef?.addUserOrbitDelta(
                            deltaYawDeg = dragAmount.x * 0.14f,
                            deltaPitchDeg = dragAmount.y * 0.10f
                        )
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
                    r.setHandleVisualPower(handlePower)
                    r.resume()
                    rendererRef = r
                }
            }
        )

        // 2. Razor-clean perimeter-only crimson Saki-bare / electric gold Fever edge aura
        if (gameLoop.sakiBareFlash > 0.02f || gameLoop.isFeverActive || gameLoop.pushPromptActive) {
            val auraColor = when {
                gameLoop.sakiBareFlash > 0.02f || gameLoop.pushPromptActive -> Color(0xFFFF143C)
                else -> Color(0xFFFFC13B)
            }
            val auraAlpha = when {
                gameLoop.sakiBareFlash > 0.02f -> (gameLoop.sakiBareFlash * 0.56f).coerceIn(0f, 0.56f)
                gameLoop.pushPromptActive -> 0.40f
                else -> 0.24f
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha),
                            0.05f to Color.Transparent,
                            0.95f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha)
                        )
                    )
                    .background(
                        Brush.horizontalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha * 0.85f),
                            0.06f to Color.Transparent,
                            0.94f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha * 0.85f)
                        )
                    )
            )
        }

        // 3. Ultra-slim Dark-Glass Top HUD Strip (metrics + 3D Camera Mode cycle + Custom + Data + Nail Lab + OTA)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC2070B16))
                    .border(1.dp, Color(0x387EA8FF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricBadge("持ち玉", "${telemetry.credits}", Color(0xFFF3F7FF))
                    MetricBadge(
                        if (gameLoop.feverCombo > 0) "連" else "回転",
                        if (gameLoop.feverCombo > 0) "${gameLoop.feverCombo}連" else "%.0f".format(dataLamp.spinsPer1k),
                        if (gameLoop.feverCombo > 0) Color(0xFFFFD84D) else Color(0xFF6FE4FF)
                    )
                    MetricBadge(
                        "FPS",
                        "${uiSnapshot.fps}",
                        if (uiSnapshot.fps >= 50) Color(0xFF47E6B1) else Color(0xFFFFAA44)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniPillButton(
                        label = cameraMode.label,
                        active = true,
                        accent = Color(0xFF6CE2FF),
                        onClick = {
                            val next = cameraMode.next()
                            cameraMode = next
                            rendererRef?.setCameraMode(next)
                        }
                    )
                    MiniPillButton(
                        label = customSettings.specMode.denomDesc,
                        active = showCustomSheet,
                        accent = Color(0xFFFF5A7E),
                        onClick = {
                            showCustomSheet = !showCustomSheet
                            if (showCustomSheet) {
                                showDataLamp = false
                                showUpdateSheet = false
                            }
                        }
                    )
                    MiniPillButton(
                        label = "データ",
                        active = showDataLamp,
                        accent = Color(0xFFFFD466),
                        onClick = {
                            showDataLamp = !showDataLamp
                            if (showDataLamp) {
                                showCustomSheet = false
                                showUpdateSheet = false
                            }
                        }
                    )
                    MiniPillButton(
                        label = "釘",
                        active = nailLabState.isOpen,
                        accent = Color(0xFF45D8FF),
                        onClick = {
                            val nextOpen = !nailLabState.isOpen
                            applyNailLab(nailLabState.copy(isOpen = nextOpen), playHammer = false)
                        }
                    )
                    MiniPillButton(
                        label = if (hasUpdateAvailable) "UPD●" else "v${BuildConfig.VERSION_NAME}",
                        active = showUpdateSheet || hasUpdateAvailable,
                        accent = if (hasUpdateAvailable) Color(0xFFFFC847) else Color(0xFF9FB4D9),
                        onClick = {
                            showUpdateSheet = !showUpdateSheet
                            if (showUpdateSheet) {
                                showDataLamp = false
                                showCustomSheet = false
                            }
                        }
                    )
                    MiniPillButton(
                        label = if (isMuted) "🔇" else "🔊",
                        active = !isMuted,
                        accent = Color(0xFF45C9FF),
                        onClick = {
                            isMuted = !isMuted
                            nativeSim.setMuted(isMuted)
                            haptics.enabled = !isMuted
                        }
                    )
                }
            }

            AnimatedVisibility(visible = showCustomSheet) {
                MachineCustomSheet(
                    settings = customSettings,
                    onUpdate = { applyCustomSettings(it) },
                    onClose = { showCustomSheet = false }
                )
            }

            AnimatedVisibility(visible = showDataLamp) {
                DataLampOverlay(
                    stats = dataLamp,
                    onClose = { showDataLamp = false }
                )
            }

            AnimatedVisibility(visible = showUpdateSheet) {
                GitHubUpdateSheet(
                    currentVersion = BuildConfig.VERSION_NAME,
                    state = updateState,
                    onCheckNow = {
                        coroutineScope.launch {
                            updateState = UpdateUiState.Checking
                            updateState = when (val res = GitHubApkUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
                                is GitHubApkUpdater.CheckResult.Available -> UpdateUiState.Available(res.update)
                                is GitHubApkUpdater.CheckResult.UpToDate -> UpdateUiState.UpToDate
                                is GitHubApkUpdater.CheckResult.Error -> UpdateUiState.Error(res.message)
                            }
                        }
                    },
                    onDownloadAndInstall = { avail ->
                        coroutineScope.launch {
                            updateState = UpdateUiState.Downloading(avail, 0f, 0f, 1f)
                            val outcome = GitHubApkUpdater.downloadAndInstall(context, avail) { frac, dl, total ->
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

        // 4. DIRECT TRANSPARENT TOUCH ZONES LOCKED PIXEL-PERFECTLY TO THE REAL 3D CRYSTAL PUSH TOWER
        //    AND 3D ROTARY HANDLE VIA LIVE CAMERA PROJECTION!
        if (!nailLabState.isOpen) {
            val pushSize = 112.dp
            val pushOffsetX = (screenW * uiSnapshot.pushScreenX - pushSize / 2).coerceIn(0.dp, screenW - pushSize)
            val pushOffsetY = if (uiSnapshot.pushOnScreen) {
                (screenH * uiSnapshot.pushScreenY - pushSize / 2).coerceIn(80.dp, screenH - pushSize - 64.dp)
            } else {
                screenH - pushSize - 82.dp
            }

            // 4a. Direct Touch Target over the 3D Crystal PUSH Tower (physically depresses the 3D cap!)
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
                        val r = size.minDimension * 0.46f
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        drawArc(
                            color = Color(0xFFFF2A55),
                            startAngle = -90f,
                            sweepAngle = 360f * gameLoop.pushCountdown.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(cx - r, cy - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = "一撃 PUSH!!",
                        color = Color(0xFFFFEE88),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xD9990822))
                            .border(1.2.dp, Color(0xFFFFE57F), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            // 4b. Direct Transparent Rotary Touch Ring locked pixel-perfectly onto the 3D GRAPHICA Handle!
            val handleSize = 104.dp
            val handleOffsetX = if (uiSnapshot.handleOnScreen) {
                (screenW * uiSnapshot.handleScreenX - handleSize / 2).coerceIn(0.dp, screenW - handleSize)
            } else {
                screenW - handleSize - 10.dp
            }
            val handleOffsetY = if (uiSnapshot.handleOnScreen) {
                (screenH * uiSnapshot.handleScreenY - handleSize / 2).coerceIn(100.dp, screenH - handleSize - 68.dp)
            } else {
                screenH - handleSize - 76.dp
            }

            Box(
                modifier = Modifier
                    .offset(x = handleOffsetX, y = handleOffsetY)
                    .size(handleSize)
                    .pointerInput(isHoldLocked) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val p = offsetToPower(offset, size.width.toFloat(), size.height.toFloat())
                                setPowerAndHandle(p, true)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = offsetToPower(change.position, size.width.toFloat(), size.height.toFloat())
                                setPowerAndHandle(p, true)
                            },
                            onDragEnd = { if (!isHoldLocked) setPowerAndHandle(handlePower, false) },
                            onDragCancel = { if (!isHoldLocked) setPowerAndHandle(handlePower, false) }
                        )
                    }
                    .pointerInput(isHoldLocked) {
                        detectTapGestures(
                            onPress = { offset ->
                                val p = offsetToPower(offset, size.width.toFloat(), size.height.toFloat())
                                setPowerAndHandle(p, true)
                                tryAwaitRelease()
                                if (!isHoldLocked) setPowerAndHandle(handlePower, false)
                            }
                        )
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                // Ultra-thin diegetic power arc ring centered RIGHT AROUND the 3D white/chrome GRAPHICA handle!
                Canvas(modifier = Modifier.size(handleSize)) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = size.minDimension * 0.46f
                    val stroke = 3.5.dp.toPx()
                    drawArc(
                        color = if (gameLoop.rightShootGuided) Color(0x88FFD24A) else Color(0x38FFFFFF),
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    val arcColor = when {
                        handlePower >= 0.80f -> Color(0xFFFF365E)
                        handlePower >= 0.62f -> Color(0xFFFFC145)
                        handlePower >= 0.38f -> Color(0xFF3BE8B0)
                        else -> Color(0xFF42C8F5)
                    }
                    drawArc(
                        color = arcColor,
                        startAngle = 135f,
                        sweepAngle = 270f * handlePower,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "${(handlePower * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xC8090D1A))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }

        // 5. Ultra-Compact Single-Row Aiming & Hold Strip at very bottom (over lower black speaker skirt)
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xB8070B16))
                        .border(1.dp, Color(0x337EA8FF), RoundedCornerShape(12.dp))
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AimChip("左打ち", 0.50f, handlePower, Color(0xFF3BE8B0)) { p ->
                            setPowerAndHandle(p, isShooting)
                        }
                        AimChip("天打ち", 0.70f, handlePower, Color(0xFFFFC145)) { p ->
                            setPowerAndHandle(p, isShooting)
                        }
                        AimChip(
                            label = if (gameLoop.rightShootGuided) "▶右打ち!!" else "右打ち",
                            targetPower = 0.92f,
                            currentPower = handlePower,
                            accent = Color(0xFFFF365E)
                        ) { p ->
                            setPowerAndHandle(p, isShooting)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ActionPill(
                            label = if (isHoldLocked && isShooting) "●固定" else "固定",
                            active = isHoldLocked && isShooting,
                            accent = Color(0xFF3BE8B0),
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
                            }
                        )
                        ActionPill(
                            label = "RST",
                            active = false,
                            accent = Color(0xFF9AA8C7),
                            onClick = {
                                isHoldLocked = false
                                setPowerAndHandle(0.50f, false)
                                nailLabState = NailLabState()
                                rendererRef?.resetGame()
                            }
                        )
                    }
                }
            }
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
private fun MetricBadge(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            color = Color(0x9995A8CC),
            fontSize = 8.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun MiniPillButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else Color(0x3324314A))
            .border(1.dp, if (active) accent.copy(alpha = 0.72f) else Color(0x336C82AB), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFFB5C3DE),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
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
    val selected = kotlin.math.abs(currentPower - targetPower) < 0.06f
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.28f) else Color(0xAA0A0F1E))
            .border(
                1.dp,
                if (selected) accent else Color(0x38647CA8),
                RoundedCornerShape(8.dp)
            )
            .clickable { onSelect(targetPower) }
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) accent else Color(0xFFD0DCF2),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold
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
            .background(if (active) accent.copy(alpha = 0.30f) else Color(0xAA0D1426))
            .border(
                1.dp,
                if (active) accent else Color(0x447B96C7),
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFFEAF1FF),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
