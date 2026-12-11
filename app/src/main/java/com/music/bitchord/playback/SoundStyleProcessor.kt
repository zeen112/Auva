package com.music.bitchord.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.FloatAudioProcessor
import com.music.bitchord.playback.audio.PcmBoundary
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

@UnstableApi
class SoundStyleProcessor : BaseAudioProcessor(), FloatAudioProcessor {

    @Volatile
    private var mode: SoundStyle = SoundStyle.NORMAL

    private var sampleRate = 0
    private var channelCount = 0

    // Lo-fi: simple one-pole low-pass + gentle drive.
    private var lofiState = FloatArray(2)
    private var lofiCoeff = 0.35f

    // 8D: slow autopan with a tiny Haas-like delay on the trailing side.
    private var panPhase = 0.0
    private var panStep = 0.0
    private var panDelay = FloatArray(0)
    private var panDelayIndex = 0

    // Schroeder reverb: 4 comb + 2 allpass per channel.
    private var combBuffers = Array(2) { Array(0) { FloatArray(0) } }
    private var combIndices = IntArray(8)
    private var combFilterStore = FloatArray(8)
    private var allpassBuffers = Array(2) { Array(0) { FloatArray(0) } }
    private var allpassIndices = IntArray(4)

    private var wet = 0f
    private var dry = 1f
    private var roomScale = 0f
    private var damp = 0.2f

    fun setMode(style: SoundStyle) {
        mode = style
    }

    fun currentMode(): SoundStyle = mode

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        if (lofiState.size != max(2, channelCount)) lofiState = FloatArray(max(2, channelCount))
        panStep = if (sampleRate > 0) 2.0 * PI * (0.12 / sampleRate) else 0.0
        lofiCoeff = if (sampleRate > 0) {
            val cutoffHz = 4200f
            val x = (-2.0 * PI * cutoffHz / sampleRate).toFloat()
            (1f - kotlin.math.exp(x)).coerceIn(0.05f, 1f)
        } else {
            0.35f
        }
        configurePanDelay(sampleRate, channelCount)
        configureReverb(sampleRate, channelCount)
        onFlush()
    }

    private fun configurePanDelay(sampleRate: Int, channelCount: Int) {
        if (sampleRate <= 0 || channelCount < 2) {
            panDelay = FloatArray(0)
            panDelayIndex = 0
            return
        }
        val size = ((sampleRate * 0.012f).roundToInt()).coerceAtLeast(1) * channelCount
        if (panDelay.size != size) panDelay = FloatArray(size)
        panDelayIndex = 0
    }

    private fun configureReverb(sampleRate: Int, channelCount: Int) {
        val ch = max(1, min(2, channelCount))
        val scale = sampleRate / 44100f
        fun scaled(base: Int): Int = max(1, (base * scale).roundToInt())
        val combLens = intArrayOf(scaled(1116), scaled(1188), scaled(1277), scaled(1356))
        val allLens = intArrayOf(scaled(556), scaled(441))
        val needRebuild = combBuffers[0].size != 4 ||
            combBuffers[0].getOrNull(0)?.size != combLens[0] ||
            allpassBuffers[0].size != 2 ||
            allpassBuffers[0].getOrNull(0)?.size != allLens[0] ||
            combBuffers[1].size != 4
        if (!needRebuild && combBuffers[0].isNotEmpty()) return
        combBuffers = Array(2) { c ->
            Array(4) { i -> FloatArray(combLens[i]) }
        }
        allpassBuffers = Array(2) { c ->
            Array(2) { i -> FloatArray(allLens[i]) }
        }
        combIndices = IntArray(8)
        allpassIndices = IntArray(4)
        combFilterStore = FloatArray(8)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount < 1) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun process(block: AudioBlock) {
        val frames = block.frameCount
        if (frames == 0 || sampleRate <= 0 || channelCount < 1) return
        when (mode) {
            SoundStyle.NORMAL, SoundStyle.SPED_UP, SoundStyle.NIGHTCORE -> return
            SoundStyle.LOFI -> processLoFi(block.samples, frames, block.channelCount)
            SoundStyle.EIGHT_D -> processEightD(block.samples, frames, block.channelCount)
            SoundStyle.SLOWED_REVERB -> processReverb(block.samples, frames, block.channelCount, concert = false)
            SoundStyle.CONCERT -> processReverb(block.samples, frames, block.channelCount, concert = true)
        }
    }

    private fun processLoFi(samples: FloatArray, frames: Int, channels: Int) {
        val coeff = lofiCoeff
        val inv = 1f - coeff
        val drive = 1.35f
        val makeup = 0.85f
        for (frame in 0 until frames) {
            val base = frame * channels
            for (ch in 0 until channels) {
                val idx = base + ch
                val x = samples[idx]
                val warmed = tanh(x * drive)
                val state = lofiState[ch]
                val filtered = state + coeff * (warmed - state)
                lofiState[ch] = filtered
                samples[idx] = (filtered * makeup + warmed * (1f - makeup) * 0.15f)
            }
        }
        // keep unused state stable for mono/stereo
        for (ch in channels until lofiState.size) lofiState[ch] *= 0.999f
    }

    private fun processEightD(samples: FloatArray, frames: Int, channels: Int) {
        if (channels < 2 || panDelay.isEmpty()) return
        var phase = panPhase
        val step = panStep
        val delaySize = panDelay.size / 2
        var dIndex = panDelayIndex
        for (frame in 0 until frames) {
            val base = frame * channels
            val left = samples[base]
            val right = samples[base + 1]
            val pan = sin(phase).toFloat() // -1 left, 1 right
            val leftGain = (0.85f - 0.35f * pan)
            val rightGain = (0.85f + 0.35f * pan)

            val delayedLeft = panDelay[dIndex * 2]
            val delayedRight = panDelay[dIndex * 2 + 1]
            panDelay[dIndex * 2] = left
            panDelay[dIndex * 2 + 1] = right
            dIndex++
            if (dIndex >= delaySize) dIndex = 0

            // Trailing side gets a bit of delayed opposite signal for motion.
            val cross = 0.08f
            val outL = left * leftGain + delayedRight * cross * max(0f, -pan)
            val outR = right * rightGain + delayedLeft * cross * max(0f, pan)
            samples[base] = outL
            samples[base + 1] = outR

            phase += step
            if (phase > 2.0 * PI) phase -= 2.0 * PI
        }
        panPhase = phase
        panDelayIndex = dIndex
    }

    private fun processReverb(samples: FloatArray, frames: Int, channels: Int, concert: Boolean) {
        val wetMix = if (concert) 0.28f else 0.22f
        val dryMix = if (concert) 0.84f else 0.9f
        val feedback = if (concert) 0.78f else 0.68f
        val dampCoeff = if (concert) 0.28f else 0.35f
        val gain = if (concert) 0.82f else 0.9f
        for (frame in 0 until frames) {
            val base = frame * channels
            val inL = samples[base]
            val inR = if (channels > 1) samples[base + 1] else inL
            val mono = (inL + inR) * 0.5f
            val outL = reverbSample(0, mono, feedback, dampCoeff)
            val outR = if (channels > 1) reverbSample(1, (inL * 0.35f + inR * 0.65f), feedback, dampCoeff) else outL
            samples[base] = (inL * dryMix + outL * wetMix) * gain
            if (channels > 1) samples[base + 1] = (inR * dryMix + outR * wetMix) * gain
            for (ch in 2 until channels) {
                val v = samples[base + ch]
                samples[base + ch] = (v * dryMix + ((outL + outR) * 0.5f) * wetMix) * gain
            }
        }
    }

    private fun reverbSample(channel: Int, input: Float, feedback: Float, dampCoeff: Float): Float {
        var out = 0f
        val combs = combBuffers[channel]
        for (i in 0 until 4) {
            val buf = combs[i]
            val idxGlobal = channel * 4 + i
            var idx = combIndices[idxGlobal]
            val y = buf[idx]
            combFilterStore[idxGlobal] = y * (1f - dampCoeff) + combFilterStore[idxGlobal] * dampCoeff
            buf[idx] = input + combFilterStore[idxGlobal] * feedback
            idx++
            if (idx >= buf.size) idx = 0
            combIndices[idxGlobal] = idx
            out += y
        }
        out *= 0.25f
        val allpasses = allpassBuffers[channel]
        for (i in 0 until 2) {
            val buf = allpasses[i]
            val idxGlobal = channel * 2 + i
            var idx = allpassIndices[idxGlobal]
            val bufOut = buf[idx]
            val y = -out + bufOut
            buf[idx] = out + bufOut * 0.5f
            idx++
            if (idx >= buf.size) idx = 0
            allpassIndices[idxGlobal] = idx
            out = y
        }
        return out
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val frames = inputBuffer.remaining() / (2 * channelCount.coerceAtLeast(1))
        if (frames == 0 || channelCount < 1) return
        val out = replaceOutputBuffer(frames * 2 * channelCount)
        if (mode == SoundStyle.NORMAL || mode == SoundStyle.SPED_UP || mode == SoundStyle.NIGHTCORE) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())
        // 16-bit fallback path: process as float block then encode back.
        val local = AudioBlock(channelCount = channelCount, capacityFrames = frames)
        local.setFrameCount(frames)
        val inv = 1f / 32768f
        var i = 0
        var sampleIndex = 0
        val total = frames * channelCount
        while (sampleIndex < total) {
            local.samples[sampleIndex] = inputBuffer.short.toFloat() * inv
            sampleIndex++
        }
        process(local)
        sampleIndex = 0
        while (sampleIndex < total) {
            out.putShort(PcmBoundary.clamp16FromFloat(local.samples[sampleIndex]))
            sampleIndex++
        }
        out.flip()
    }

    override fun onFlush() {
        lofiState.fill(0f)
        panPhase = 0.0
        panDelayIndex = 0
        panDelay.fill(0f)
        for (ch in 0 until 2) {
            for (i in combBuffers[ch].indices) combBuffers[ch][i].fill(0f)
            for (i in allpassBuffers[ch].indices) allpassBuffers[ch][i].fill(0f)
        }
        combIndices.fill(0)
        allpassIndices.fill(0)
        combFilterStore.fill(0f)
    }

    override fun onReset() {
        onFlush()
        lofiState = FloatArray(2)
        panDelay = FloatArray(0)
        combBuffers = Array(2) { Array(0) { FloatArray(0) } }
        allpassBuffers = Array(2) { Array(0) { FloatArray(0) } }
        channelCount = 0
        sampleRate = 0
        mode = SoundStyle.NORMAL
    }
}
