package com.mgss.haunteddorm

import com.mgss.haunteddorm.update.AppUpdater
import com.mgss.haunteddorm.update.AppVersionComparator
import com.mgss.haunteddorm.update.ReleaseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUpdaterTest {

    @Test
    fun versionComparatorHandlesSemverAndPrefixes() {
        assertTrue(AppVersionComparator.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(AppVersionComparator.isNewerVersion("1.1.0", "v1.0.9"))
        assertTrue(AppVersionComparator.isNewerVersion("2.0", "1.9.9"))
        assertTrue(AppVersionComparator.isNewerVersion("1.2.1", "1.2"))

        assertFalse(AppVersionComparator.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(AppVersionComparator.isNewerVersion("1.0", "1.0.0"))
        assertFalse(AppVersionComparator.isNewerVersion("0.9.9", "1.0.0"))
        assertFalse(AppVersionComparator.isNewerVersion("", "1.0.0"))
    }

    @Test
    fun versionComparatorHandlesPreReleases() {
        assertTrue(AppVersionComparator.isNewerVersion("1.0.0", "1.0.0-beta.1"))
        assertFalse(AppVersionComparator.isNewerVersion("1.0.0-beta.1", "1.0.0"))
        assertTrue(AppVersionComparator.isNewerVersion("1.0.1-rc.1", "1.0.0"))
        assertTrue(AppVersionComparator.isNewerVersion("1.0.0-rc.1", "1.0.0-beta.2"))
        assertTrue(AppVersionComparator.isNewerVersion("1.0.1", "1.0.1-debug"))
        assertFalse(AppVersionComparator.isNewerVersion("1.0.0", "1.0.1-debug"))
    }

    @Test
    fun releaseParserSelectsApkAssetOverChecksums() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "name": "v1.2.0 优化版",
              "body": "- 新增策略\n- 修复已知问题",
              "html_url": "https://github.com/peterxiemin/game-mgss/releases/tag/v1.2.0",
              "draft": false,
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/peterxiemin/game-mgss/releases/download/v1.2.0/SHA256SUMS.txt"
                },
                {
                  "name": "haunted-dorm-v1.2.0.apk",
                  "size": 18432000,
                  "browser_download_url": "https://github.com/peterxiemin/game-mgss/releases/download/v1.2.0/haunted-dorm-v1.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val info = ReleaseParser.parseLatestReleaseJson(json)
        assertNotNull(info)
        requireNotNull(info)
        assertEquals("v1.2.0", info.tagName)
        assertEquals("1.2.0", info.versionName)
        assertEquals("v1.2.0 优化版", info.releaseName)
        assertEquals("haunted-dorm-v1.2.0.apk", info.apkFileName)
        assertEquals(18432000L, info.apkSizeBytes)
        assertEquals(
            "https://github.com/peterxiemin/game-mgss/releases/download/v1.2.0/haunted-dorm-v1.2.0.apk",
            info.apkDownloadUrl
        )
        assertEquals(
            "https://github.com/peterxiemin/game-mgss/releases/download/v1.2.0/SHA256SUMS.txt",
            info.sha256AssetUrl
        )
    }

    @Test
    fun updaterEnforcesHttpsAndVerifiesSha256() {
        val httpsUrl = AppUpdater.requireHttpsUrl("https://github.com/peterxiemin/game-mgss/releases/latest")
        assertEquals("https", httpsUrl.protocol)

        val rejectedHttp = runCatching {
            AppUpdater.requireHttpsUrl("http://example.com/update.apk")
        }
        assertTrue(rejectedHttp.isFailure)

        val rejectedFile = runCatching {
            AppUpdater.requireHttpsUrl("file:///sdcard/update.apk")
        }
        assertTrue(rejectedFile.isFailure)

        val tmp = File.createTempFile("mgss-sha-test", ".bin")
        try {
            tmp.writeText("haunted-dorm-apk-bytes")
            val digest = AppUpdater.computeSha256Hex(tmp)
            assertEquals(64, digest.length)
            val sums = """
                $digest  haunted-dorm-v1.2.0.apk
                0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef  other-file.txt
            """.trimIndent()
            assertEquals(digest, AppUpdater.parseExpectedSha256(sums, "haunted-dorm-v1.2.0.apk"))
            assertNull(AppUpdater.parseExpectedSha256("not a valid checksum line", "haunted-dorm-v1.2.0.apk"))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun releaseParserHandlesMissingApkDraftAndInvalidJson() {
        val noApkJson = """
            {
              "tag_name": "v1.0.1",
              "name": "Source only",
              "body": "",
              "html_url": "https://github.com/peterxiemin/game-mgss/releases/tag/v1.0.1",
              "draft": false,
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 64,
                  "browser_download_url": "https://example.com/notes.txt"
                }
              ]
            }
        """.trimIndent()
        val parsed = ReleaseParser.parseLatestReleaseJson(noApkJson)
        assertNotNull(parsed)
        assertNull(parsed!!.apkDownloadUrl)

        val draftJson = """
            {
              "tag_name": "v1.0.2",
              "draft": true,
              "assets": []
            }
        """.trimIndent()
        assertNull(ReleaseParser.parseLatestReleaseJson(draftJson))
        assertNull(ReleaseParser.parseLatestReleaseJson("{invalid"))
    }
}
