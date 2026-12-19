package com.ludu.game.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.TreeMap
import java.util.zip.Deflater
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin implementation of Agora's official AccessToken2 (`007`) specification
 * (matching `io.agora.media.AccessToken2` / `RtcTokenBuilder2`).
 *
 * Generates a valid 24-hour Publisher RTC token for secured Agora projects so private
 * friend groups (10–15 users) can use real-time voice chat without running a separate token server.
 */
object AgoraTokenBuilder {
    private const val VERSION = "007"
    private const val SERVICE_TYPE_RTC: Short = 1
    private const val PRIVILEGE_JOIN_CHANNEL: Short = 1
    private const val PRIVILEGE_PUBLISH_AUDIO: Short = 2
    private const val PRIVILEGE_PUBLISH_VIDEO: Short = 3
    private const val PRIVILEGE_PUBLISH_DATA: Short = 4

    private val secureRandom = SecureRandom()

    fun buildRtcToken(
        appId: String,
        appCertificate: String,
        channelName: String,
        uid: Int = 0,
        expireSeconds: Int = 86_400,
        issueTsSeconds: Int = (System.currentTimeMillis() / 1000L).toInt(),
        salt: Int = secureRandom.nextInt(99_999_999) + 1,
    ): String {
        if (appId.length != 32 || appCertificate.length != 32 || channelName.isBlank()) return ""

        val uidStr = if (uid == 0) "" else (uid.toLong() and 0xFFFFFFFFL).toString()
        val privileges = TreeMap<Short, Int>().apply {
            put(PRIVILEGE_JOIN_CHANNEL, expireSeconds)
            put(PRIVILEGE_PUBLISH_AUDIO, expireSeconds)
            put(PRIVILEGE_PUBLISH_VIDEO, expireSeconds)
            put(PRIVILEGE_PUBLISH_DATA, expireSeconds)
        }

        // Pack signing info buffer: appId, issueTs, expire, salt, serviceCount(1), ServiceRtc
        val infoBuf = ByteBuf()
            .putString(appId)
            .putInt(issueTsSeconds)
            .putInt(expireSeconds)
            .putInt(salt)
            .putShort(1)
            .putShort(SERVICE_TYPE_RTC)
            .putIntMap(privileges)
            .putString(channelName)
            .putString(uidStr)
            .asBytes()

        // Derive signing key: HMAC(key=LE32(salt), data=HMAC(key=LE32(issueTs), data=appCertificate))
        val step1 = hmacSha256(key = ByteBuf().putInt(issueTsSeconds).asBytes(), data = appCertificate.toByteArray(Charsets.UTF_8))
        val signingKey = hmacSha256(key = ByteBuf().putInt(salt).asBytes(), data = step1)

        // Sign info buffer
        val signature = hmacSha256(key = signingKey, data = infoBuf)

        // Content = packBytes(signature) + infoBuf
        val content = ByteBuf()
            .putBytes(signature)
            .putRaw(infoBuf)
            .asBytes()

        return VERSION + base64Encode(zlibCompress(content))
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val chunk = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(chunk)
            if (count > 0) out.write(chunk, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    /** RFC 4648 standard Base64 encoder (works identically on Android API 24+ and JVM unit tests). */
    private fun base64Encode(data: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            sb.append(table[b0 ushr 2])
            sb.append(table[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(if (hasB1) table[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            sb.append(if (hasB2) table[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private class ByteBuf {
        private val out = ByteArrayOutputStream(128)

        fun putShort(v: Short): ByteBuf {
            val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array()
            out.write(b)
            return this
        }

        fun putInt(v: Int): ByteBuf {
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
            out.write(b)
            return this
        }

        fun putBytes(bytes: ByteArray): ByteBuf {
            putShort(bytes.size.toShort())
            out.write(bytes)
            return this
        }

        fun putString(s: String): ByteBuf = putBytes(s.toByteArray(Charsets.UTF_8))

        fun putRaw(bytes: ByteArray): ByteBuf {
            out.write(bytes)
            return this
        }

        fun putIntMap(map: TreeMap<Short, Int>): ByteBuf {
            putShort(map.size.toShort())
            for ((k, v) in map) {
                putShort(k)
                putInt(v)
            }
            return this
        }

        fun asBytes(): ByteArray = out.toByteArray()
    }
}
