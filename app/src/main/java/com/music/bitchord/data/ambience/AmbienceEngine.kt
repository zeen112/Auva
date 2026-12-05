package com.music.bitchord.data.ambience

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Which ambient loop [AmbienceEngine] plays under the music.
 *
 * The sounds are synthesized on the device — filtered noise and sine
 * glides rendered into a looping PCM buffer — so a Suasana session needs
 * no network, no bundled audio files and no licence for a rain recording.
 * The loop is seeded, so the same sound renders identically every time.
 */
enum class AmbienceSound {
    RAIN,
    WAVES,
    FOREST,
    FIRE,
}

/**
 * Procedural ambient sound, played as a gapless loop under the music.
 *
 * One [AudioTrack] in [AudioTrack.MODE_STATIC] with its loop points set to
 * the whole buffer: the hardware loops it with no gap and no thread
 * feeding samples. The buffer is rendered off the main thread, and a
 * newer [play] or a [stop] always wins over a render still in flight.
 */
object AmbienceEngine {

    /** Rendered at telephone quality on purpose: ambience is noise, and 22 kHz halves the buffer. */
    private const val SAMPLE_RATE = 22050

    /** One loop is eight seconds: long enough for a wave swell to breathe, short enough to render fast. */
    private const val LOOP_SECONDS = 8
    private const val FRAME_COUNT = SAMPLE_RATE * LOOP_SECONDS

    /** The head and the tail are crossfaded over this long, so the loop point is inaudible. */
    private const val FADE_FRAMES = SAMPLE_RATE / 10

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var generation = 0
    private var buildJob: Job? = null
    private var track: AudioTrack? = null
    private var volume = 0.5f

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _sound = MutableStateFlow<AmbienceSound?>(null)
    val sound = _sound.asStateFlow()

    /**
     * Starts [sound] at [volume], replacing whatever is playing.
     * Safe to call while a previous render is still running: the older
     * generation is abandoned and never reaches the speaker.
     */
    fun play(sound: AmbienceSound, volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        val token = ++generation
        buildJob?.cancel()
        buildJob = scope.launch {
            val pcm = runCatching { renderLoop(sound) }.getOrNull() ?: return@launch
            if (token != generation) return@launch
            withContext(Dispatchers.Main) {
                if (token != generation) return@withContext
                startTrack(pcm)
                _sound.value = sound
                _isPlaying.value = true
            }
        }
    }

    /** The loop's volume, 0–1. Applies live while a session is running. */
    fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        track?.setVolume(this.volume)
    }

    /** Stops the loop and releases the track. A no-op when nothing is playing. */
    fun stop() {
        generation++
        buildJob?.cancel()
        buildJob = null
        stopTrack()
        _sound.value = null
        _isPlaying.value = false
    }

    private fun startTrack(pcm: ShortArray) {
        stopTrack()
        val newTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return
        track = newTrack
        newTrack.write(pcm, 0, pcm.size)
        newTrack.setLoopPoints(0, pcm.size, -1)
        newTrack.setVolume(volume)
        newTrack.play()
    }

    private fun stopTrack() {
        track?.run {
            runCatching { stop() }
            runCatching { release() }
        }
        track = null
    }

    /**
     * Renders one seamless loop: the process runs [FADE_FRAMES] past the
     * loop's end, and the head is crossfaded with that overrun, so the
     * last sample runs straight into the first one. Periodic envelopes —
     * the wave swell, the rain's breathing — complete exactly one cycle
     * per loop, so the fold never fights them.
     */
    private fun renderLoop(sound: AmbienceSound): ShortArray {
        // Seeded: the same sound renders identically on every device and
        // every launch, so a loop a listener liked never changes under them.
        val random = Random(20261206L)
        val raw = FloatArray(FRAME_COUNT + FADE_FRAMES)
        when (sound) {
            AmbienceSound.RAIN -> renderRain(raw, random)
            AmbienceSound.WAVES -> renderWaves(raw, random)
            AmbienceSound.FOREST -> renderForest(raw, random)
            AmbienceSound.FIRE -> renderFire(raw, random)
        }
        val out = ShortArray(FRAME_COUNT)
        for (i in 0 until FRAME_COUNT) {
            var sample = raw[i]
            if (i < FADE_FRAMES) {
                val w = i.toFloat() / FADE_FRAMES
                sample = raw[i] * w + raw[FRAME_COUNT + i] * (1f - w)
            }
            out[i] = (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun renderRain(raw: FloatArray, random: Random) {
        // Steady hiss plus a deeper patter, breathing slowly so the rain
        // never sounds like a looped sample.
        val hiss = lowpass(whiteNoise(random, raw.size), 0.22f)
        val patter = lowpass(whiteNoise(random, raw.size), 0.06f)
        for (i in raw.indices) {
            // One slow breath per loop, so the loop point lands on the same phase.
            val swell = 0.85f + 0.15f * sin(2.0 * PI * i / FRAME_COUNT).toFloat()
            raw[i] = (hiss[i] * 0.55f + patter[i] * 0.9f) * swell
        }
        normalize(raw)
    }

    private fun renderWaves(raw: FloatArray, random: Random) {
        // Brown noise — integrated white noise with a leak, so it wanders
        // instead of running away — swelled once per loop, with a soft
        // wash of surf over it.
        val wash = lowpass(whiteNoise(random, raw.size), 0.12f)
        var brown = 0f
        for (i in raw.indices) {
            brown = (brown + (random.nextFloat() * 2f - 1f) * 0.02f) * 0.998f
            val swell = 0.45f + 0.55f * sin(2.0 * PI * i / FRAME_COUNT).toFloat()
            raw[i] = (brown * 3.2f + wash[i] * 0.5f) * swell
        }
        normalize(raw)
    }

    private fun renderForest(raw: FloatArray, random: Random) {
        // Wind in the leaves, with a few short sine glides — birdsong —
        // at fixed places in the loop.
        val wind = lowpass(whiteNoise(random, raw.size), 0.05f)
        for (i in raw.indices) raw[i] = wind[i] * 0.6f
        var chirps = 0
        var t = SAMPLE_RATE / 2
        while (t < raw.size - SAMPLE_RATE / 2 && chirps < 6) {
            val len = (SAMPLE_RATE * (0.18f + random.nextFloat() * 0.25f)).toInt()
            val f0 = 2400f + random.nextFloat() * 1200f
            val f1 = f0 * (0.8f + random.nextFloat() * 0.5f)
            var phase = 0f
            for (j in 0 until len) {
                val u = j.toFloat() / len
                val freq = f0 + (f1 - f0) * u
                phase += 2f * PI.toFloat() * freq / SAMPLE_RATE
                // sin(pi*u) rises and falls, so each chirp fades in and out.
                raw[t + j] += sin(phase) * sin(PI.toFloat() * u) * 0.30f
            }
            chirps++
            t += SAMPLE_RATE / 2 + random.nextInt(SAMPLE_RATE * 2)
        }
        normalize(raw)
    }

    private fun renderFire(raw: FloatArray, random: Random) {
        // A low bed of filtered noise, with short crackles: noise bursts
        // under a fast exponential decay, at random times.
        val bed = lowpass(whiteNoise(random, raw.size), 0.08f)
        for (i in raw.indices) raw[i] = bed[i] * 0.9f
        var pops = 0
        var t = random.nextInt(SAMPLE_RATE)
        while (t < raw.size - SAMPLE_RATE / 10 && pops < 90) {
            val len = (SAMPLE_RATE * (0.005f + random.nextFloat() * 0.03f)).toInt()
            val gain = 0.25f + random.nextFloat() * 0.65f
            for (j in 0 until len) {
                val decay = exp(-j.toDouble() / (SAMPLE_RATE * 0.006)).toFloat()
                raw[t + j] += (random.nextFloat() * 2f - 1f) * gain * decay
            }
            pops++
            t += random.nextInt(SAMPLE_RATE / 3) + SAMPLE_RATE / 20
        }
        normalize(raw)
    }

    private fun whiteNoise(random: Random, n: Int): FloatArray =
        FloatArray(n) { random.nextFloat() * 2f - 1f }

    private fun lowpass(input: FloatArray, alpha: Float): FloatArray {
        var last = 0f
        return FloatArray(input.size) { i ->
            last += alpha * (input[i] - last)
            last
        }
    }

    private fun normalize(raw: FloatArray) {
        var peak = 0f
        for (v in raw) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak <= 0f) return
        val scale = 0.85f / peak
        for (i in raw.indices) raw[i] *= scale
    }
}
