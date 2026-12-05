package com.music.bitchord.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the player gets its lyrics.
 *
 * Sources tried in [order] — the user's own priority list in Settings,
 * defaulting to [LyricsSource.offered]; a [hidden][LyricsSource.hidden] one is
 * never asked, whatever the saved settings say:
 *
 *  - [LrcRed] — Apple Music TTML filed by ISRC, and the catalogue
 *    [BiniLyrics] itself answers from.
 *  - [BetterLyrics] and [BiniLyrics] — Apple Music TTML,
 *    per-syllable, from independent hosts so one having a bad day
 *    doesn't cost the timing.
 *  - [LyricsPlus] — the YouLy+ backend; finest timing of the lot, flakiest hosting.
 *  - [SimpMusicLyrics] — keyed on the video id, so it can't fetch the wrong edit.
 *  - [Unison] — contributed rather than licensed; thin, and occasionally the
 *    only place a track exists.
 *  - [LrcLib], [KuGou] — line-synced only, but between them
 *    almost always up, and [KuGou] carries a lot that the others don't.
 *
 * Every enabled source is asked *at the same time*, but their answers are
 * taken in [order]: the loop awaits them one at a time in that sequence, so a
 * lower-priority source finishing first never preempts one still pending
 * ahead of it. Asked one after another instead, a miss on each source would
 * cost its own round trip before the next was even tried, and a track with no
 * lyrics anywhere would spend the best part of a minute finding that out with
 * eight of them. Run together, a miss costs whatever the slowest one needed
 * to still be waited on took.
 *
 * A word-timed answer wins outright. Failing that, a line-timed one is taken
 * from the highest-priority source that had it — better a whole line lighting
 * up in sync than the right animation on lyrics that don't exist.
 *
 * ### Matching on the recording
 *
 * Everything above matches a *name*, and a name is ambiguous in a way that
 * matters: a single and its album cut share a title, an artist and very nearly
 * a length, and routinely differ in the words. An ISRC names one recording and
 * settles it. Two sources accept one — [BiniLyrics] and [LyricsPlus] — and
 * [BiniLyrics] is also the one that hands them out, reporting the ISRC of
 * whatever its own search matched.
 *
 * So the recording is settled *before* anybody is asked for words: one small
 * search against [BiniLyrics], whose answer is a name every other source can
 * use. It costs a round trip at the head of the lookup, which is why it is
 * capped at [IDENTIFY_TIMEOUT_MS] and why its result is kept against the video
 * id — a track asked about twice pays for this once. A downloaded or local file
 * can skip it entirely: its own tags name the recording, which is what the
 * [isrc] parameter is for.
 *
 * Only run when the user has [LyricsSource.BINI_LYRICS] enabled. It is a
 * request to a third party like any other, and a source somebody has turned off
 * is a source this app does not contact — not even for something it would only
 * use to help the sources they left on.
 */
object LyricsRepository {

    /** Lyrics, and which source they turned out to come from. */
    data class Result(
        val source: LyricsSource,
        val lines: List<LyricLine>,
        /** What the provider says these words are for, where it says anything. */
        val claimedTitle: String? = null,
        val claimedArtist: String? = null,
        /** Milliseconds, as the provider published it; null when it did not say. */
        val claimedDurationMs: Long? = null,
        /**
         * The best answer available, but no check vouched for it: every
         * provider either missed or was rejected by [LyricsValidator], so
         * this one is shown with a "possibly mismatched" badge and the
         * provider picker left open to switch away from it.
         */
        val possiblyMismatched: Boolean = false,
    )

    /**
     * [sources] is the user's pick from Settings; anything not in it is not
     * contacted at all. An empty set means no lyrics, which is the same answer
     * as switching the feature off. [order] is tried first-to-last; a source
     * missing from it (an upgrade that added one after the order was last
     * saved) falls in after everything named, in [LyricsSource]'s own order.
     *
     * [prioritizeSyllableSync] decides what happens once *something* has come
     * back: off, the highest-priority source's own answer is taken as-is,
     * word-synced or not — priority is priority, and second-guessing it with
     * more network calls after it has already answered is not what "first"
     * was supposed to mean. On, a merely line-synced answer is kept only as a
     * fallback, and the search keeps going through the rest of [order] for a
     * word-synced one, taking the top-priority source that has one.
     */
    suspend fun lyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        isrc: String? = null,
        /** Called from the provider job itself, including for lazily-started providers. */
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        /**
         * Reports a completed provider attempt. A null result is a genuine miss;
         * a cancelled race loser is deliberately not reported as one.
         */
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        /** Lets callers turn a cancelled race loser back into "not fetched". */
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
        /**
         * A music video's picture, not just its audio. Its id names the video,
         * its runtime includes visual intros and outros, and neither is what
         * the audio catalogues filed the song under — so when the video-keyed
         * lookups miss, a second pass searches the audio catalogues by
         * title and artist with no duration to compare against.
         */
        isVideo: Boolean = false,
    ): Result? = coroutineScope {
        val first = attempt(
            videoId, title, artist, durationMs, album, sources, order,
            prioritizeSyllableSync, isrc, onSourceStarted, onSourceResult,
            onSourceCancelled, isVideo,
        )
        if (first != null || !isVideo) return@coroutineScope first
        // The video's own id found nothing anywhere, and the audio catalogues
        // were asked with a runtime the video does not share with its audio.
        // Ask them again by name alone: the video-keyed sources already
        // missed, and a duration of zero tells the rest not to rank on one.
        attempt(
            videoId, title, artist, 0L, album, sources, order,
            prioritizeSyllableSync, isrc, onSourceStarted, onSourceResult,
            onSourceCancelled, isVideo, excludeVideoIdSources = true,
        )
    }

    /**
     * One race over the enabled sources, in [order], with the winner chosen
     * by [pick]. Sources this video id already had rejected in this session
     * are not asked again — a provider that answered wrong once answers
     * wrong again, and re-asking it only costs the round trip.
     */
    private suspend fun CoroutineScope.attempt(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sources: Set<LyricsSource>,
        order: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
        isrc: String?,
        onSourceStarted: ((LyricsSource) -> Unit)?,
        onSourceResult: ((LyricsSource, Result?) -> Unit)?,
        onSourceCancelled: ((LyricsSource) -> Unit)?,
        isVideo: Boolean,
        excludeVideoIdSources: Boolean = false,
    ): Result? {
        val rejected = rejectedFor(videoId)
        val sequence = (order + LyricsSource.offered)
            .distinct()
            .filter { it in sources && !it.hidden && it !in rejected }
            .let { list ->
                if (excludeVideoIdSources) list.filterNot { it in VIDEO_ID_SOURCES } else list
            }

        // Every source but [SimpMusicLyrics] is asked for a name, and
        // YouTube's is not the name anyone catalogued. Cleaned once, here,
        // rather than by whichever source thought to do it for itself.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        // Settled before anyone is asked for words, so every source that can
        // name the recording does. What the caller knows beats what we worked
        // out last time, and both beat asking again.
        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[videoId]
        val hit = if (known == null) {
            identify(videoId, searchTitle, searchArtist, durationMs, album, sequence)
        } else {
            null
        }
        val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
        val documents = SharedDocuments(this)

        // Genius is a plain text web scraper. To preserve bandwidth and avoid rate-limiting,
        // it starts lazily and is only contacted if all higher-priority synced sources miss.
        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT
            source to async(Dispatchers.IO, start = startMode) {
                onSourceStarted?.invoke(source)
                try {
                    val found = fetch(
                        source,
                        videoId,
                        searchTitle,
                        searchArtist,
                        durationMs,
                        album,
                        recording,
                        hit,
                        documents::get,
                    )?.let { result(source, it) }
                    onSourceResult?.invoke(source, found)
                    found
                } catch (cancelled: CancellationException) {
                    onSourceCancelled?.invoke(source)
                    throw cancelled
                } catch (_: Exception) {
                    onSourceResult?.invoke(source, null)
                    null
                }
            }
        }

        try {
            return pick(
                racing.map { (source, job) -> source to suspend { job.await() } },
                prioritizeSyllableSync,
                title = searchTitle,
                artist = searchArtist,
                durationMs = durationMs,
                isVideo = isVideo,
                videoId = videoId,
            )
        } finally {
            // Whoever lost the race is no longer worth waiting on, and
            // coroutineScope will not return while they are still running.
            racing.forEach { it.second.cancel() }
            documents.cancel()
        }
    }

    /**
     * The first word-synced result in [racing] order; failing that, the first
     * line-synced one; failing that, the first plain one. Without
     * [prioritizeSyllableSync], the first timed result wins outright.
     *
     * Plain and line-synced are kept apart: a plain result that happened to
     * arrive first must not shadow a line-synced one further down the order.
     *
     * Every answer is checked by [LyricsValidator] before it is used: a
     * fragment, a wrong-length match or a recording the provider itself
     * names differently is rejected and the search moves on to the next
     * provider. A rejection is remembered against [videoId] for the session,
     * so the same provider is not re-asked for the same track. When nothing
     * passes, the best rejected answer is still returned — with
     * [Result.possiblyMismatched] set, so the player can say so — because
     * flagged lyrics the listener can switch away from beat a blank panel.
     *
     * A word-sync claim only wins outright when at least half its lines
     * actually carry words; a mostly-untimed answer that happens to time
     * one line is treated as line-synced.
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, suspend () -> Result?>>,
        prioritizeSyllableSync: Boolean,
        title: String = "",
        artist: String = "",
        durationMs: Long = 0L,
        isVideo: Boolean = false,
        videoId: String = "",
    ): Result? {
        var lineSynced: Result? = null
        var plain: Result? = null
        var rejectedLineSynced: Result? = null
        var rejectedPlain: Result? = null
        for ((source, await) in racing) {
            // If we already found a line-synced or better result, skip Genius completely
            if ((lineSynced ?: plain) != null && source == LyricsSource.GENIUS) continue

            val found = runCatching { await() }.getOrNull() ?: continue
            when (LyricsValidator.validate(found.lines, durationMs, found.claimedTitle, found.claimedArtist, title, artist, isVideo)) {
                is LyricsValidator.Verdict.Accepted -> Unit
                is LyricsValidator.Verdict.Rejected -> {
                    rememberRejected(videoId, source)
                    if (found.lines.any { it.timeMs > 0 }) {
                        if (rejectedLineSynced == null) rejectedLineSynced = found
                    } else if (rejectedPlain == null) {
                        rejectedPlain = found
                    }
                    continue
                }
            }
            if (found.lines.any { it.isWordSynced } && LyricsValidator.wordSyncClaimHolds(found.lines)) return found
            if (found.lines.any { it.timeMs > 0 }) {
                if (!prioritizeSyllableSync) return found
                if (lineSynced == null) lineSynced = found
            } else if (plain == null) {
                plain = found
            }
        }
        return lineSynced ?: plain ?: (rejectedLineSynced ?: rejectedPlain)?.copy(possiblyMismatched = true)
    }

    private suspend fun fetch(
        source: LyricsSource,
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
        /** What [identify] already found, where it ran; saves a second search. */
        hit: BiniLyrics.Hit?,
        /** Fetches a document once per lookup, however many sources want it. */
        get: suspend (String) -> String?,
    ): Fetched? {
        val found = when (source) {
            LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc, get)
                ?.let { Fetched(it.lines, it.title, it.artist, it.durationMs) }
            LyricsSource.BETTER_LYRICS -> BetterLyrics.lyrics(title, artist, durationMs, album)
                ?.let(::Fetched)
            LyricsSource.BETTER_LYRICS_PORTATO -> BetterLyrics.portato(title, artist, durationMs, album)
                ?.let(::Fetched)
            LyricsSource.LYRICS_PLUS -> LyricsPlus.lyrics(title, artist, durationMs, album, isrc)
                ?.let(::Fetched)
            LyricsSource.BINI_LYRICS ->
                (hit?.let { BiniLyrics.lyricsFor(it, get) }
                    ?: BiniLyrics.lyrics(title, artist, durationMs, album, isrc, get))
                    ?.also { remember(videoId, it.isrc) }
                    ?.let { Fetched(it.lines, it.title, it.artist, it.durationMs) }
            LyricsSource.UNISON -> Unison.lyrics(title, artist, durationMs, album)
                ?.let(::Fetched)
            LyricsSource.SIMP_MUSIC -> SimpMusicLyrics.lyrics(videoId, durationMs)
                ?.let(::Fetched)
            LyricsSource.YOUTUBE_TRANSCRIPT -> YouTubeTranscriptLyrics.lyrics(videoId)
                ?.let(::Fetched)
            LyricsSource.YOUTUBE_MUSIC -> YouTubeMusicLyrics.lyrics(videoId)
                ?.let(::Fetched)
            LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
                ?.let { Fetched(it.lines, it.title, it.artist, it.durationMs) }
            LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
                ?.let(::Fetched)
            LyricsSource.MEGALOBIZ -> Megalobiz.lyrics(title, artist)
                ?.let(::Fetched)
            LyricsSource.GENIUS -> Genius.lyrics(title, artist)
                ?.let(::Fetched)
        }
        // An instrumental's "pure music, please enjoy" is no lyrics, whoever relays it.
        return found?.takeUnless { KuGou.isInstrumentalNotice(it.lines) }
    }

    /** One provider's answer: its lines, and what it says they are for. */
    private data class Fetched(
        val lines: List<LyricLine>,
        val title: String? = null,
        val artist: String? = null,
        val durationMs: Long? = null,
    )

    /**
     * Whichever source won, its lines get the same last pass: the answering
     * vocal split off the lead so it can be drawn under it. Done here rather
     * than in each parser because most of them write it as a bracket and only
     * [TtmlLyrics] knows it structurally — [withBackgroundVocals] leaves that
     * one's own split alone.
     */
    private fun result(source: LyricsSource, fetched: Fetched) =
        Result(
            source,
            fetched.lines.withBackgroundVocals(),
            claimedTitle = fetched.title,
            claimedArtist = fetched.artist,
            claimedDurationMs = fetched.durationMs,
        )

    /**
     * Longest the lookup will wait to find out which recording this is.
     *
     * Short on purpose. Knowing the recording makes every match better, but not
     * knowing it only puts things back where they were a release ago, and a
     * lyrics panel sitting empty because one host is having a slow morning is a
     * worse failure than a fuzzy match.
     */
    private const val IDENTIFY_TIMEOUT_MS = 2_500L

    /**
     * The one request made before the race: which recording is this?
     *
     * Skipped entirely when the source that answers it is switched off, and
     * given up on rather than waited out — see [IDENTIFY_TIMEOUT_MS]. What it
     * finds is remembered, so a track pays for this once rather than once per
     * lookup, and the hit is handed back so [BiniLyrics] need not search twice.
     */
    private suspend fun identify(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sequence: List<LyricsSource>,
    ): BiniLyrics.Hit? {
        if (LyricsSource.BINI_LYRICS !in sequence) return null
        val hit = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
            runCatching { BiniLyrics.identify(title, artist, durationMs, album) }.getOrNull()
        }
        if (hit == null) return null
        remember(videoId, hit.isrc)
        return hit
    }

    /** How many recordings to keep in hand; see [isrcs]. */
    private const val REMEMBERED = 100

    /**
     * The recording behind a video id, once something has worked it out.
     *
     * Bounded, least-recently-used, and in memory only. This is a shortcut,
     * not a store: losing it costs one fuzzy match, which is what every lookup
     * did before any of this, and keeping it on disk would mean keeping a
     * wrong answer on disk too.
     */
    private val isrcs: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
        },
    )

    private fun remember(videoId: String, isrc: String?) {
        if (isrc.isNullOrBlank() || videoId.isEmpty()) return
        isrcs.put(videoId, isrc)
    }

    /**
     * The sources asked for a video id that asked for words keyed on that id
     * alone. They are the ones a music video's second pass — title and artist
     * against the audio catalogues — has already seen miss.
     */
    private val VIDEO_ID_SOURCES = setOf(
        LyricsSource.SIMP_MUSIC,
        LyricsSource.YOUTUBE_TRANSCRIPT,
        LyricsSource.YOUTUBE_MUSIC,
    )

    /**
     * Providers whose answer for a video id [LyricsValidator] rejected, this
     * session only. In memory like [isrcs], and for the same reason: a
     * rejection kept on disk would keep a wrong answer wrong after the
     * provider fixed its catalogue, and losing it costs one round trip.
     */
    private val rejectedSources: MutableMap<String, MutableSet<LyricsSource>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, MutableSet<LyricsSource>>(REMEMBERED, 0.75f, true) {
                override fun removeEldestEntry(eldest: Map.Entry<String, MutableSet<LyricsSource>>) =
                    size > REMEMBERED
            },
        )

    private fun rememberRejected(videoId: String, source: LyricsSource) {
        if (videoId.isEmpty()) return
        rejectedSources.getOrPut(videoId) { Collections.synchronizedSet(mutableSetOf()) } += source
    }

    private fun rejectedFor(videoId: String): Set<LyricsSource> =
        rejectedSources[videoId]?.toSet() ?: emptySet()

    /**
     * Documents fetched during one lookup, by URL, so two sources after the
     * same file make one request between them. That is the ordinary case, not
     * an edge: [BiniLyrics]' search answers with an [LrcRed] URL, and [LrcRed],
     * handed the ISRC that search found, asks for exactly that URL too.
     *
     * Each download runs in the lookup's own scope rather than the asking
     * source's, so the source that started it losing the race doesn't take
     * the other one's copy down with it; [cancel] ends whatever is left.
     */
    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) { scope.async(Dispatchers.IO) { lyricsGet(url) } }.await()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
