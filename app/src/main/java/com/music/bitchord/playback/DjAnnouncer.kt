package com.music.bitchord.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * DJ AI: a radio presenter that introduces the next track out loud.
 *
 * When a track changes by itself or by pressing next, the music pauses
 * for a moment while Android's built-in [TextToSpeech] says
 * "Selanjutnya: <judul> oleh <artis>", then the track starts. No new
 * dependency, no network, no account — the voice is the device's own,
 * in the device's language.
 *
 * Only the *next* track is announced, never the one the listener just
 * picked: a track change that rebuilds the queue (tapping a song, a
 * radio, a playlist) arrives as PLAYLIST_CHANGED and is skipped, and
 * the first track of a session is skipped too. A crossfaded advance is
 * skipped as well — the incoming track is already audible, so pausing
 * for an announcement would cut into it.
 */
object DjAnnouncer {

    private const val UTTERANCE_ID = "dj-announcer-next"

    /** Longest an announcement may hold the music before it comes back on its own. */
    private const val RESUME_TIMEOUT_MS = 15_000L

    private var tts: TextToSpeech? = null
    private var ready = false
    private var appContext: Context? = null

    /** The last track seen, so a repeat of the same song is never announced twice. */
    private var lastMediaId: String? = null

    /** The track the music was paused for, if an announcement is in flight. */
    private var pausedMediaId: String? = null
    private var pendingPlayer: WeakReference<ExoPlayer>? = null
    private var resumeRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Creates the engine on first use; its init callback is asynchronous, so the first track change may pass unannounced. */
    fun ensureInitialized(context: Context) {
        if (tts != null) return
        appContext = context.applicationContext
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                val engine = tts ?: return@TextToSpeech
                // The device's language: the announcement template follows
                // the app's locale, so the voice should follow it too.
                engine.language = Locale.getDefault()
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = resumeAfterAnnouncement()
                    override fun onError(utteranceId: String?) = resumeAfterAnnouncement()
                    override fun onError(utteranceId: String?, errorCode: Int) = resumeAfterAnnouncement()
                })
            }
        }
    }

    /**
     * The track-change hook, called from the playback service when a
     * track becomes current. Decides whether this change deserves an
     * introduction, and speaks it.
     */
    fun maybeAnnounce(
        context: Context,
        player: ExoPlayer,
        song: Song?,
        reason: Int,
        alreadyAudible: Boolean,
    ) {
        val mediaId = song?.videoId
        val previous = lastMediaId
        lastMediaId = mediaId
        if (!AppSettings.djAnnouncerEnabled.value) return
        if (song == null || mediaId.isNullOrBlank()) return
        if (song.title.isBlank()) return
        if (alreadyAudible) return
        if (!player.isPlaying) return
        // AUTO is the queue moving on by itself; SEEK is next/previous.
        // PLAYLIST_CHANGED is the listener picking a new song or queue,
        // which is not a "next track" — and a repeat is the same song.
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
            reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        ) return
        if (mediaId == previous) return
        ensureInitialized(context)
        if (!ready) return
        announce(player, song)
    }

    private fun announce(player: ExoPlayer, song: Song) {
        val context = appContext ?: return
        val engine = tts ?: return
        cancelPendingResume()
        engine.setSpeechRate(AppSettings.djSpeechRate.value)
        engine.setPitch(AppSettings.djPitch.value)
        // Some tracks carry no artist — "oleh" with nothing after it
        // sounds broken, so those are introduced by title alone.
        val text = if (song.artist.isBlank()) {
            context.getString(R.string.dj_announce_next_title_only, song.title)
        } else {
            context.getString(R.string.dj_announce_next, song.title, song.artist)
        }
        // The track is paused for the length of the introduction only, so
        // the voice never talks over the music and never cuts a song short.
        player.pause()
        pausedMediaId = song.videoId
        pendingPlayer = WeakReference(player)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        // Safety net: if the engine never reports back, the music comes
        // back on its own rather than sitting paused.
        resumeRunnable = Runnable { resumeAfterAnnouncement() }.also {
            mainHandler.postDelayed(it, RESUME_TIMEOUT_MS)
        }
    }

    private fun resumeAfterAnnouncement() {
        mainHandler.post {
            cancelPendingResume()
            val player = pendingPlayer?.get()
            pendingPlayer = null
            val mediaId = pausedMediaId
            pausedMediaId = null
            // Only resume when the listener hasn't already taken over:
            // playWhenReady true means they pressed play mid-announcement,
            // and a different media id means the queue moved on without us.
            if (player != null && mediaId != null &&
                !player.playWhenReady && player.currentMediaItem?.mediaId == mediaId
            ) {
                player.play()
            }
        }
    }

    private fun cancelPendingResume() {
        resumeRunnable?.let { mainHandler.removeCallbacks(it) }
        resumeRunnable = null
    }

    /** Releases the engine. Called when the playback service is destroyed. */
    fun shutdown() {
        cancelPendingResume()
        pendingPlayer = null
        pausedMediaId = null
        lastMediaId = null
        tts?.shutdown()
        tts = null
        ready = false
        appContext = null
    }
}
