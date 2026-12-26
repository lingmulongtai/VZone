package com.vzone.pachinko.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * GitHub Releases in-app OTA APK updater modeled after GlassCode's trusted release pipeline:
 * - Queries https://api.github.com/repos/lingmulongtai/VZone/releases/latest
 * - Validates semver, rejects drafts/prereleases, strictly enforces trusted GitHub release URLs
 * - Streams APK with live progress, verifies exact byte length + SHA-256 digest when published
 * - Launches Android's native PackageInstaller via FileProvider (prompting Unknown App Sources once)
 */
object GitHubApkUpdater {

    const val REPOSITORY = "lingmulongtai/VZone"
    const val RELEASES_PAGE_URL = "https://github.com/$REPOSITORY/releases/latest"
    const val REPO_API_URL = "https://api.github.com/repos/$REPOSITORY"
    const val LATEST_RELEASE_API_URL = "$REPO_API_URL/releases/latest"
    private const val TRUSTED_RELEASE_PATH_PREFIX = "/$REPOSITORY/releases/"
    private const val TRUSTED_API_ASSET_PATH_PREFIX = "/repos/$REPOSITORY/releases/assets/"
    private const val MAX_APK_BYTES = 250L * 1024L * 1024L
    private const val PREFS_NAME = "vzone_updater_auth"
    private const val KEY_GITHUB_PAT = "github_pat_token"
    private val TRUSTED_CDN_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    private val STABLE_VERSION_REGEX = Regex("""^v?(\d+(?:\.\d+){1,3})$""")
    private val SHA256_HEX_REGEX = Regex("""^[0-9a-f]{64}$""")
    private val DIGITS_ONLY_REGEX = Regex("""^\d+$""")

    fun sanitizeToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.filter { ch -> ch.code in 0x21..0x7E }
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun loadAuthToken(context: Context): String? {
        return sanitizeToken(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_GITHUB_PAT, null)
        )
    }

    fun saveAuthToken(context: Context, token: String?) {
        val clean = sanitizeToken(token)
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (clean == null) editor.remove(KEY_GITHUB_PAT) else editor.putString(KEY_GITHUB_PAT, clean)
        editor.apply()
    }

    fun maskToken(token: String?): String {
        val clean = sanitizeToken(token) ?: return ""
        return if (clean.length <= 6) "••••" else "••••${clean.takeLast(4)}"
    }

    data class ApkArtifact(
        val version: String,
        val assetName: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val sha256: String?,
        val apiAssetUrl: String? = null
    )

    data class AvailableUpdate(
        val version: String,
        val tagName: String,
        val releaseNotes: String,
        val releasePageUrl: String,
        val artifact: ApkArtifact?
    )

    sealed class CheckResult {
        data class Available(val update: AvailableUpdate) : CheckResult()
        data object UpToDate : CheckResult()
        data class NeedsAuth(val message: String) : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    sealed class InstallOutcome {
        data object Launched : InstallOutcome()
        data class NeedsPermission(val apkFile: File) : InstallOutcome()
        data class Error(val message: String) : InstallOutcome()
    }

    fun stableVersionParts(version: String): List<Int>? {
        val match = STABLE_VERSION_REGEX.matchEntire(version.trim()) ?: return null
        val parts = match.groupValues[1].split(".").map { it.toIntOrNull() ?: return null }
        return if (parts.all { it >= 0 }) parts else null
    }

    fun isNewerStableVersion(candidate: String, current: String): Boolean {
        val cand = stableVersionParts(candidate) ?: return false
        val curr = stableVersionParts(current) ?: return false
        val count = maxOf(cand.size, curr.size)
        for (i in 0 until count) {
            val a = cand.getOrElse(i) { 0 }
            val b = curr.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    fun isTrustedReleaseUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val uri = URI(rawUrl)
            val rawPath = uri.rawPath ?: return false
            uri.scheme == "https" &&
                uri.host.equals("github.com", ignoreCase = true) &&
                (uri.port == -1 || uri.port == 443) &&
                uri.rawUserInfo == null &&
                '%' !in rawPath &&
                uri.normalize().rawPath == rawPath &&
                rawPath.startsWith(TRUSTED_RELEASE_PATH_PREFIX)
        } catch (_: Exception) {
            false
        }
    }

    fun isTrustedApkDownloadUrl(rawUrl: String, tagName: String, assetName: String): Boolean {
        if (!isTrustedReleaseUrl(rawUrl)) return false
        return try {
            val uri = URI(rawUrl)
            val rawPath = uri.rawPath ?: return false
            uri.rawQuery == null &&
                uri.rawFragment == null &&
                '%' !in rawPath &&
                uri.normalize().rawPath == rawPath &&
                rawPath == "${TRUSTED_RELEASE_PATH_PREFIX}download/$tagName/$assetName"
        } catch (_: Exception) {
            false
        }
    }

    fun isTrustedApiAssetUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val uri = URI(rawUrl)
            val rawPath = uri.rawPath ?: return false
            if ('%' in rawPath || uri.normalize().rawPath != rawPath) return false
            if (!rawPath.startsWith(TRUSTED_API_ASSET_PATH_PREFIX)) return false
            val assetId = rawPath.removePrefix(TRUSTED_API_ASSET_PATH_PREFIX)
            uri.scheme == "https" &&
                uri.host.equals("api.github.com", ignoreCase = true) &&
                (uri.port == -1 || uri.port == 443) &&
                uri.rawUserInfo == null &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                DIGITS_ONLY_REGEX.matches(assetId)
        } catch (_: Exception) {
            false
        }
    }

    fun shouldAttachAuthHeader(rawUrl: String): Boolean {
        return try {
            val uri = URI(rawUrl)
            uri.scheme == "https" &&
                uri.host.equals("api.github.com", ignoreCase = true) &&
                (uri.port == -1 || uri.port == 443) &&
                uri.rawUserInfo == null
        } catch (_: Exception) {
            false
        }
    }

    fun parseSha256Digest(digest: String?): String? {
        if (digest == null || !digest.startsWith("sha256:")) return null
        val hex = digest.removePrefix("sha256:").lowercase()
        return if (SHA256_HEX_REGEX.matches(hex)) hex else null
    }

    fun parseReleaseJson(rawJson: String, currentVersion: String): CheckResult {
        return try {
            val obj = JSONObject(rawJson)
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) {
                return CheckResult.UpToDate
            }
            val tagName = obj.optString("tag_name", "").trim()
            if (stableVersionParts(tagName) == null) {
                return CheckResult.UpToDate
            }
            if (!isNewerStableVersion(tagName, currentVersion)) {
                return CheckResult.UpToDate
            }

            val version = tagName.removePrefix("v").removePrefix("V")
            val htmlUrl = obj.optString("html_url", "").takeIf { isTrustedReleaseUrl(it) } ?: RELEASES_PAGE_URL
            val notes = obj.optString("body", "").trim().take(600)

            val preferredNames = listOf(
                "VZone-v$version.apk",
                "VZone-Android-v$version.apk",
                "app-release.apk",
                "app-debug.apk"
            )
            val assets = obj.optJSONArray("assets")
            var selected: ApkArtifact? = null

            if (assets != null) {
                outer@ for (preferred in preferredNames) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val url = a.optString("browser_download_url", "")
                        val apiUrl = a.optString("url", "").takeIf { isTrustedApiAssetUrl(it) }
                        val size = a.optLong("size", 0L)
                        if (name == preferred && size in 1..MAX_APK_BYTES && isTrustedApkDownloadUrl(url, tagName, name)) {
                            selected = ApkArtifact(
                                version = version,
                                assetName = name,
                                downloadUrl = url,
                                sizeBytes = size,
                                sha256 = parseSha256Digest(a.optString("digest", "").ifBlank { null }),
                                apiAssetUrl = apiUrl
                            )
                            break@outer
                        }
                    }
                }
            }

            CheckResult.Available(
                AvailableUpdate(
                    version = version,
                    tagName = tagName,
                    releaseNotes = notes,
                    releasePageUrl = htmlUrl,
                    artifact = selected
                )
            )
        } catch (e: Exception) {
            CheckResult.Error(e.message ?: "リリース情報の解析に失敗しました")
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String,
        authToken: String? = null
    ): CheckResult = withContext(Dispatchers.IO) {
        val cleanToken = sanitizeToken(authToken)
        try {
            val conn = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "VZone-Android/$currentVersion")
                if (cleanToken != null && shouldAttachAuthHeader(LATEST_RELEASE_API_URL)) {
                    setRequestProperty("Authorization", "Bearer $cleanToken")
                }
            }
            try {
                val code = conn.responseCode
                if (code == 401) {
                    return@withContext CheckResult.NeedsAuth("GitHub トークンが無効または期限切れです。再設定してください。")
                }
                if (code == 403) {
                    return@withContext CheckResult.NeedsAuth("権限不足 (403): Contents (Read-only) 権限のあるトークンを設定してください。")
                }
                if (code == 404) {
                    if (cleanToken == null) {
                        return@withContext CheckResult.NeedsAuth(
                            "Private リポジトリのため、GitHub トークン（Contents: Read）を設定するとアプリ内更新できます。"
                        )
                    }
                    // Distinguish "repo accessible, no published release yet" from "PAT lacks repo/Contents access"
                    return@withContext if (canAccessRepositoryWithToken(currentVersion, cleanToken)) {
                        CheckResult.UpToDate
                    } else {
                        CheckResult.NeedsAuth(
                            "トークンに $REPOSITORY の Contents (Read-only) 権限がありません。対象リポジトリ権限を確認してください。"
                        )
                    }
                }
                if (code !in 200..299) {
                    return@withContext CheckResult.Error("GitHub API 応答エラー ($code)")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseReleaseJson(body, currentVersion)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            CheckResult.Error("更新確認に接続できませんでした")
        }
    }

    private fun canAccessRepositoryWithToken(currentVersion: String, cleanToken: String): Boolean {
        return try {
            val probe = (URL(REPO_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "VZone-Android/$currentVersion")
                if (shouldAttachAuthHeader(REPO_API_URL)) {
                    setRequestProperty("Authorization", "Bearer $cleanToken")
                }
            }
            try {
                probe.responseCode in 200..299
            } finally {
                probe.disconnect()
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        update: AvailableUpdate,
        authToken: String? = null,
        onProgress: (fraction: Float, downloadedMb: Float, totalMb: Float) -> Unit
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val artifact = update.artifact
            ?: return@withContext InstallOutcome.Error("このリリースに APK アセットが添付されていません")
        val cleanToken = sanitizeToken(authToken)
        val useApiAsset = cleanToken != null && isTrustedApiAssetUrl(artifact.apiAssetUrl)
        val initialUrl = if (useApiAsset) {
            artifact.apiAssetUrl!!
        } else {
            if (!isTrustedApkDownloadUrl(artifact.downloadUrl, update.tagName, artifact.assetName)) {
                return@withContext InstallOutcome.Error("信頼できないダウンロード URL のため中止しました")
            }
            artifact.downloadUrl
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs before downloading
        updatesDir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }

        val safeName = artifact.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val targetFile = File(updatesDir, safeName)

        try {
            val conn = openFollowingGitHubRedirects(initialUrl, artifact.version, if (useApiAsset) cleanToken else null)
            try {
                if (conn.responseCode !in 200..299) {
                    return@withContext InstallOutcome.Error("APK ダウンロード失敗 (${conn.responseCode})")
                }
                val expectedBytes = if (artifact.sizeBytes > 0) artifact.sizeBytes else conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                var totalRead = 0L
                var lastEmitTimeMs = 0L
                val buf = ByteArray(16 * 1024)

                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(targetFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            totalRead += n
                            if (totalRead > 250L * 1024L * 1024L) {
                                throw IllegalStateException("APK サイズ上限を超過しました")
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTimeMs >= 80L || totalRead == expectedBytes) {
                                lastEmitTimeMs = now
                                val frac = if (expectedBytes > 0) (totalRead.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                val dlMb = totalRead / (1024f * 1024f)
                                val totMb = expectedBytes.coerceAtLeast(1L) / (1024f * 1024f)
                                withContext(Dispatchers.Main) {
                                    onProgress(frac, dlMb, totMb)
                                }
                            }
                        }
                    }
                }

                if (totalRead <= 0L || (artifact.sizeBytes > 0L && totalRead != artifact.sizeBytes)) {
                    targetFile.delete()
                    return@withContext InstallOutcome.Error("APK ファイルサイズが一致しません")
                }

                if (artifact.sha256 != null) {
                    val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHex.equals(artifact.sha256, ignoreCase = true)) {
                        targetFile.delete()
                        return@withContext InstallOutcome.Error("APK の SHA-256 ハッシュ検証に失敗しました")
                    }
                }
            } finally {
                conn.disconnect()
            }

            withContext(Dispatchers.Main) {
                launchApkInstaller(context, targetFile)
            }
        } catch (e: Exception) {
            targetFile.delete()
            InstallOutcome.Error(e.message ?: "ダウンロード中にエラーが発生しました")
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): InstallOutcome {
        return try {
            if (!apkFile.isFile || !apkFile.name.endsWith(".apk", ignoreCase = true)) {
                return InstallOutcome.Error("ダウンロード済み APK が見つかりません")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
                return InstallOutcome.NeedsPermission(apkFile)
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallOutcome.Launched
        } catch (e: Exception) {
            InstallOutcome.Error(e.message ?: "インストーラの起動に失敗しました")
        }
    }

    fun isTrustedRedirectUri(raw: String): Boolean {
        return try {
            val uri = URI(raw)
            val host = uri.host?.lowercase() ?: return false
            val rawPath = uri.rawPath ?: return false
            if (uri.scheme != "https" || uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)) {
                return false
            }
            if (host !in TRUSTED_CDN_HOSTS) return false
            if (host == "github.com") {
                return '%' !in rawPath &&
                    uri.normalize().rawPath == rawPath &&
                    rawPath.startsWith(TRUSTED_RELEASE_PATH_PREFIX)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun openFollowingGitHubRedirects(
        initialUrl: String,
        version: String,
        authToken: String? = null
    ): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(5) {
            val sendAuth = !authToken.isNullOrBlank() && shouldAttachAuthHeader(currentUrl)
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "VZone-Android/$version")
                if (sendAuth) {
                    setRequestProperty("Authorization", "Bearer $authToken")
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank() || !isTrustedRedirectUri(loc)) {
                    throw IllegalStateException("許可されていないリダイレクト先です")
                }
                currentUrl = loc
            } else {
                return conn
            }
        }
        throw IllegalStateException("リダイレクト回数が上限を超えました")
    }
}
