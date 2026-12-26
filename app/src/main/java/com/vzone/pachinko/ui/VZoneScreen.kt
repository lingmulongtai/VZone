package com.vzone.pachinko.ui

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.vzone.pachinko.render.PachinkoSceneRenderer
import com.vzone.pachinko.render.RenderFrameUiSnapshot
import com.vzone.pachinko.update.GitHubApkUpdater
import kotlinx.coroutines.launch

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
                    // Automatically resume pending APK install right after returning from Unknown App Sources settings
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060D))
    ) {
        // 1. Full-bleed Google Filament 3D Pachinko Machine
        //    (3D Top Speaker Crown + Embedded 60 FPS Anime LCD + Giant Drop-Down Oni-V Gimmick + Motorized Attacker + 480 Hz Physics)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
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
                gameLoop.sakiBareFlash > 0.02f -> (gameLoop.sakiBareFlash * 0.58f).coerceIn(0f, 0.58f)
                gameLoop.pushPromptActive -> 0.42f
                else -> 0.28f
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha),
                            0.055f to Color.Transparent,
                            0.945f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha)
                        )
                    )
                    .background(
                        Brush.horizontalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha * 0.85f),
                            0.07f to Color.Transparent,
                            0.93f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha * 0.85f)
                        )
                    )
            )
        }

        // 3. Ultra-slim Dark-Glass Top Data Lamp Strip (zero center clutter — the 3D embedded LCD is the star!)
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
                    .background(Color(0xC8070B16))
                    .border(1.dp, Color(0x387EA8FF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricBadge("持ち玉", "${telemetry.credits}", Color(0xFFF3F7FF))
                    MetricBadge(
                        if (gameLoop.feverCombo > 0) "連チャン" else "回転/1k",
                        if (gameLoop.feverCombo > 0) "${gameLoop.feverCombo}連" else "%.1f".format(dataLamp.spinsPer1k),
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

            // Expandable Real-Machine Custom & Practice Guide Drawer
            AnimatedVisibility(visible = showCustomSheet) {
                MachineCustomSheet(
                    settings = customSettings,
                    onUpdate = { applyCustomSettings(it) },
                    onClose = { showCustomSheet = false }
                )
            }

            // Expandable Data Lamp Drawer
            AnimatedVisibility(visible = showDataLamp) {
                DataLampOverlay(
                    stats = dataLamp,
                    onClose = { showDataLamp = false }
                )
            }

            // Expandable GitHub Releases OTA Update Sheet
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

        // 4. Physical Real-Machine Lower Cabinet Deck:
        //    [Left: Crimson 先バレ宝珠ランプ + Aiming/Hold Chips]  [Center: Sculpted 3D PUSH Button]  [Right: Stepless Rotary Handle]
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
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
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Compact aiming & shooting bar directly above physical lower console
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            AimChip("左ブッコミ", 0.50f, handlePower, Color(0xFF3BE8B0)) { p ->
                                handlePower = p
                                if (isShooting) nativeSim.setHandle(p, true)
                            }
                            AimChip("天打ち", 0.70f, handlePower, Color(0xFFFFC145)) { p ->
                                handlePower = p
                                if (isShooting) nativeSim.setHandle(p, true)
                            }
                            AimChip(
                                label = if (gameLoop.rightShootGuided) "▶右打ち!!" else "右打ち",
                                targetPower = 0.92f,
                                currentPower = handlePower,
                                accent = Color(0xFFFF365E)
                            ) { p ->
                                handlePower = p
                                if (isShooting) nativeSim.setHandle(p, true)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ActionPill(
                                label = if (isHoldLocked && isShooting) "●固定" else "固定",
                                active = isHoldLocked && isShooting,
                                accent = Color(0xFF3BE8B0),
                                onClick = {
                                    if (isHoldLocked && isShooting) {
                                        isHoldLocked = false
                                        isShooting = false
                                        nativeSim.setHandle(handlePower, false)
                                    } else {
                                        isHoldLocked = true
                                        isShooting = true
                                        nativeSim.setHandle(handlePower, true)
                                    }
                                }
                            )
                            ActionPill(
                                label = "単発",
                                active = false,
                                accent = Color(0xFF45C9FF),
                                onClick = { nativeSim.fireOnce(handlePower) }
                            )
                            ActionPill(
                                label = "RST",
                                active = false,
                                accent = Color(0xFF9AA8C7),
                                onClick = {
                                    isShooting = false
                                    isHoldLocked = false
                                    nativeSim.setHandle(handlePower, false)
                                    nailLabState = NailLabState()
                                    rendererRef?.resetGame()
                                }
                            )
                        }
                    }

                    // Physical Lower Cabinet Deck Tray (dark metallic housing with 3 hardware widgets!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xE0141A2D), Color(0xF5070A14))
                                )
                            )
                            .border(
                                1.2.dp,
                                if (gameLoop.isFeverActive) Color(0xAAFFC847)
                                else if (gameLoop.sakiBareFlash > 0.05f) Color(0xCCFF2448)
                                else Color(0x446885BA),
                                RoundedCornerShape(22.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Physical Crimson 先バレ宝珠ランプ (Po-kyuin Orb)
                        SakiBareOrbLamp(
                            flashIntensity = gameLoop.sakiBareFlash,
                            enabled = customSettings.sakiBareEnabled,
                            onClick = {
                                applyCustomSettings(
                                    customSettings.copy(sakiBareEnabled = !customSettings.sakiBareEnabled)
                                )
                            },
                            size = 66.dp
                        )

                        // Center: Sculpted 3D Giant Cabinet PUSH Button ("V-CONTROLLER")
                        GiantCabinetPushButton(
                            active = gameLoop.pushPromptActive,
                            countdown = gameLoop.pushCountdown,
                            isFever = gameLoop.isFeverActive,
                            onPress = { rendererRef?.pressPushButton() },
                            diameter = 86.dp
                        )

                        // Right: Tactile Stepless Rotary Pachinko Handle
                        SteplessPachinkoHandle(
                            power = handlePower,
                            isShooting = isShooting,
                            isHoldLocked = isHoldLocked,
                            highlightRightShoot = gameLoop.rightShootGuided,
                            onPowerChange = { p, shooting ->
                                handlePower = p
                                isShooting = shooting
                                nativeSim.setHandle(p, shooting)
                            },
                            onRelease = {
                                isShooting = false
                                nativeSim.setHandle(handlePower, false)
                            },
                            diameter = 104.dp
                        )
                    }
                }
            }
        }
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
            fontSize = 13.sp,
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
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFFB5C3DE),
            fontSize = 10.sp,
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
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) accent.copy(alpha = 0.26f) else Color(0xCC0A0F1E))
            .border(
                1.dp,
                if (selected) accent else Color(0x38647CA8),
                RoundedCornerShape(9.dp)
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
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) accent.copy(alpha = 0.28f) else Color(0xCC0D1426))
            .border(
                1.dp,
                if (active) accent else Color(0x447B96C7),
                RoundedCornerShape(9.dp)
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
