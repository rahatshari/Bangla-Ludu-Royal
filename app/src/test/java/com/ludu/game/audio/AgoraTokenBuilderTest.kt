package com.ludu.game.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater

class AgoraTokenBuilderTest {
    @Test
    fun buildsValidAccessToken2FormatAndDecompressesCleanly() {
        val token = AgoraTokenBuilder.buildRtcToken(
            appId = "1097fc408e6843559113b794360988ca",
            appCertificate = "1ee83477d6e94874a3e9667564400cbe",
            channelName = "ludu_room_48291",
            uid = 0,
            expireSeconds = 3600,
            issueTsSeconds = 1_700_000_000,
            salt = 123456,
        )
        assertTrue("Token must start with 007", token.startsWith("007"))
        val compressed = Base64.getDecoder().decode(token.removePrefix("007"))
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(512)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0) break
            out.write(buf, 0, n)
        }
        inflater.end()
        val raw = out.toByteArray()
        // First 2 bytes = little-endian signature length (32 bytes for HMAC-SHA256)
        val sigLen = (raw[0].toInt() and 0xFF) or ((raw[1].toInt() and 0xFF) shl 8)
        assertEquals(32, sigLen)
        // Payload contains channel name
        val asText = String(raw, Charsets.UTF_8)
        assertTrue("Token payload must contain channel name", asText.contains("ludu_room_48291"))
        assertTrue("Token payload must contain appId", asText.contains("1097fc408e6843559113b794360988ca"))
    }
}
