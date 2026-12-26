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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.update.GitHubApkUpdater
import java.io.File

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data object UpToDate : UpdateUiState()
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
 * GlassCode-inspired GitHub Releases in-app OTA APK auto-update & auto-install panel.
 */
@Composable
fun GitHubUpdateSheet(
    currentVersion: String,
    state: UpdateUiState,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (GitHubApkUpdater.AvailableUpdate) -> Unit,
    onRetryInstallAfterPermission: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "現在 v$currentVersion · ${GitHubApkUpdater.REPOSITORY}",
                    color = Color(0xFF93A8CE),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFBBD0F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        when (state) {
            is UpdateUiState.Idle -> {
                Text(
                    text = "GitHub Releases から最新 APK を自動検証（URL/サイズ/SHA-256）してアプリ内で直接インストールできます。",
                    color = Color(0xFFC5D4EE),
                    fontSize = 11.sp
                )
                UpdateActionButton("最新リリースを確認", Color(0xFF45D2FF), onCheckNow)
            }

            is UpdateUiState.Checking -> {
                Text(
                    text = "GitHub Releases を確認中...",
                    color = Color(0xFF6FE4FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            is UpdateUiState.UpToDate -> {
                Text(
                    text = "最新バージョン (v$currentVersion) を使用中です。",
                    color = Color(0xFF3BE8B0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                UpdateActionButton("もう一度確認", Color(0xFF45D2FF), onCheckNow)
            }

            is UpdateUiState.Available -> {
                val u = state.update
                Text(
                    text = "新バージョン v${u.version} が利用可能です！",
                    color = Color(0xFFFFD84D),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
                if (u.releaseNotes.isNotBlank()) {
                    Text(
                        text = u.releaseNotes,
                        color = Color(0xFFC7D6F0),
                        fontSize = 11.sp,
                        maxLines = 4
                    )
                }
                val sizeInfo = u.artifact?.let {
                    val verifyLabel = if (it.sha256 != null) "SHA-256 検証あり" else "サイズ・HTTPS 検証あり"
                    "%.1f MB · %s".format(it.sizeBytes / (1024f * 1024f), verifyLabel)
                } ?: "APK アセット未添付"
                Text(
                    text = sizeInfo,
                    color = Color(0xFF8EA4CC),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                UpdateActionButton(
                    label = "ダウンロード＆自動インストール (v${u.version})",
                    accent = Color(0xFFFFC847),
                    onClick = { onDownloadAndInstall(u) }
                )
            }

            is UpdateUiState.Downloading -> {
                val pct = (state.fraction * 100f).toInt()
                Text(
                    text = "v${state.update.version} ダウンロード中... $pct% (%.1f / %.1f MB)"
                        .format(state.downloadedMb, state.totalMb),
                    color = Color(0xFF6FE4FF),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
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
                    fontSize = 11.sp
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
                    fontSize = 11.sp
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
            fontWeight = FontWeight.ExtraBold
        )
    }
}
