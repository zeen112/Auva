package com.music.bitchord

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * The launch screen, and the app's only splash: the splash video centred
 * with a small margin, at 82% of full-bleed cover size.
 *
 * There used to be two splashes back to back — the SplashScreen API's static
 * Auva icon, held until the video's first frame, and then the video itself,
 * which opens with the same logo animation. The static icon is gone (the
 * system's cold-start frame is now a plain #121212 flash with no icon — see
 * `Theme.Auva.Splash`), so the video is the one splash the user sees.
 *
 * The video is ten seconds long, which is too long to sit through without a
 * way out — so any tap anywhere skips it. If the video fails to load, the
 * static icon is shown instead and the app carries on after a beat rather
 * than stalling on a black screen.
 *
 * The launcher aliases point here, not at [MainActivity]: the splash is the
 * front door, and deep links and widgets still open [MainActivity] directly
 * and skip it. A launcher tap while the app is already alive is not a cold
 * start — see the [isTaskRoot] guard — and goes straight to the live app
 * instead of replaying the video over it.
 */
class SplashActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private var wentNext = false
    private var paused = false
    private var goNextAttempts = 0
    private val handler = Handler(Looper.getMainLooper())
    private var fallbackView: ImageView? = null

    private val nextAttempt = Runnable { goNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The activity's own theme, not the splash one: the splash theme is
        // only the system's cold-start frame, and this activity is the video.
        setTheme(R.style.Theme_BitChord)
        super.onCreate(savedInstanceState)
        // Not a cold start: the app is already alive under this activity, so
        // finish at once and let it show instead of replaying the video over
        // an app that never went away.
        if (!isTaskRoot) {
            finish()
            return
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF121212.toInt())
            // Anywhere: the whole screen is a skip button.
            setOnClickListener { goNext() }
        }
        val surface = SurfaceView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        root.addView(surface)
        // The video is 9:16 (720x1280); the screen is usually taller than
        // that. A MATCH_PARENT surface lets the compositor stretch the
        // frame to fill the window — the pulled look. Size the surface to
        // the video's aspect and let it cover the window instead:
        // centreCrop by geometry, so the frame is never distorted whatever
        // the screen. This runs during the first layout, before the first
        // frame is drawn.
        root.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                val width = root.width
                val height = root.height
                if (width <= 0 || height <= 0) return
                // Cover scale, then slightly smaller: the video sits centred
                // with a #121212 margin around it instead of filling the
                // whole window edge to edge. Both dimensions scale by the
                // same factor, so the aspect ratio is never distorted.
                val scale = maxOf(
                    width / VIDEO_WIDTH.toFloat(),
                    height / VIDEO_HEIGHT.toFloat(),
                ) * VIDEO_SCALE
                surface.layoutParams = FrameLayout.LayoutParams(
                    (VIDEO_WIDTH * scale).toInt(),
                    (VIDEO_HEIGHT * scale).toInt(),
                    Gravity.CENTER,
                )
            }
        })

        // Shown only if the video fails: the app icon, centred on the same
        // #121212, rather than a black screen.
        val fallback = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                dp(144),
                dp(144),
                Gravity.CENTER,
            )
        }
        fallbackView = fallback
        root.addView(fallback)

        setContentView(root)

        // Ten seconds plus a margin: the video's own end fires first, this is
        // only for a player that neither plays nor errors.
        handler.postDelayed(nextAttempt, SAFETY_TIMEOUT_MS)

        runCatching {
            val exoPlayer = ExoPlayer.Builder(this).build()
            player = exoPlayer
            // CentreCrop at the player level as well as by the surface's
            // geometry above: the frame is cropped to fill, never stretched to
            // fit — no fitXY-style distortion whatever the screen.
            exoPlayer.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            exoPlayer.setVideoSurfaceView(surface)
            exoPlayer.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) goNext()
                }

                override fun onPlayerError(error: PlaybackException) {
                    // The video can't play: fall back to the static icon rather
                    // than a black screen, then carry on.
                    exoPlayer.stop()
                    showFallback()
                    scheduleNext(FALLBACK_HOLD_MS)
                }
            })
            exoPlayer.setMediaItem(MediaItem.fromUri(ASSET_URI))
            exoPlayer.prepare()
            exoPlayer.play()
        }.onFailure {
            showFallback()
            scheduleNext(FALLBACK_HOLD_MS)
        }
    }

    override fun onPause() {
        super.onPause()
        // Never finish here: pausing is also what happens for an instant
        // when the main screen starts, and finishing on any pause meant a
        // hiccup in that handoff — or an incoming call, the screen going
        // off, any transient pause — could leave the app with no activity
        // at all. Pause the video instead, and stop the safety timeout and
        // any pending retry so neither can start the main screen while the
        // app is in the background; onResume puts both back.
        paused = true
        player?.pause()
        handler.removeCallbacks(nextAttempt)
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        paused = false
        if (!wentNext) {
            player?.play()
            scheduleNext(if (goNextAttempts > 0) RETRY_DELAY_MS else SAFETY_TIMEOUT_MS)
        }
    }

    override fun onDestroy() {
        paused = true
        handler.removeCallbacks(nextAttempt)
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun goNext() {
        if (wentNext || isFinishing) return
        handler.removeCallbacks(nextAttempt)
        // Android 10+ refuses an activity start from the background without
        // throwing, which made the old code believe it had succeeded and
        // finish the splash into an empty task. Wait for the foreground.
        if (paused) {
            scheduleNext(RETRY_DELAY_MS)
            return
        }
        goNextAttempts++
        val intent = Intent(this, MainActivity::class.java)
        // Starting the main screen must never silently fail: if the start
        // throws, the splash used to finish anyway and the app simply
        // vanished. Retry once with NEW_TASK; if that also fails, stay on
        // the fallback view and try again a few times instead of closing
        // — a tap retries by hand after the attempts run out.
        val started = runCatching { startActivity(intent) }.isSuccess ||
            runCatching {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        if (started) {
            wentNext = true
            finish()
        } else {
            showFallback()
            scheduleNext(RETRY_DELAY_MS)
        }
    }

    private fun showFallback() {
        fallbackView?.visibility = View.VISIBLE
    }

    private fun scheduleNext(delayMs: Long) {
        if (wentNext || isFinishing || paused) return
        if (delayMs == RETRY_DELAY_MS && goNextAttempts >= MAX_GO_NEXT_ATTEMPTS) return
        handler.removeCallbacks(nextAttempt)
        handler.postDelayed(nextAttempt, delayMs)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val ASSET_URI = "asset:///splash.mp4"
        const val SAFETY_TIMEOUT_MS = 12_000L
        const val FALLBACK_HOLD_MS = 1_200L
        const val RETRY_DELAY_MS = 1_500L
        const val MAX_GO_NEXT_ATTEMPTS = 5
        /** How much of the full-bleed cover size the video is shown at (82%). */
        const val VIDEO_SCALE = 0.82f
        /** The video's own size: 9:16 — see the surface sizing in [onCreate]. */
        const val VIDEO_WIDTH = 720
        const val VIDEO_HEIGHT = 1280
    }
}
