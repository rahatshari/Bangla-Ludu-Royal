package com.ludu.game.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkDownloadManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `isValidApkFile accepts valid ZIP-APK header above minimum size and rejects HTML or truncated files`() {
        val validApk = tempFolder.newFile("valid.apk")
        val payload = ByteArray(120_000)
        payload[0] = 0x50 // 'P'
        payload[1] = 0x4B // 'K'
        payload[2] = 0x03
        payload[3] = 0x04
        validApk.writeBytes(payload)
        assertTrue(ApkDownloadManager.isValidApkFile(validApk))

        val htmlErrorPage = tempFolder.newFile("error.apk")
        val htmlBytes = "<!DOCTYPE html><html>Not Found</html>".repeat(4000).toByteArray()
        htmlErrorPage.writeBytes(htmlBytes)
        assertFalse(ApkDownloadManager.isValidApkFile(htmlErrorPage))

        val truncatedApk = tempFolder.newFile("truncated.apk")
        truncatedApk.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00))
        assertFalse(ApkDownloadManager.isValidApkFile(truncatedApk))
    }

    @Test
    fun `parseVersionManifest parses valid HTTPS manifest and rejects insecure or malformed JSON`() {
        val json = """
            {
              "versionCode": 4,
              "versionName": "2.4.0",
              "apkUrl": "https://github.com/rahatshari/Bangla-Ludu-Royal/releases/latest/download/Bangla-Ludu-Royal.apk",
              "notesBn": "স্টেবল রিলিজ"
            }
        """.trimIndent()
        val parsed = ApkDownloadManager.parseVersionManifest(json)
        assertNotNull(parsed)
        assertEquals(4, parsed?.versionCode)
        assertEquals("2.4.0", parsed?.versionName)

        val insecureHttp = """{"versionCode": 5, "versionName": "2.5.0", "apkUrl": "http://example.com/a.apk"}"""
        assertNull(ApkDownloadManager.parseVersionManifest(insecureHttp))
        assertNull(ApkDownloadManager.parseVersionManifest("not-json"))
    }

    @Test
    fun `parseGitHubReleaseJson extracts tag version and Release APK asset URL and compares semantic versions`() {
        val ghReleaseJson = """
            {
              "tag_name": "v2.5.0",
              "draft": false,
              "prerelease": false,
              "body": "নতুন আপডেট নোট",
              "assets": [
                {
                  "name": "ludu-royal-debug.apk",
                  "browser_download_url": "https://github.com/rahatshari/Bangla-Ludu-Royal/releases/download/v2.5.0/ludu-royal-debug.apk"
                },
                {
                  "name": "Bangla-Ludu-Royal.apk",
                  "browser_download_url": "https://github.com/rahatshari/Bangla-Ludu-Royal/releases/download/v2.5.0/Bangla-Ludu-Royal.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = ApkDownloadManager.parseGitHubReleaseJson(ghReleaseJson)
        assertNotNull(parsed)
        assertEquals("2.5.0", parsed?.versionName)
        assertEquals(
            "https://github.com/rahatshari/Bangla-Ludu-Royal/releases/download/v2.5.0/Bangla-Ludu-Royal.apk",
            parsed?.apkUrl,
        )
        assertTrue(ApkDownloadManager.isNewerVersion(parsed, installedCode = 4, installedName = "2.4.0"))
        assertFalse(ApkDownloadManager.isNewerVersion(parsed, installedCode = 5, installedName = "2.5.0"))
        assertFalse(ApkDownloadManager.isNewerVersion(parsed, installedCode = 6, installedName = "2.6.0"))
    }
}
