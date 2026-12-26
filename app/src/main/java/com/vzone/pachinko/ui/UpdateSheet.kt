package com.vzone.pachinko.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.update.GitHubApkUpdater
import java.io.File
import java.util.Locale

internal fun formatApkSizeInfo(sizeBytes: Long, hasSha256: Boolean): String {
    val verifyLabel = if (hasSha256) "SHA-256 検証あり" else "サイズ・HTTPS 検証あり"
    return String.format(Locale.US, "%.1f MB · %s", sizeBytes / (1024f * 1024f), verifyLabel)
}

internal fun formatDownloadProgress(
    version: String,
    fraction: Float,
    downloadedMb: Float,
    totalMb: Float
): String {
    val pct = (fraction.coerceIn(0f, 1f) * 100f).toInt()
    return String.format(Locale.US, "v%s ダウンロード中... %d%% (%.1f / %.1f MB)", version, pct, downloadedMb, totalMb)
}

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data object UpToDate : UpdateUiState()
    data class NeedsAuth(val message: String) : UpdateUiState()
    data class Available(val update: GitHubApkUpdater.AvailableUpdate) : UpdateUiState()
    data class Downloading(
        val update: GitHubApkUpdater.AvailableUpdate,
        val fraction: Float,
        val downloadedMb: Float,
        val totalMb: Float
    ) : UpdateUiState()
    data class NeedsPermission(
        val update: GitHubApkUpdater.AvailableUpdate,
        val apkFile: File
    ) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

/**
 * GlassCode-inspired GitHub Releases in-app OTA APK auto-update & auto-install panel,
 * with optional on-device GitHub PAT auth for Private repository releases.
 */
@Composable
fun GitHubUpdateSheet(
    currentVersion: String,
    state: UpdateUiState,
    savedTokenMask: String,
    onSaveTokenAndCheck: (String) -> Unit,
    onClearToken: () -> Unit,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (GitHubApkUpdater.AvailableUpdate) -> Unit,
    onRetryInstallAfterPermission: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTokenEditor by remember { mutableStateOf(state is UpdateUiState.NeedsAuth) }
    var tokenInput by remember { mutableStateOf("") }
    val authBusy = state is UpdateUiState.Checking || state is UpdateUiState.Downloading

    LaunchedEffect(state) {
        if (state is UpdateUiState.NeedsAuth) {
            showTokenEditor = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2080D1B))
            .border(1.2.dp, Color(0x66FFC847), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "GITHUB アプリ内アップデート",
                    color = Color(0xFFFFD466),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = "現在 v$currentVersion · ${GitHubApkUpdater.REPOSITORY}",
                    color = Color(0xFF93A8CE),
                    fontSize = 10.sp,
                    fontFamily = PachinkoUiFont
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFBBD0F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        // Private Repository PAT Auth Bar (stored strictly on-device, sent ONLY to api.github.com)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0E1528))
                .border(
                    1.dp,
                    if (savedTokenMask.isNotEmpty()) Color(0x553BE8B0) else Color(0x44FFC847),
                    RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (savedTokenMask.isNotEmpty()) {
                            "GitHub 認証トークン: 設定済 ($savedTokenMask)"
                        } else {
                            "GitHub 認証トークン: 未設定（公開リポは不要）"
                        },
                        color = if (savedTokenMask.isNotEmpty()) Color(0xFF52F2BF) else Color(0xFF8EC5FF),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PachinkoUiFont
                    )
                    Text(
                        text = "任意: レート制限緩和や Private 運用時のみ PAT を端末内保存",
                        color = Color(0xFF8399BE),
                        fontSize = 8.4.sp,
                        fontFamily = PachinkoUiFont
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (savedTokenMask.isNotEmpty()) {
                        Text(
                            text = "削除",
                            color = if (authBusy) Color(0xFF6B7B96) else Color(0xFFFF8AA0),
                            fontSize = 9.2.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x28FF365E))
                                .border(0.8.dp, if (authBusy) Color(0x446B7B96) else Color(0x88FF365E), RoundedCornerShape(6.dp))
                                .clickable(enabled = !authBusy) {
                                    tokenInput = ""
                                    showTokenEditor = false
                                    onClearToken()
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = if (showTokenEditor) "隠す" else if (savedTokenMask.isNotEmpty()) "変更" else "設定",
                        color = if (authBusy) Color(0xFF6B7B96) else Color(0xFF6FE4FF),
                        fontSize = 9.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x2845D2FF))
                            .border(0.8.dp, if (authBusy) Color(0x446B7B96) else Color(0x8845D2FF), RoundedCornerShape(6.dp))
                            .clickable(enabled = !authBusy) { showTokenEditor = !showTokenEditor }
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            if (showTokenEditor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF070C18))
                            .border(1.dp, Color(0x556D87B8), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 7.dp)
                    ) {
                        if (tokenInput.isEmpty()) {
                            Text(
                                text = "github_pat_... を貼り付け",
                                color = Color(0xFF5D7094),
                                fontSize = 10.5.sp,
                                fontFamily = PachinkoUiFont
                            )
                        }
                        BasicTextField(
                            value = tokenInput,
                            onValueChange = { raw -> tokenInput = raw.filter { ch -> ch.code in 0x21..0x7E } },
                            enabled = !authBusy,
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password
                            ),
                            cursorBrush = SolidColor(Color(0xFFFFD466)),
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontFamily = PachinkoUiFont
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (!authBusy && tokenInput.isNotBlank()) Color(0x40FFC847) else Color(0x2226334E))
                            .border(
                                1.dp,
                                if (!authBusy && tokenInput.isNotBlank()) Color(0xFFFFC847) else Color(0x444B5E82),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = !authBusy && tokenInput.isNotBlank()) {
                                val toSave = tokenInput
                                tokenInput = ""
                                showTokenEditor = false
                                onSaveTokenAndCheck(toSave)
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "保存",
                            color = if (!authBusy && tokenInput.isNotBlank()) Color(0xFFFFE57F) else Color(0xFF6B7D9E),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = PachinkoUiFont
                        )
                    }
                }
            }
        }

        when (state) {
            is UpdateUiState.Idle -> {
                Text(
                    text = "GitHub Releases から最新 APK を自動検証（URL/サイズ/SHA-256）してアプリ内で直接インストールできます。",
                    color = Color(0xFFC5D4EE),
                    fontSize = 11.sp,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton("最新リリースを確認", Color(0xFF45D2FF), onCheckNow)
            }

            is UpdateUiState.Checking -> {
                Text(
                    text = "GitHub Releases を確認中...",
                    color = Color(0xFF6FE4FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont
                )
            }

            is UpdateUiState.UpToDate -> {
                Text(
                    text = "最新バージョン (v$currentVersion) を使用中です。",
                    color = Color(0xFF3BE8B0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton("もう一度確認", Color(0xFF45D2FF), onCheckNow)
            }

            is UpdateUiState.NeedsAuth -> {
                Text(
                    text = state.message,
                    color = Color(0xFFFFD466),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton("認証後に再確認", Color(0xFF45D2FF), onCheckNow)
            }

            is UpdateUiState.Available -> {
                val u = state.update
                Text(
                    text = "新バージョン v${u.version} が利用可能です！",
                    color = Color(0xFFFFD84D),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                if (u.releaseNotes.isNotBlank()) {
                    Text(
                        text = u.releaseNotes,
                        color = Color(0xFFC7D6F0),
                        fontSize = 11.sp,
                        fontFamily = PachinkoUiFont,
                        maxLines = 4
                    )
                }
                val sizeInfo = u.artifact?.let {
                    formatApkSizeInfo(it.sizeBytes, it.sha256 != null)
                } ?: "APK アセット未添付"
                Text(
                    text = sizeInfo,
                    color = Color(0xFF8EA4CC),
                    fontSize = 10.sp,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton(
                    label = "ダウンロード＆自動インストール (v${u.version})",
                    accent = Color(0xFFFFC847),
                    onClick = { onDownloadAndInstall(u) }
                )
            }

            is UpdateUiState.Downloading -> {
                Text(
                    text = formatDownloadProgress(
                        version = state.update.version,
                        fraction = state.fraction,
                        downloadedMb = state.downloadedMb,
                        totalMb = state.totalMb
                    ),
                    color = Color(0xFF6FE4FF),
                    fontSize = 11.sp,
                    fontFamily = PachinkoDisplayFont,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF17223B))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(state.fraction.coerceIn(0.02f, 1f))
                            .height(8.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF39C6FF), Color(0xFFFFC847))
                                )
                            )
                    )
                }
            }

            is UpdateUiState.NeedsPermission -> {
                Text(
                    text = "Android の「不明なアプリのインストール」を許可してから、下のボタンでインストールを続行してください。",
                    color = Color(0xFFFFC847),
                    fontSize = 11.sp,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton(
                    label = "インストールを続行",
                    accent = Color(0xFF3BE8B0),
                    onClick = onRetryInstallAfterPermission
                )
            }

            is UpdateUiState.Error -> {
                Text(
                    text = state.message,
                    color = Color(0xFFFF6688),
                    fontSize = 11.sp,
                    fontFamily = PachinkoUiFont
                )
                UpdateActionButton("再試行", Color(0xFF45D2FF), onCheckNow)
            }
        }
    }
}

@Composable
private fun UpdateActionButton(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.22f))
            .border(1.2.dp, accent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PachinkoUiFont
        )
    }
}
