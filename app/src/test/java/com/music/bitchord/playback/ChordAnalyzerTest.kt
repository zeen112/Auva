package com.music.bitchord.playback

import com.music.bitchord.playback.smart.ChordAnalyzer
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordAnalyzerTest {

    @Test
    fun detectsCMajorTriad() {
        val analyzer = ChordAnalyzer()
        val sampleRate = 44100
        val samples = synthChord(
            sampleRate = sampleRate,
            seconds = 3.0,
            freqs = listOf(261.63, 329.63, 392.00), // C4 E4 G4
        )
        analyzer.feed(samples, 0.0, sampleRate)
        val segments = analyzer.finish()
        assertTrue("expected C chord, got ${segments.map { it.name }}", segments.any { it.name == "C" })
    }

    @Test
    fun detectsAMinorTriad() {
        val analyzer = ChordAnalyzer()
        val sampleRate = 44100
        val samples = synthChord(
            sampleRate = sampleRate,
            seconds = 3.0,
            freqs = listOf(220.00, 261.63, 329.63), // A3 C4 E4
        )
        analyzer.feed(samples, 0.0, sampleRate)
        val segments = analyzer.finish()
        assertTrue("expected Am chord, got ${segments.map { it.name }}", segments.any { it.name == "Am" })
    }

    private fun synthChord(sampleRate: Int, seconds: Double, freqs: List<Double>): FloatArray {
        val n = (sampleRate * seconds).toInt()
        val out = FloatArray(n)
        val amp = 0.8f / freqs.size
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate
            var v = 0.0
            for (f in freqs) {
                v += sin(2.0 * PI * f * t)
            }
            out[i] = (v * amp).toFloat()
        }
        return out
    }
}
