package com.music.bitchord.playback.smart

import com.music.bitchord.data.chords.ChordSegment
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming chroma-based chord estimator.
 *
 * It maps FFT magnitudes into 12 pitch classes and matches major/minor triad
 * templates. This is a lightweight real-time approximation, not a full
 * music-transcription model.
 */
class ChordAnalyzer(
    private val frameSize: Int = DEFAULT_FRAME_SIZE,
    private val hopSize: Int = DEFAULT_HOP_SIZE,
) {
    private val ring = FloatArray(frameSize)
    private var ringSize = 0
    private var ringPos = 0
    private var totalSamples = 0L
    private val frames = ArrayList<FrameVote>(256)
    private val frameScratch = FloatArray(frameSize)
    private val windowedScratch = FloatArray(frameSize)
    private val fftRe = FloatArray(frameSize)
    private val fftIm = FloatArray(frameSize)
    private val magScratch = FloatArray(frameSize / 2)

    fun feed(samples: FloatArray, atSeconds: Double, sampleRate: Int) {
        if (samples.isEmpty() || sampleRate <= 0) return
        // atSeconds is provided by decoder chunk; we keep a monotonic sample count.
        for (s in samples) {
            ring[ringPos] = s
            ringPos = (ringPos + 1) % frameSize
            if (ringSize < frameSize) ringSize++
            totalSamples++
            if (ringSize == frameSize && (totalSamples - frameSize) % hopSize == 0L) {
                readFrameInto(frameScratch)
                val centerSec = (totalSamples - frameSize / 2.0) / sampleRate.toDouble()
                analyzeFrame(frameScratch, centerSec, sampleRate)?.let(frames::add)
            }
        }
    }

    fun snapshot(): List<ChordSegment> {
        if (frames.isEmpty()) return emptyList()
        val smoothed = smooth(frames, window = 3)
        return merge(smoothed, flushTail = true)
    }

    fun finish(): List<ChordSegment> {
        if (frames.isEmpty()) return emptyList()
        val smoothed = smooth(frames, window = 3)
        return merge(smoothed, flushTail = true)
    }

    private fun readFrameInto(out: FloatArray) {
        val start = if (ringSize < frameSize) 0 else ringPos
        for (i in 0 until frameSize) {
            out[i] = ring[(start + i) % frameSize]
        }
    }

    internal fun analyzeFrame(frame: FloatArray, centerSec: Double, sampleRate: Int): FrameVote? {
        var nonZero = false
        for (v in frame) { if (v != 0f) { nonZero = true; break } }
        if (!nonZero) return null
        for (i in frame.indices) {
            val w = 0.5 - 0.5 * cos(2.0 * PI * i / (frameSize - 1))
            windowedScratch[i] = (frame[i] * w).toFloat()
        }
        val spectrum = fftMagnitudes(windowedScratch)
        val chroma = chromaFromSpectrum(spectrum, sampleRate)
        val sum = chroma.sum()
        if (sum < MIN_ENERGY) return null
        val (name, score) = bestChord(chroma) ?: return null
        if (score < MIN_SCORE) return null
        return FrameVote(centerSec = centerSec, name = name, score = score)
    }

    internal fun fftMagnitudes(frame: FloatArray): FloatArray {
        val n = frame.size
        for (i in 0 until n) { fftRe[i] = frame[i]; fftIm[i] = 0f }
        fftInPlace(fftRe, fftIm)
        for (k in magScratch.indices) {
            val rk = fftRe[k]
            val ik = fftIm[k]
            magScratch[k] = sqrt(rk * rk + ik * ik)
        }
        return magScratch
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val angle = -2.0 * PI / len
            val wLenCos = cos(angle).toFloat()
            val wLenSin = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wCos = 1f
                var wSin = 0f
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wCos - im[i + k + half] * wSin
                    val vIm = re[i + k + half] * wSin + im[i + k + half] * wCos
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextCos = wCos * wLenCos - wSin * wLenSin
                    val nextSin = wCos * wLenSin + wSin * wLenCos
                    wCos = nextCos
                    wSin = nextSin
                }
                i += len
            }
            len *= 2
        }
    }

    internal fun chromaFromSpectrum(mags: FloatArray, sampleRate: Int): FloatArray {
        val chroma = FloatArray(12)
        val bass = FloatArray(12)
        val nFft = frameSize
        for (k in 1 until mags.size) {
            val freq = k.toDouble() * sampleRate / nFft
            if (freq < MIN_FREQ || freq > MAX_FREQ) continue
            val mag = mags[k]
            // Downweight vocal-dominant mid band moderately; keep harmonic evidence.
            val vocalBandWeight = when {
                freq in 300.0..3000.0 -> 0.65f
                freq < 120.0 -> 1.15f
                else -> 1.0f
            }
            val pc = pitchClass(freq)
            val weighted = mag * vocalBandWeight
            chroma[pc] += weighted
            if (freq <= 220.0) bass[pc] += weighted
        }
        val maxV = chroma.maxOrNull() ?: 0f
        if (maxV > 0f) {
            for (i in chroma.indices) chroma[i] = chroma[i] / maxV
        }
        val maxBass = bass.maxOrNull() ?: 0f
        if (maxBass > 0f) {
            for (i in bass.indices) bass[i] = bass[i] / maxBass
        }
        // Fold bass evidence lightly into chroma to bias root toward instrument bass.
        for (i in 0 until 12) chroma[i] = chroma[i] * 0.82f + bass[i] * 0.18f
        val max2 = chroma.maxOrNull() ?: 0f
        if (max2 > 0f) for (i in chroma.indices) chroma[i] = chroma[i] / max2
        return chroma
    }

    private fun pitchClass(freq: Double): Int {
        val midi = 69.0 + 12.0 * (ln(freq / 440.0) / ln(2.0))
        val note = midi.roundToInt()
        return ((note % 12) + 12) % 12
    }

    internal fun bestChord(chroma: FloatArray): Pair<String, Float>? {
        var bestName: String? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var second = Float.NEGATIVE_INFINITY
        for (root in 0 until 12) {
            val major = scoreTemplate(chroma, root, MAJOR_INTERVALS) + bassBias(chroma, root) * 0.18f
            val minor = scoreTemplate(chroma, root, MINOR_INTERVALS) + bassBias(chroma, root) * 0.18f
            val majorName = NOTE_NAMES[root]
            val minorName = NOTE_NAMES[root] + "m"
            if (major > bestScore) { second = max(second, bestScore); bestScore = major; bestName = majorName }
            else if (major > second) second = major
            if (minor > bestScore) { second = max(second, bestScore); bestScore = minor; bestName = minorName }
            else if (minor > second) second = minor
        }
        val name = bestName ?: return null
        val confidence = if (second.isFinite()) bestScore - second * 0.85f else bestScore
        return name to confidence
    }

    private fun bassBias(chroma: FloatArray, root: Int): Float {
        val bass = chroma[root]
        val fifth = chroma[(root + 7) % 12] * 0.5f
        return bass + fifth
    }

    private fun scoreTemplate(chroma: FloatArray, root: Int, intervals: IntArray): Float {
        var score = 0f
        for (pc in 0 until 12) {
            val inChord = intervals.any { ((root + it) % 12) == pc }
            val weight = when {
                pc == root -> 1.0f
                inChord -> 0.8f
                else -> -0.35f
            }
            score += weight * chroma[pc]
        }
        return score
    }

    private fun smooth(votes: List<FrameVote>, window: Int): List<FrameVote> {
        if (votes.size < 2) return votes
        val out = ArrayList<FrameVote>(votes.size)
        val radius = window / 2
        for (i in votes.indices) {
            val counts = LinkedHashMap<String, Float>()
            for (j in (i - radius)..(i + radius)) {
                val v = votes.getOrNull(j) ?: continue
                val distance = kotlin.math.abs(i - j)
                val w = (radius + 1 - distance).toFloat()
                counts[v.name] = (counts[v.name] ?: 0f) + v.score * w
            }
            val winner = counts.maxByOrNull { it.value }?.key ?: votes[i].name
            out += votes[i].copy(name = winner)
        }
        return out
    }

    private fun merge(votes: List<FrameVote>, flushTail: Boolean): List<ChordSegment> {
        if (votes.isEmpty()) return emptyList()
        val segments = ArrayList<ChordSegment>()
        var currentName = votes.first().name
        var startSec = votes.first().centerSec
        var lastSec = votes.first().centerSec
        fun flush(endSec: Double) {
            val startMs = max(0.0, startSec - frameDurationSecEstimate()).times(1000).toLong()
            val endMs = max(startMs + 1, (endSec * 1000).toLong())
            val seg = ChordSegment(startMs = startMs, endMs = endMs, name = currentName)
            val last = segments.lastOrNull()
            if (last != null && last.name == seg.name) {
                segments[segments.lastIndex] = last.copy(endMs = seg.endMs)
            } else {
                segments += seg
            }
        }
        for (i in 1 until votes.size) {
            val v = votes[i]
            if (v.name == currentName) {
                lastSec = v.centerSec
            } else {
                flush(lastSec)
                currentName = v.name
                startSec = v.centerSec
                lastSec = v.centerSec
            }
        }
        if (flushTail) {
            flush(lastSec + frameDurationSecEstimate())
        } else if (votes.size > 1) {
            flush(lastSec)
        }
        // Drop very short segments by merging into previous/next where possible.
        return coalesceShort(segments, allowSingle = true)
    }

    private fun frameDurationSecEstimate(): Double = frameSize / 44100.0

    private fun coalesceShort(input: List<ChordSegment>, allowSingle: Boolean): List<ChordSegment> {
        if (input.isEmpty()) return input
        val out = ArrayList<ChordSegment>()
        for (seg in input) {
            val duration = seg.endMs - seg.startMs
            val prev = out.lastOrNull()
            if (duration < MIN_SEGMENT_MS && prev != null) {
                out[out.lastIndex] = prev.copy(endMs = seg.endMs)
            } else if (duration < MIN_SEGMENT_MS && out.isEmpty()) {
                // keep; may merge with next
                out += seg
            } else {
                out += seg
            }
        }
        // Second pass merges a tiny leading segment into following.
        if (out.size >= 2 && out[0].endMs - out[0].startMs < MIN_SEGMENT_MS) {
            val first = out.removeAt(0)
            out[0] = out[0].copy(startMs = first.startMs)
        }
        return out.filter { it.endMs - it.startMs >= MIN_SEGMENT_MS || (allowSingle && out.size == 1) }
    }

    internal data class FrameVote(
        val centerSec: Double,
        val name: String,
        val score: Float,
    )

    companion object {
        private const val DEFAULT_FRAME_SIZE = 4096
        private const val DEFAULT_HOP_SIZE = 2048
        private const val MIN_FREQ = 55.0
        private const val MAX_FREQ = 2000.0
        private const val MIN_ENERGY = 0.05f
        private const val MIN_SCORE = 0.22f
        private const val MIN_SEGMENT_MS = 600L
        private val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        private val MAJOR_INTERVALS = intArrayOf(0, 4, 7)
        private val MINOR_INTERVALS = intArrayOf(0, 3, 7)
    }
}
