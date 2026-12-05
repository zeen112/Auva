package com.music.bitchord.data.lyrics

/**
 * Whether a provider's answer is believable enough to sing along to.
 *
 * Everything above this matches a *name*, and a name is ambiguous: a single
 * and its album cut share a title, an artist and very nearly a length, and
 * routinely differ in the words. Before this, [LyricsRepository.pick] took
 * the highest-priority answer at face value, so a confident miss — the right
 * title from the wrong recording, a two-line fragment, a karaoke upload's
 * lyrics for the studio cut — scrolled in time with the right song, which is
 * worse than no lyrics at all: a miss is recoverable, wrong words are not.
 *
 * Four checks, each cheap enough to run on every answer, each skipped when
 * the evidence it needs is not there rather than failing closed:
 *
 *  - **Duration**: the last line's stamp plus the tail of the song it closes
 *    should land near the track's own length. A video's length is not its
 *    audio's — intros and outros pad it — so this check is skipped for
 *    videos, where it would only ever veto the right answer.
 *  - **Content**: a real song's lyrics are more than a fragment. Short
 *    answers are rejected for songs long enough to have words.
 *  - **Metadata**: where the provider says *which* recording its words are
 *    for, its title and artist have to overlap the ones being played.
 *    Providers that name nothing are not punished for it.
 *  - **Word-sync coverage**: a claim of word timing is only as good as the
 *    lines that actually carry words.
 *
 * Pure functions over the answer, so they are testable without a network:
 * see `LyricsValidatorTest` and `LyricsPickTest`.
 */
object LyricsValidator {

    /** What [validate] decided, and why, when it said no. */
    sealed interface Verdict {
        /** Usable as-is. */
        data object Accepted : Verdict

        /** Not usable; [reason] names the check that failed, for logging. */
        data class Rejected(val reason: String) : Verdict
    }

    /** How long a song's last line is allowed to run past its stamp. */
    private const val LINE_TAIL_MS = 5_000L

    /** A duration mismatch this large is a different recording, not a fade. */
    private const val DURATION_TOLERANCE_MS = 10_000L

    /** ...or this fraction of the track, whichever is wider. */
    private const val DURATION_TOLERANCE_FRACTION = 0.15

    /** A song longer than this is expected to have real lyrics, not a fragment. */
    private const val LONG_SONG_MS = 120_000L

    /** Fewer non-empty lines than this is a fragment, not a song. */
    private const val MIN_LINES = 3

    /** Fewer characters than this across the lines is a fragment, not a song. */
    private const val MIN_CHARS = 50

    /**
     * At least this share of the claimed title's words must appear in the
     * title being played, and likewise for the artist. Half, not all: a
     * catalogue that files "Song (From 'Film')" under its film still names
     * the same recording, and a title that is one word long has no half to
     * give — a single-word title has to match outright.
     */
    private const val MIN_TOKEN_OVERLAP = 0.5

    /** Below this share of timed lines, a word-synced claim is not one. */
    private const val MIN_WORD_SYNC_COVERAGE = 0.5

    fun validate(
        lines: List<LyricLine>,
        durationMs: Long,
        claimedTitle: String?,
        claimedArtist: String?,
        searchedTitle: String,
        searchedArtist: String,
        isVideo: Boolean,
    ): Verdict {
        if (!contentSufficient(lines, durationMs)) {
            return Verdict.Rejected("content: ${nonEmptyLines(lines).size} lines, ${totalChars(lines)} chars")
        }
        if (!isVideo && !durationMatches(lines, durationMs)) {
            return Verdict.Rejected("duration: last line ${lines.lastOrNull { it.text.isNotBlank() }?.timeMs} vs $durationMs")
        }
        if (!metadataMatches(claimedTitle, claimedArtist, searchedTitle, searchedArtist)) {
            return Verdict.Rejected("metadata: claimed '$claimedTitle' / '$claimedArtist'")
        }
        return Verdict.Accepted
    }

    /**
     * Whether the lines run about as long as the track.
     *
     * The last *sung* line's stamp plus [LINE_TAIL_MS] for the tail of the
     * song it closes, against the track length with the wider of ±10 seconds
     * or ±15%. Unjudgeable when either side is unknown — no duration, no
     * lines, or only gap lines — and unjudgeable is a pass, not a rejection:
     * a provider that cannot be checked is a provider the other checks
     * still get their say on.
     */
    fun durationMatches(lines: List<LyricLine>, durationMs: Long): Boolean {
        if (durationMs <= 0L) return true
        val last = lines.lastOrNull { it.text.isNotBlank() }?.timeMs ?: return true
        val tolerance = maxOf(DURATION_TOLERANCE_MS, (durationMs * DURATION_TOLERANCE_FRACTION).toLong())
        return kotlin.math.abs((last + LINE_TAIL_MS) - durationMs) <= tolerance
    }

    /**
     * Whether there are enough words here to be a song's lyrics.
     *
     * A song over two minutes with fewer than three non-empty lines, or
     * fewer than fifty characters in total, is a fragment — a chorus pasted
     * as the whole song, a provider's stub. Shorter songs only need one
     * non-empty line: a thirty-second jingle has no third verse to miss.
     */
    fun contentSufficient(lines: List<LyricLine>, durationMs: Long): Boolean {
        val nonEmpty = nonEmptyLines(lines)
        if (nonEmpty.isEmpty()) return false
        if (durationMs > LONG_SONG_MS) {
            return nonEmpty.size >= MIN_LINES && totalChars(lines) >= MIN_CHARS
        }
        return true
    }

    /**
     * Whether what the provider *says* it found is what was asked for.
     *
     * Token overlap on the title and, where both sides name one, the artist.
     * A provider that claims nothing passes: silence is not a disagreement.
     * A one-word title must match outright, since half of one word is no
     * test at all.
     */
    fun metadataMatches(
        claimedTitle: String?,
        claimedArtist: String?,
        searchedTitle: String,
        searchedArtist: String,
    ): Boolean {
        if (!claimedTitle.isNullOrBlank() && !overlaps(claimedTitle, searchedTitle)) return false
        if (!claimedArtist.isNullOrBlank() && !searchedArtist.isBlank() &&
            !overlaps(claimedArtist, searchedArtist)
        ) return false
        return true
    }

    /** The share of non-empty lines that carry word timings, 0 when there are none. */
    fun wordSyncCoverage(lines: List<LyricLine>): Double {
        val nonEmpty = nonEmptyLines(lines)
        if (nonEmpty.isEmpty()) return 0.0
        return nonEmpty.count { it.isWordSynced }.toDouble() / nonEmpty.size
    }

    /** Whether a word-synced claim holds up: at least half the lines timed. */
    fun wordSyncClaimHolds(lines: List<LyricLine>): Boolean =
        wordSyncCoverage(lines) >= MIN_WORD_SYNC_COVERAGE

    private fun nonEmptyLines(lines: List<LyricLine>): List<LyricLine> =
        lines.filter { it.text.isNotBlank() }

    private fun totalChars(lines: List<LyricLine>): Int =
        lines.sumOf { it.text.trim().length }

    /**
     * Whether at least half of [claimed]'s words appear in [searched], as
     * whole words. Accents folded, case folded, punctuation dropped, so
     * "ROSÉ" and "rose" are the same word and "Queensrÿche" does not contain
     * "Queen".
     */
    private fun overlaps(claimed: String, searched: String): Boolean {
        val claimedTokens = tokens(claimed)
        if (claimedTokens.isEmpty()) return true
        val searchedTokens = tokens(searched)
        if (searchedTokens.isEmpty()) return false
        if (claimedTokens.size == 1) return claimedTokens.single() in searchedTokens
        val shared = claimedTokens.count { it in searchedTokens }
        return shared.toDouble() / claimedTokens.size >= MIN_TOKEN_OVERLAP
    }

    private fun tokens(value: String): Set<String> =
        value.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotBlank() }
            .map(::foldAccents)
            .toSet()

    private fun foldAccents(word: String): String =
        java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
}
