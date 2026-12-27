package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    // ==================== UpdateVersionParser.compareSemver ====================

    @Test
    fun compareSemverOrdersNumericSegmentsWithoutStringLexicography() {
        assertTrue("v3.10.0 应大于 3.2.0", UpdateVersionParser.compareSemver("v3.10.0", "3.2.0") > 0)
        assertTrue("3.2.0 应大于 3.1.0", UpdateVersionParser.compareSemver("3.2.0", "3.1.0") > 0)
        assertEquals(0, UpdateVersionParser.compareSemver("v3.1.0", "3.1.0"))
        assertTrue("3.0.9 应小于 3.1.0", UpdateVersionParser.compareSemver("3.0.9", "3.1.0") < 0)
    }

    @Test
    fun compareSemverIgnoresVPrefixAndPreReleaseOrBuildSuffix() {
        assertEquals(0, UpdateVersionParser.compareSemver("V3.2.0", "3.2.0"))
        assertEquals(0, UpdateVersionParser.compareSemver("v3.2.0-beta.1", "3.2.0"))
        assertEquals(0, UpdateVersionParser.compareSemver("3.2.0+20261227", "3.2.0"))
        assertTrue(UpdateVersionParser.compareSemver("v3.2.1-rc1", "3.2.0") > 0)
        assertTrue(UpdateVersionParser.compareSemver("3.2.0", "v3.2.0-beta") == 0)
    }

    @Test
    fun compareSemverHandlesMissingSegmentsAndMalformedInputSafely() {
        assertEquals(0, UpdateVersionParser.compareSemver("3.2", "3.2.0"))
        assertTrue(UpdateVersionParser.compareSemver("3.2.0.1", "3.2.0") > 0)
        assertEquals(0, UpdateVersionParser.compareSemver("", ""))
        assertEquals(0, UpdateVersionParser.compareSemver("abc", "v"))
        assertEquals(0, UpdateVersionParser.compareSemver("3.x.0", "3.0.0"))
        assertTrue(UpdateVersionParser.compareSemver("3.2.0", "not-a-version") > 0)
        assertTrue(UpdateVersionParser.compareSemver("  v3.2.0  ".trim(), "3.1.0") > 0)
    }

    // ==================== UpdateVersionParser.parseDlManifest ====================

    @Test
    fun parseDlManifestExtractsVersionChangelogAndUrls() {
        val json = """
            {
              "versionName": "3.2.0",
              "changelog": "新增设置中心与双源检查更新\n开启 R8 压缩",
              "apkUrl": "https://dl.ncxiaofeng.top/queming-3.2.0.apk",
              "releasePageUrl": "https://ncxiaofeng.top/queming/release"
            }
        """.trimIndent()

        val info = UpdateVersionParser.parseDlManifest(json)
        assertEquals("3.2.0", info?.versionName)
        assertEquals("新增设置中心与双源检查更新\n开启 R8 压缩", info?.changelog)
        assertEquals("https://dl.ncxiaofeng.top/queming-3.2.0.apk", info?.downloadUrl)
        assertEquals("https://ncxiaofeng.top/queming/release", info?.releasePageUrl)
        assertEquals("国内高速源", info?.sourceLabel)
    }

    @Test
    fun parseDlManifestUnescapesJsonAndFallsBackToReleasePage() {
        val json = """{"versionName":"v3.2.1","changelog":"修复 \"兼容性\" 问题\u0021","releasePageUrl":"https://ncxiaofeng.top"}"""
        val info = UpdateVersionParser.parseDlManifest(json)
        assertEquals("v3.2.1", info?.versionName)
        assertEquals("修复 \"兼容性\" 问题!", info?.changelog)
        assertEquals("https://ncxiaofeng.top", info?.downloadUrl)
        assertEquals("https://ncxiaofeng.top", info?.releasePageUrl)
    }

    @Test
    fun parseDlManifestReturnsNullForEmptyOrCorruptedJson() {
        assertNull(UpdateVersionParser.parseDlManifest(""))
        assertNull(UpdateVersionParser.parseDlManifest("   "))
        assertNull(UpdateVersionParser.parseDlManifest("{"))
        assertNull(UpdateVersionParser.parseDlManifest("not json at all"))
        assertNull(UpdateVersionParser.parseDlManifest("{}"))
        assertNull(UpdateVersionParser.parseDlManifest("""{"versionName": "3.2.0"""))
        assertNull(UpdateVersionParser.parseDlManifest("""{"versionName": 3.2.0}"""))
    }

    // ==================== UpdateVersionParser.parseGitHubRelease ====================

    @Test
    fun parseGitHubReleasePrefersApkAssetBrowserDownloadUrl() {
        val json = """
            {
              "tag_name": "v3.2.0",
              "body": "Release 3.2.0\r\n- 设置中心\r\n- R8",
              "html_url": "https://github.com/ncxiaofeng/queming/releases/tag/v3.2.0",
              "assets": [
                {"name": "checksums.txt", "browser_download_url": "https://example.com/checksums.txt"},
                {"name": "queming-v3.2.0.apk", "browser_download_url": "https://github.com/ncxiaofeng/queming/releases/download/v3.2.0/queming-v3.2.0.apk"}
              ]
            }
        """.trimIndent()

        val info = UpdateVersionParser.parseGitHubRelease(json)
        assertEquals("v3.2.0", info?.versionName)
        assertEquals("Release 3.2.0\r\n- 设置中心\r\n- R8", info?.changelog)
        assertEquals(
            "https://github.com/ncxiaofeng/queming/releases/download/v3.2.0/queming-v3.2.0.apk",
            info?.downloadUrl
        )
        assertEquals("https://github.com/ncxiaofeng/queming/releases/tag/v3.2.0", info?.releasePageUrl)
        assertEquals("GitHub Releases", info?.sourceLabel)
    }

    @Test
    fun parseGitHubReleaseFallsBackToHtmlUrlWhenNoApkAsset() {
        val json = """
            {
              "tag_name": "3.1.5",
              "body": null,
              "html_url": "https://github.com/ncxiaofeng/queming/releases/tag/3.1.5",
              "assets": []
            }
        """.trimIndent()

        val info = UpdateVersionParser.parseGitHubRelease(json)
        assertEquals("3.1.5", info?.versionName)
        assertEquals("", info?.changelog)
        assertEquals("https://github.com/ncxiaofeng/queming/releases/tag/3.1.5", info?.downloadUrl)
        assertEquals("GitHub Releases", info?.sourceLabel)
    }

    @Test
    fun parseGitHubReleaseReturnsNullForEmptyOrCorruptedJson() {
        assertNull(UpdateVersionParser.parseGitHubRelease(""))
        assertNull(UpdateVersionParser.parseGitHubRelease("["))
        assertNull(UpdateVersionParser.parseGitHubRelease("{\"message\": \"Not Found\"}"))
        assertNull(UpdateVersionParser.parseGitHubRelease("""{"tag_name": "v3.2.0"""))
        assertNull(UpdateVersionParser.parseGitHubRelease("""{"tag_name": 320}"""))
    }
}
