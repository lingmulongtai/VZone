package com.vzone.pachinko.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubApkUpdaterTest {

    @Test
    fun versionComparisonHandlesSemverAndVPrefix() {
        assertTrue(GitHubApkUpdater.isNewerStableVersion("v0.2.0", "0.1.0"))
        assertTrue(GitHubApkUpdater.isNewerStableVersion("1.0.0", "0.9.9"))
        assertFalse(GitHubApkUpdater.isNewerStableVersion("v0.1.0", "0.1.0"))
        assertFalse(GitHubApkUpdater.isNewerStableVersion("0.0.9", "0.1.0"))
        assertFalse(GitHubApkUpdater.isNewerStableVersion("v0.2.0-beta.1", "0.1.0"))
    }

    @Test
    fun trustedUrlChecksRejectSpoofedOrInsecureUrls() {
        assertTrue(
            GitHubApkUpdater.isTrustedApkDownloadUrl(
                "https://github.com/lingmulongtai/VZone/releases/download/v0.2.0/VZone-v0.2.0.apk",
                "v0.2.0",
                "VZone-v0.2.0.apk"
            )
        )
        assertFalse(
            GitHubApkUpdater.isTrustedApkDownloadUrl(
                "http://github.com/lingmulongtai/VZone/releases/download/v0.2.0/VZone-v0.2.0.apk",
                "v0.2.0",
                "VZone-v0.2.0.apk"
            )
        )
        assertFalse(
            GitHubApkUpdater.isTrustedApkDownloadUrl(
                "https://evil.example.com/lingmulongtai/VZone/releases/download/v0.2.0/VZone-v0.2.0.apk",
                "v0.2.0",
                "VZone-v0.2.0.apk"
            )
        )
        assertFalse(
            GitHubApkUpdater.isTrustedApkDownloadUrl(
                "https://github.com/lingmulongtai/VZone/releases/download/v0.2.0/VZone-v0.2.0.apk?foo=bar",
                "v0.2.0",
                "VZone-v0.2.0.apk"
            )
        )
    }

    @Test
    fun parseReleaseJsonSelectsPreferredApkAndSha256() {
        val sha = "a".repeat(64)
        val payload = """
            {
              "tag_name": "v0.2.0",
              "html_url": "https://github.com/lingmulongtai/VZone/releases/tag/v0.2.0",
              "draft": false,
              "prerelease": false,
              "body": "3-hole Kruun + Nail Lab",
              "assets": [
                {
                  "name": "VZone-v0.2.0.apk",
                  "browser_download_url": "https://github.com/lingmulongtai/VZone/releases/download/v0.2.0/VZone-v0.2.0.apk",
                  "size": 12345678,
                  "digest": "sha256:$sha"
                }
              ]
            }
        """.trimIndent()

        val result = GitHubApkUpdater.parseReleaseJson(payload, "0.1.0")
        assertTrue(result is GitHubApkUpdater.CheckResult.Available)
        val available = (result as GitHubApkUpdater.CheckResult.Available).update
        assertEquals("0.2.0", available.version)
        val artifact = available.artifact
        assertNotNull(artifact)
        assertEquals("VZone-v0.2.0.apk", artifact!!.assetName)
        assertEquals(sha, artifact.sha256)
    }

    @Test
    fun privateRepoApiAssetValidationAndAuthHeaderScopingAreStrict() {
        val validApiUrl = "https://api.github.com/repos/lingmulongtai/VZone/releases/assets/987654321"
        assertTrue(GitHubApkUpdater.isTrustedApiAssetUrl(validApiUrl))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("http://api.github.com/repos/lingmulongtai/VZone/releases/assets/987654321"))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("https://api.github.com/repos/other/VZone/releases/assets/987654321"))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("https://api.github.com/repos/lingmulongtai/VZone/releases/assets/abc"))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("$validApiUrl?token=leak"))

        // Auth header MUST attach ONLY to api.github.com and NEVER to CDN redirect hosts!
        assertTrue(GitHubApkUpdater.shouldAttachAuthHeader(validApiUrl))
        assertFalse(GitHubApkUpdater.shouldAttachAuthHeader("https://objects.githubusercontent.com/signed-apk"))
        assertFalse(GitHubApkUpdater.shouldAttachAuthHeader("https://release-assets.githubusercontent.com/signed-apk"))
        assertFalse(GitHubApkUpdater.shouldAttachAuthHeader("https://github.com/lingmulongtai/VZone/releases/download/v1.6.0/VZone-v1.6.0.apk"))
        assertFalse(GitHubApkUpdater.shouldAttachAuthHeader("http://api.github.com/repos/lingmulongtai/VZone/releases/latest"))

        // Token masking & control-char sanitization never expose secrets or allow header injection
        assertEquals("", GitHubApkUpdater.maskToken(null))
        assertEquals("••••", GitHubApkUpdater.maskToken("123456"))
        assertEquals("••••9z8y", GitHubApkUpdater.maskToken("github_pat_dummyvalue9z8y"))
        assertEquals("github_pat_clean123", GitHubApkUpdater.sanitizeToken("  github_pat_\r\nclean\t123  "))
        assertNull(GitHubApkUpdater.sanitizeToken(" \r\n\t "))

        // Path traversal (..) & encoded slash (%2F) bypass attempts MUST be rejected!
        assertFalse(GitHubApkUpdater.isTrustedReleaseUrl("https://github.com/lingmulongtai/VZone/releases/../../evil/repo/releases/tag/v1"))
        assertFalse(GitHubApkUpdater.isTrustedApkDownloadUrl("https://github.com/lingmulongtai/VZone/releases/download%2Fv1.6.0%2FVZone-v1.6.0.apk", "v1.6.0", "VZone-v1.6.0.apk"))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("https://api.github.com/repos/lingmulongtai/VZone/releases/assets%2F987654321"))
        assertFalse(GitHubApkUpdater.isTrustedApiAssetUrl("https://api.github.com/repos/lingmulongtai/VZone/releases/assets/../assets/987654321"))
        assertTrue(GitHubApkUpdater.isTrustedRedirectUri("https://objects.githubusercontent.com/signed-apk?sig=ok"))
        assertTrue(GitHubApkUpdater.isTrustedRedirectUri("https://github.com/lingmulongtai/VZone/releases/download/v1.6.1/VZone-v1.6.1.apk"))
        assertFalse(GitHubApkUpdater.isTrustedRedirectUri("https://github.com/other/repo/releases/download/v1.0.0/evil.apk"))
        assertFalse(GitHubApkUpdater.isTrustedRedirectUri("https://github.com/lingmulongtai/VZone/releases/../../other/repo/evil.apk"))

        val payload = """
            {
              "tag_name": "v1.6.0",
              "html_url": "https://github.com/lingmulongtai/VZone/releases/tag/v1.6.0",
              "draft": false,
              "prerelease": false,
              "body": "Private repo OTA release",
              "assets": [
                {
                  "name": "VZone-v1.6.0.apk",
                  "url": "$validApiUrl",
                  "browser_download_url": "https://github.com/lingmulongtai/VZone/releases/download/v1.6.0/VZone-v1.6.0.apk",
                  "size": 24567890
                }
              ]
            }
        """.trimIndent()
        val parsed = GitHubApkUpdater.parseReleaseJson(payload, "1.5.0")
        assertTrue(parsed is GitHubApkUpdater.CheckResult.Available)
        val art = (parsed as GitHubApkUpdater.CheckResult.Available).update.artifact!!
        assertEquals(validApiUrl, art.apiAssetUrl)
    }

    @Test
    fun parseReleaseJsonIgnoresDraftsAndSameVersion() {
        val draftJson = """{"tag_name":"v0.2.0","draft":true,"prerelease":false,"assets":[]}"""
        assertTrue(GitHubApkUpdater.parseReleaseJson(draftJson, "0.1.0") is GitHubApkUpdater.CheckResult.UpToDate)

        val sameJson = """{"tag_name":"v0.1.0","draft":false,"prerelease":false,"assets":[]}"""
        assertTrue(GitHubApkUpdater.parseReleaseJson(sameJson, "0.1.0") is GitHubApkUpdater.CheckResult.UpToDate)
        assertNull(GitHubApkUpdater.parseSha256Digest("md5:1234"))
    }

    @Test
    fun updateSheetProgressAndSizeFormattingNeverThrowOnPercentLiteral() {
        assertEquals(
            "v2.0.2 ダウンロード中... 0% (0.0 / 72.3 MB)",
            com.vzone.pachinko.ui.formatDownloadProgress("2.0.2", 0f, 0f, 72.33f)
        )
        assertEquals(
            "v2.0.2 ダウンロード中... 64% (46.3 / 72.3 MB)",
            com.vzone.pachinko.ui.formatDownloadProgress("2.0.2", 0.64f, 46.3f, 72.33f)
        )
        assertEquals(
            "v2.0.2 ダウンロード中... 100% (72.3 / 72.3 MB)",
            com.vzone.pachinko.ui.formatDownloadProgress("2.0.2", 1.2f, 72.33f, 72.33f)
        )
        assertEquals(
            "72.3 MB · SHA-256 検証あり",
            com.vzone.pachinko.ui.formatApkSizeInfo(75_841_258L, hasSha256 = true)
        )
    }
}
