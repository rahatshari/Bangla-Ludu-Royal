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
              "versionCode": 3,
              "versionName": "2.3.0",
              "apkUrl": "https://github.com/rahatshari/Bangla-Ludu-Royal/raw/main/dist/ludu-royal-debug.apk",
              "notesBn": "স্টেবল রিলিজ"
            }
        """.trimIndent()
        val parsed = ApkDownloadManager.parseVersionManifest(json)
        assertNotNull(parsed)
        assertEquals(3, parsed?.versionCode)
        assertEquals("2.3.0", parsed?.versionName)

        val insecureHttp = """{"versionCode": 4, "versionName": "2.4", "apkUrl": "http://example.com/a.apk"}"""
        assertNull(ApkDownloadManager.parseVersionManifest(insecureHttp))
        assertNull(ApkDownloadManager.parseVersionManifest("not-json"))
    }
}
