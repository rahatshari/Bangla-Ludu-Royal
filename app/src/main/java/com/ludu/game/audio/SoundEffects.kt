package com.ludu.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, zero-asset procedural sound & haptic engine for modern Ludo feedback.
 */
class SoundEffects(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sampleRate = 22050

    var soundEnabled: Boolean = true
    var hapticsEnabled: Boolean = true

    private data class Note(val freqHz: Double, val durationMs: Int, val volume: Double = 0.45, val noise: Double = 0.0)

    fun playDiceRoll() {
        vibrate(18)
        if (!soundEnabled) return
        scope.launch {
            val notes = List(5) { i ->
                Note(freqHz = 280.0 + i * 55.0 + Random.nextInt(-20, 25), durationMs = 34, volume = 0.28, noise = 0.22)
            }
            playSequence(notes)
        }
    }

    fun playMove() {
        vibrate(12)
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(520.0, 48, 0.34), Note(660.0, 55, 0.30)))
        }
    }

    fun playRelease() {
        vibrate(24)
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(523.25, 65, 0.38), Note(659.25, 65, 0.40), Note(783.99, 95, 0.42)))
        }
    }

    fun playCapture() {
        vibratePattern(longArrayOf(0, 35, 30, 55))
        if (!soundEnabled) return
        scope.launch {
            playSequence(
                listOf(
                    Note(740.0, 55, 0.48, noise = 0.12),
                    Note(520.0, 65, 0.48, noise = 0.10),
                    Note(880.0, 120, 0.45),
                ),
            )
        }
    }

    fun playHomeReach() {
        vibratePattern(longArrayOf(0, 25, 25, 45))
        if (!soundEnabled) return
        scope.launch {
            playSequence(
                listOf(
                    Note(523.25, 65, 0.40),
                    Note(659.25, 65, 0.40),
                    Note(783.99, 75, 0.42),
                    Note(1046.50, 140, 0.46),
                ),
            )
        }
    }

    fun playThreeSixes() {
        vibrate(45)
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(392.0, 85, 0.36), Note(330.0, 85, 0.36), Note(261.63, 140, 0.38)))
        }
    }

    fun playNoMove() {
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(310.0, 75, 0.24)))
        }
    }

    fun playChatPop() {
        vibrate(10)
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(680.0, 42, 0.28), Note(920.0, 58, 0.30)))
        }
    }

    fun playTimerTick() {
        if (!soundEnabled) return
        scope.launch {
            playSequence(listOf(Note(880.0, 24, 0.16)))
        }
    }

    fun playWinFanfare() {
        vibratePattern(longArrayOf(0, 40, 40, 40, 40, 90))
        if (!soundEnabled) return
        scope.launch {
            playSequence(
                listOf(
                    Note(523.25, 90, 0.44),
                    Note(659.25, 90, 0.44),
                    Note(783.99, 90, 0.46),
                    Note(1046.50, 180, 0.50),
                    Note(783.99, 80, 0.42),
                    Note(1046.50, 260, 0.52),
                ),
            )
        }
    }

    private fun playSequence(notes: List<Note>) {
        try {
            val totalSamples = notes.sumOf { (sampleRate * it.durationMs) / 1000 }.coerceAtLeast(1)
            val pcm = ShortArray(totalSamples)
            var cursor = 0
            for (n in notes) {
                val count = (sampleRate * n.durationMs) / 1000
                for (i in 0 until count) {
                    if (cursor >= pcm.size) break
                    val t = i.toDouble() / sampleRate
                    val env = exp(-4.5 * i.toDouble() / count.coerceAtLeast(1))
                    val attack = (i / 48.0).coerceAtMost(1.0)
                    val tone = sin(2.0 * PI * n.freqHz * t) + 0.25 * sin(4.0 * PI * n.freqHz * t)
                    val hiss = if (n.noise > 0.0) (Random.nextDouble(-1.0, 1.0) * n.noise) else 0.0
                    val sample = ((tone * (1.0 - n.noise) + hiss) * n.volume * env * attack)
                        .coerceIn(-1.0, 1.0)
                    pcm[cursor++] = (sample * Short.MAX_VALUE).toInt().toShort()
                }
            }
            val byteSize = pcm.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteSize)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            val durationMs = notes.sumOf { it.durationMs }.toLong() + 60L
            Thread.sleep(durationMs)
            track.stop()
            track.release()
        } catch (_: Exception) {
            // Audio unavailable or interrupted; ignore safely.
        }
    }

    private fun vibrator(): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }

    private fun vibrate(ms: Long) {
        if (!hapticsEnabled) return
        try {
            val vib = vibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        } catch (_: Exception) {}
    }

    private fun vibratePattern(pattern: LongArray) {
        if (!hapticsEnabled) return
        try {
            val vib = vibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, -1)
            }
        } catch (_: Exception) {}
    }
}
