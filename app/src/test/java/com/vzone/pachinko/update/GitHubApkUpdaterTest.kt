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
    fun parseReleaseJsonIgnoresDraftsAndSameVersion() {
        val draftJson = """{"tag_name":"v0.2.0","draft":true,"prerelease":false,"assets":[]}"""
        assertTrue(GitHubApkUpdater.parseReleaseJson(draftJson, "0.1.0") is GitHubApkUpdater.CheckResult.UpToDate)

        val sameJson = """{"tag_name":"v0.1.0","draft":false,"prerelease":false,"assets":[]}"""
        assertTrue(GitHubApkUpdater.parseReleaseJson(sameJson, "0.1.0") is GitHubApkUpdater.CheckResult.UpToDate)
        assertNull(GitHubApkUpdater.parseSha256Digest("md5:1234"))
    }
}
