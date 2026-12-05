package com.music.bitchord

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * The launch screen: the system's static Auva icon on #121212 (see
 * `Theme.Auva.Splash`), then the splash video full screen.
 *
 * The video is ten seconds long, which is too long to sit through without a
 * way out — so any tap skips it, and a Skip button sits in the corner saying
 * so. If the video fails to load, the static icon is shown instead and the
 * app carries on after a beat rather than stalling on a black screen.
 *
 * The launcher aliases point here, not at [MainActivity]: the splash is the
 * front door, and deep links and widgets still open [MainActivity] directly
 * and skip it.
 */
class SplashActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private var wentNext = false
    private var videoReady = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var fallbackView: ImageView

    private val safetyTimeout = Runnable { goNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate, so the static icon is up from the first frame.
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The static icon stays until the video's first frame, so there is no
        // black gap between the system's splash and the video.
        splashScreen.setKeepOnScreenCondition { !videoReady }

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

        // Shown only if the video fails: the app icon, centred, as the static
        // splash the system showed a moment earlier.
        fallbackView = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                dp(144),
                dp(144),
                Gravity.CENTER,
            )
        }
        root.addView(fallbackView)

        val skip = Button(this).apply {
            text = getString(R.string.splash_skip)
            setBackgroundColor(0x00000000)
            setTextColor(0xFFFFFFFF.toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply {
                bottomMargin = dp(32)
                marginEnd = dp(24)
            }
            setOnClickListener { goNext() }
        }
        root.addView(skip)
        setContentView(root)

        // Ten seconds plus a margin: the video's own end fires first, this is
        // only for a player that neither plays nor errors.
        handler.postDelayed(safetyTimeout, SAFETY_TIMEOUT_MS)

        val exoPlayer = ExoPlayer.Builder(this).build()
        player = exoPlayer
        exoPlayer.setVideoSurfaceView(surface)
        exoPlayer.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                videoReady = true
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) goNext()
            }

            override fun onPlayerError(error: PlaybackException) {
                // The video can't play: fall back to the static icon rather
                // than a black screen, then carry on.
                videoReady = true
                exoPlayer.stop()
                fallbackView.visibility = View.VISIBLE
                handler.postDelayed({ goNext() }, FALLBACK_HOLD_MS)
            }
        })
        exoPlayer.setMediaItem(MediaItem.fromUri(ASSET_URI))
        exoPlayer.prepare()
        exoPlayer.play()
    }

    override fun onPause() {
        super.onPause()
        // Leaving the splash (home, another app) stops the video; coming back
        // restarts the activity from scratch rather than resuming mid-splash.
        if (!wentNext) finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(safetyTimeout)
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun goNext() {
        if (wentNext) return
        wentNext = true
        handler.removeCallbacks(safetyTimeout)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val ASSET_URI = "asset:///splash.mp4"
        const val SAFETY_TIMEOUT_MS = 12_000L
        const val FALLBACK_HOLD_MS = 1_200L
    }
}
