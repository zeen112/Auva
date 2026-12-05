package com.music.bitchord.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class LyricsPickTest {

    private fun result(source: LyricsSource, timeMs: Long) =
        LyricsRepository.Result(source, listOf(LyricLine(timeMs = timeMs, text = "line")))

    private fun lines(vararg timedTexts: Pair<Long, String>) =
        timedTexts.map { (timeMs, text) -> LyricLine(timeMs = timeMs, text = text) }

    /** Three solid minutes of a four-minute song, ending where the song does. */
    private fun goodLines() = lines(
        0L to "first line of the song",
        60_000L to "second line of the song",
        120_000L to "third line of the song",
        180_000L to "fourth line of the song",
    )

    @Test
    fun `plain lyrics found first do not shadow line-synced ones when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) },
                LyricsSource.LRCLIB to suspend { result(LyricsSource.LRCLIB, 1_000L) },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `plain lyrics are still the answer when nothing is timed`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) }),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.YOUTUBE_MUSIC, picked?.source)
    }

    @Test
    fun `a duration mismatch is rejected and the next provider wins`() = runBlocking {
        // Four lines that end a minute in, offered for a four-minute song:
        // a different edit, not this recording.
        val short = lines(
            0L to "first line of the song",
            20_000L to "second line of the song",
            40_000L to "third line of the song",
            55_000L to "fourth line of the song",
        )
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend {
                    LyricsRepository.Result(LyricsSource.LRCLIB, short)
                },
                LyricsSource.KUGOU to suspend {
                    LyricsRepository.Result(LyricsSource.KUGOU, goodLines())
                },
            ),
            prioritizeSyllableSync = false,
            title = "Song",
            artist = "Singer",
            durationMs = 180_000L,
        )

        assertEquals(LyricsSource.KUGOU, picked?.source)
        assertFalse(picked?.possiblyMismatched ?: true)
    }

    @Test
    fun `a two-line fragment is rejected for a long song`() = runBlocking {
        val fragment = lines(0L to "one line", 30_000L to "two lines")
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend {
                    LyricsRepository.Result(LyricsSource.LRCLIB, fragment)
                },
                LyricsSource.KUGOU to suspend {
                    LyricsRepository.Result(LyricsSource.KUGOU, goodLines())
                },
            ),
            prioritizeSyllableSync = false,
            title = "Song",
            artist = "Singer",
            durationMs = 180_000L,
        )

        assertEquals(LyricsSource.KUGOU, picked?.source)
    }

    @Test
    fun `a provider naming a different recording is rejected`() = runBlocking {
        val wrongSong = LyricsRepository.Result(
            LyricsSource.LRCLIB, goodLines(),
            claimedTitle = "Completely Different Title", claimedArtist = "Someone Else",
        )
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend { wrongSong },
                LyricsSource.KUGOU to suspend {
                    LyricsRepository.Result(LyricsSource.KUGOU, goodLines())
                },
            ),
            prioritizeSyllableSync = false,
            title = "Song",
            artist = "Singer",
            durationMs = 180_000L,
        )

        assertEquals(LyricsSource.KUGOU, picked?.source)
    }

    @Test
    fun `when every provider is rejected the best is still returned, flagged`() = runBlocking {
        val short = lines(
            0L to "first line of the song",
            20_000L to "second line of the song",
            40_000L to "third line of the song",
            55_000L to "fourth line of the song",
        )
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend {
                    LyricsRepository.Result(LyricsSource.LRCLIB, short)
                },
            ),
            prioritizeSyllableSync = false,
            title = "Song",
            artist = "Singer",
            durationMs = 180_000L,
        )

        assertNotNull(picked)
        assertEquals(LyricsSource.LRCLIB, picked.source)
        assertTrue(picked.possiblyMismatched)
    }

    @Test
    fun `a thin word-sync claim does not win outright over genuine word timing`() = runBlocking {
        val word = LyricWord(startMs = 0L, endMs = 1_000L, text = "first")
        // One timed line out of four: a line-synced answer that happens to
        // time a single word, not a word-synced one.
        val thinClaim = listOf(
            LyricLine(timeMs = 0L, text = "first line here", words = listOf(word)),
            LyricLine(timeMs = 60_000L, text = "second line here"),
            LyricLine(timeMs = 120_000L, text = "third line here"),
            LyricLine(timeMs = 180_000L, text = "fourth line here"),
        )
        val genuine = goodLines().map {
            LyricLine(timeMs = it.timeMs, text = it.text, words = listOf(word))
        }
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend {
                    LyricsRepository.Result(LyricsSource.LRCLIB, thinClaim)
                },
                LyricsSource.BINI_LYRICS to suspend {
                    LyricsRepository.Result(LyricsSource.BINI_LYRICS, genuine)
                },
            ),
            prioritizeSyllableSync = true,
            title = "Song",
            artist = "Singer",
            durationMs = 180_000L,
        )

        assertEquals(LyricsSource.BINI_LYRICS, picked?.source)
    }

    @Test
    fun `a video skips the duration check its runtime cannot pass`() = runBlocking {
        // Lines for the three-minute audio, offered against a four-minute
        // video: the intro and outro pad the runtime, not the song.
        val audioLines = lines(
            0L to "first line of the song",
            60_000L to "second line of the song",
            120_000L to "third line of the song",
            170_000L to "fourth line of the song",
        )
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend {
                    LyricsRepository.Result(LyricsSource.LRCLIB, audioLines)
                },
            ),
            prioritizeSyllableSync = false,
            title = "Song",
            artist = "Singer",
            durationMs = 240_000L,
            isVideo = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
        assertFalse(picked?.possiblyMismatched ?: true)
    }
}

class LyricsValidatorTest {

    private fun lines(vararg timedTexts: Pair<Long, String>) =
        timedTexts.map { (timeMs, text) -> LyricLine(timeMs = timeMs, text = text) }

    @Test
    fun `duration matches within tolerance, not past it`() {
        val lines = lines(0L to "one", 60_000L to "two", 175_000L to "three")
        assertTrue(LyricsValidator.durationMatches(lines, 180_000L))
        assertFalse(LyricsValidator.durationMatches(lines, 240_000L))
    }

    @Test
    fun `duration is unjudgeable without a duration`() {
        assertTrue(LyricsValidator.durationMatches(lines(0L to "one"), 0L))
    }

    @Test
    fun `long songs need lines and characters, short ones need a line`() {
        assertFalse(LyricsValidator.contentSufficient(lines(0L to "one", 30_000L to "two"), 240_000L))
        assertFalse(LyricsValidator.contentSufficient(lines(0L to "x"), 240_000L))
        assertTrue(
            LyricsValidator.contentSufficient(
                lines(0L to "first line of the song", 60_000L to "second line of the song", 120_000L to "third line of the song"),
                240_000L,
            ),
        )
        assertTrue(LyricsValidator.contentSufficient(lines(0L to "one short line"), 30_000L))
        assertFalse(LyricsValidator.contentSufficient(emptyList(), 240_000L))
    }

    @Test
    fun `metadata overlap accepts the same recording, refuses another`() {
        assertTrue(LyricsValidator.metadataMatches("Song Title", "Singer", "Song Title", "Singer"))
        assertTrue(LyricsValidator.metadataMatches("Song Title (From Film)", "Singer", "Song Title", "Singer"))
        assertFalse(LyricsValidator.metadataMatches("Other Title", "Singer", "Song Title", "Singer"))
        assertFalse(LyricsValidator.metadataMatches("Song Title", "Someone Else", "Song Title", "Singer"))
        // A provider that claims nothing is not punished for it.
        assertTrue(LyricsValidator.metadataMatches(null, null, "Song Title", "Singer"))
    }

    @Test
    fun `word-sync coverage is the share of lines carrying words`() {
        val word = LyricWord(startMs = 0L, endMs = 1_000L, text = "one")
        val lines = listOf(
            LyricLine(timeMs = 0L, text = "one", words = listOf(word)),
            LyricLine(timeMs = 10_000L, text = "two"),
        )
        assertEquals(0.5, LyricsValidator.wordSyncCoverage(lines))
        assertTrue(LyricsValidator.wordSyncClaimHolds(lines))
        assertFalse(LyricsValidator.wordSyncClaimHolds(lines.drop(1) + lines.take(1).map { it.copy(words = emptyList()) }))
    }
}
