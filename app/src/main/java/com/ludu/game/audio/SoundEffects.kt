package com.ludu.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Kotlin PCM & RIFF WAV synthesizer so audio buffers are generated once,
 * cached on disk, and loaded into a single hardware-mixed [SoundPool].
 */
internal object WavSynth {
    const val SAMPLE_RATE = 22050

    data class Note(
        val freqHz: Double,
        val durationMs: Int,
        val volume: Double = 0.45,
        val noise: Double = 0.0,
    )

    enum class Effect(val fileName: String, val notes: List<Note>) {
        DICE_ROLL(
            "dice_roll.wav",
            listOf(
                Note(295.0, 32, 0.30, noise = 0.22),
                Note(355.0, 32, 0.30, noise = 0.20),
                Note(415.0, 32, 0.30, noise = 0.18),
                Note(475.0, 34, 0.32, noise = 0.16),
                Note(540.0, 42, 0.34, noise = 0.12),
            ),
        ),
        STEP_HOP(
            "step_hop.wav",
            listOf(Note(560.0, 38, 0.32), Note(690.0, 40, 0.28)),
        ),
        MOVE(
            "move.wav",
            listOf(Note(520.0, 46, 0.34), Note(660.0, 54, 0.30)),
        ),
        RELEASE(
            "release.wav",
            listOf(
                Note(523.25, 62, 0.38),
                Note(659.25, 62, 0.40),
                Note(783.99, 95, 0.44),
            ),
        ),
        CAPTURE(
            "capture.wav",
            listOf(
                Note(760.0, 52, 0.50, noise = 0.14),
                Note(490.0, 65, 0.50, noise = 0.10),
                Note(880.0, 125, 0.48),
            ),
        ),
        HOME_REACH(
            "home_reach.wav",
            listOf(
                Note(523.25, 62, 0.40),
                Note(659.25, 62, 0.40),
                Note(783.99, 72, 0.42),
                Note(1046.50, 145, 0.48),
            ),
        ),
        THREE_SIXES(
            "three_sixes.wav",
            listOf(
                Note(392.0, 82, 0.36),
                Note(330.0, 82, 0.36),
                Note(261.63, 140, 0.40),
            ),
        ),
        NO_MOVE(
            "no_move.wav",
            listOf(Note(310.0, 72, 0.25)),
        ),
        CHAT_POP(
            "chat_pop.wav",
            listOf(Note(680.0, 40, 0.28), Note(920.0, 56, 0.32)),
        ),
        TIMER_TICK(
            "timer_tick.wav",
            listOf(
                Note(987.77, 55, 0.52),
                Note(1318.51, 45, 0.42),
            ),
        ),
        TIMER_EXPIRED(
            "timer_expired.wav",
            listOf(
                Note(659.25, 85, 0.50),
                Note(523.25, 95, 0.48),
                Note(392.00, 170, 0.52),
            ),
        ),
        WIN_FANFARE(
            "win_fanfare.wav",
            listOf(
                Note(523.25, 88, 0.44),
                Note(659.25, 88, 0.44),
                Note(783.99, 88, 0.46),
                Note(1046.50, 175, 0.50),
                Note(783.99, 78, 0.42),
                Note(1046.50, 250, 0.52),
            ),
        ),
    }

    fun synthesizePcm(notes: List<Note>, seed: Int = 7): ShortArray {
        val rng = Random(seed)
        val totalSamples = notes.sumOf { (SAMPLE_RATE * it.durationMs) / 1000 }.coerceAtLeast(1)
        val pcm = ShortArray(totalSamples)
        var cursor = 0
        for (n in notes) {
            val count = (SAMPLE_RATE * n.durationMs) / 1000
            for (i in 0 until count) {
                if (cursor >= pcm.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-4.4 * i.toDouble() / count.coerceAtLeast(1))
                val attack = (i / 42.0).coerceAtMost(1.0)
                val tone = sin(2.0 * PI * n.freqHz * t) + 0.24 * sin(4.0 * PI * n.freqHz * t)
                val hiss = if (n.noise > 0.0) (rng.nextDouble(-1.0, 1.0) * n.noise) else 0.0
                val sample = ((tone * (1.0 - n.noise) + hiss) * n.volume * env * attack).coerceIn(-1.0, 1.0)
                pcm[cursor++] = (sample * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return pcm
    }

    fun synthesizeWavBytes(notes: List<Note>, seed: Int = 7): ByteArray {
        val pcm = synthesizePcm(notes, seed)
        val dataBytes = pcm.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        // RIFF chunk descriptor
        buf.put('R'.code.toByte()).put('I'.code.toByte()).put('F'.code.toByte()).put('F'.code.toByte())
        buf.putInt(36 + dataBytes)
        buf.put('W'.code.toByte()).put('A'.code.toByte()).put('V'.code.toByte()).put('E'.code.toByte())
        // fmt sub-chunk (16-bit Mono Linear PCM)
        buf.put('f'.code.toByte()).put('m'.code.toByte()).put('t'.code.toByte()).put(' '.code.toByte())
        buf.putInt(16)
        buf.putShort(1) // PCM = 1
        buf.putShort(1) // Channels = 1 (Mono)
        buf.putInt(SAMPLE_RATE)
        buf.putInt(SAMPLE_RATE * 2) // ByteRate
        buf.putShort(2) // BlockAlign
        buf.putShort(16) // BitsPerSample
        // data sub-chunk
        buf.put('d'.code.toByte()).put('a'.code.toByte()).put('t'.code.toByte()).put('a'.code.toByte())
        buf.putInt(dataBytes)
        for (s in pcm) buf.putShort(s)
        return buf.array()
    }
}

/**
 * Low-latency, non-blocking, pre-cached [SoundPool] + haptic feedback engine.
 *
 * Pre-generates tiny WAV assets once into cache storage and plays all game sounds
 * through a single polyphonic [SoundPool] without allocating [android.media.AudioTrack]s
 * or blocking worker threads.
 */
class SoundEffects(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val soundIds = ConcurrentHashMap<WavSynth.Effect, Int>()
    private val readySoundIds = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var released = false

    private var soundPool: SoundPool? = try {
        SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
            .also { pool ->
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) readySoundIds += sampleId
                }
            }
    } catch (_: Exception) {
        null
    }

    var soundEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) {
                try { soundPool?.autoPause() } catch (_: Exception) {}
            }
        }

    var hapticsEnabled: Boolean = true

    init {
        val pool = soundPool
        if (pool != null) {
            scope.launch {
                try {
                    val dir = File(appContext.cacheDir, "ludu_sfx_v3")
                    if (!dir.exists()) dir.mkdirs()
                    for (effect in WavSynth.Effect.entries) {
                        if (released) break
                        val file = File(dir, effect.fileName)
                        if (!file.exists() || file.length() <= 44L) {
                            file.writeBytes(WavSynth.synthesizeWavBytes(effect.notes, seed = effect.ordinal + 11))
                        }
                        if (!released) {
                            val id = pool.load(file.absolutePath, 1)
                            if (id > 0) soundIds[effect] = id
                        }
                    }
                } catch (_: Exception) {
                    // Cache or audio subsystem unavailable; fail silently.
                }
            }
        }
    }

    private fun play(effect: WavSynth.Effect, volume: Float = 1f, rate: Float = 1f, priority: Int = 1) {
        if (!soundEnabled || released) return
        val pool = soundPool ?: return
        val id = soundIds[effect] ?: return
        if (id !in readySoundIds) return
        try {
            val v = volume.coerceIn(0f, 1f)
            pool.play(id, v, v, priority, 0, rate.coerceIn(0.5f, 2.0f))
        } catch (_: Exception) {}
    }

    fun playDiceRoll() {
        vibrate(18)
        val jitterRate = 0.95f + Random.nextFloat() * 0.12f
        play(WavSynth.Effect.DICE_ROLL, volume = 0.9f, rate = jitterRate, priority = 2)
    }

    fun playStepHop(stepIndex: Int = 0) {
        val pitch = (0.96f + (stepIndex.coerceAtLeast(0) % 6) * 0.04f).coerceIn(0.85f, 1.3f)
        play(WavSynth.Effect.STEP_HOP, volume = 0.72f, rate = pitch, priority = 1)
    }

    fun playMove() {
        vibrate(12)
        play(WavSynth.Effect.MOVE, volume = 0.85f, priority = 1)
    }

    fun playRelease() {
        vibrate(24)
        play(WavSynth.Effect.RELEASE, volume = 0.95f, priority = 2)
    }

    fun playCapture() {
        vibratePattern(longArrayOf(0, 35, 30, 55))
        play(WavSynth.Effect.CAPTURE, volume = 1.0f, priority = 3)
    }

    fun playHomeReach() {
        vibratePattern(longArrayOf(0, 25, 25, 45))
        play(WavSynth.Effect.HOME_REACH, volume = 0.95f, priority = 2)
    }

    fun playThreeSixes() {
        vibrate(45)
        play(WavSynth.Effect.THREE_SIXES, volume = 0.9f, priority = 2)
    }

    fun playNoMove() {
        play(WavSynth.Effect.NO_MOVE, volume = 0.65f, priority = 0)
    }

    fun playChatPop() {
        vibrate(10)
        play(WavSynth.Effect.CHAT_POP, volume = 0.8f, priority = 1)
    }

    fun playTimerTick(secondsLeft: Int = 5) {
        val urgency = (7 - secondsLeft.coerceIn(1, 7)) / 6f
        val rate = 0.94f + urgency * 0.34f
        if (secondsLeft <= 3) vibrate(18)
        play(WavSynth.Effect.TIMER_TICK, volume = 0.88f, rate = rate, priority = 2)
    }

    fun playTimerExpired() {
        vibratePattern(longArrayOf(0, 35, 30, 55))
        play(WavSynth.Effect.TIMER_EXPIRED, volume = 0.94f, priority = 2)
    }

    fun playWinFanfare() {
        vibratePattern(longArrayOf(0, 40, 40, 40, 40, 90))
        play(WavSynth.Effect.WIN_FANFARE, volume = 1.0f, priority = 3)
    }

    /** Releases native [SoundPool] resources and cancels background initialization. */
    fun release() {
        if (released) return
        released = true
        scope.cancel()
        readySoundIds.clear()
        soundIds.clear()
        try {
            soundPool?.autoPause()
            soundPool?.release()
        } catch (_: Exception) {}
        soundPool = null
    }

    private fun vibrator(): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }

    private fun vibrate(ms: Long) {
        if (!hapticsEnabled || released) return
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
        if (!hapticsEnabled || released) return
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
