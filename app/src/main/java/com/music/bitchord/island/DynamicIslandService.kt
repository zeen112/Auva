package com.music.bitchord.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.music.bitchord.MainActivity
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPosition
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Starts or stops the island to match the switch and the overlay permission.
 * Called from Settings when the switch flips and from the main screen when it
 * comes up, so the island follows the switch without the app having to be
 * opened into Settings first.
 */
object DynamicIsland {
    fun sync(context: Context) {
        val intent = Intent(context, DynamicIslandService::class.java)
        // With the accessibility service on, it owns the overlay: it can draw
        // above the notification shade, which a plain app overlay cannot.
        if (AppSettings.islandHost.value == com.music.bitchord.data.settings.IslandHost.ACCESSIBILITY &&
            IslandAccessibilityService.isEnabled(context)
        ) {
            runCatching { context.stopService(intent) }
            return
        }
        if (AppSettings.dynamicIslandEnabled.value && canDrawOverlays(context)) {
            // startForegroundService throws on API 31+ when the app is in the
            // background without an exemption — a sync can fire while the app
            // is backgrounded, and a floating pill must never take the app
            // down with it, so a refused start just leaves the island off
            // until the next sync.
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure {
                    android.util.Log.w("DynamicIsland", "foreground-service start refused", it)
                    com.music.bitchord.data.ErrorReporter.report(
                        "DynamicIsland",
                        "startForegroundService ditolak di background",
                        it,
                    )
                }
        } else {
            runCatching { context.stopService(intent) }
        }
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * Re-posts the service's foreground notification — after a language
     * change deleted its channel, so the channel comes back in the new
     * language. A no-op when the island is off: starting a stopped service
     * just to rebuild a notification would turn the island on behind the
     * switch. When the switch is on the service is meant to be running
     * anyway ([sync] starts it whenever the main screen comes up).
     */
    fun repostNotification(context: Context) {
        if (!AppSettings.dynamicIslandEnabled.value || !canDrawOverlays(context)) return
        // startForegroundService throws on API 31+ when the app is in the
        // background without an exemption — the same throw the sync path
        // already guards. A refused re-post only costs the notification
        // rebuild, never the app.
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DynamicIslandService::class.java).apply {
                    action = DynamicIslandService.ACTION_REPOST_NOTIFICATION
                },
            )
        }
    }

    /** The system screen that grants the overlay permission, for the Settings row. */
    fun overlayPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = android.net.Uri.fromParts("package", context.packageName, null)
        }
}

/**
 * The Dynamic Island: a floating pill over other apps while music plays.
 *
 * A foreground service, because the island has to outlive the app's own
 * activity — it is the thing still on screen when the listener has gone
 * elsewhere. Its window is an overlay ([WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY]),
 * so it only exists while the user has granted the overlay permission; without
 * it the service stops itself and the island stays off.
 *
 * The island never replaces the media notification: that notification stays
 * the transport the lock screen and the shade offer, and this pill is the
 * glanceable one for everywhere else.
 */
class DynamicIslandService : Service(), DynamicIslandHost {

    /**
     * A crash inside the island must never take the app down: the service
     * starts itself from the main screen's first composition, so a throw
     * here — in the overlay window, the recomposer, the Visualizer — used
     * to kill the whole app right after the splash, with no way back in
     * because the switch that starts it stays on. On any uncaught
     * exception the island stops itself and switches itself off, so the
     * app can always open and the island can be turned back on from
     * Settings once the cause is fixed.
     */
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e ->
                android.util.Log.e("DynamicIsland", "island crashed", e)
                runCatching { stopSelf() }
            },
    )

    /** The EQ's live magnitudes, one per bar, while the Visualizer holds. */
    private val _eqLevels = MutableStateFlow(FloatArray(EQ_BARS))
    val eqLevels = _eqLevels.asStateFlow()

    /** False when the Visualizer could not be attached: the UI draws animated bars instead. */
    private val _visualizerLive = MutableStateFlow(false)
    val visualizerLive = _visualizerLive.asStateFlow()

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private var recomposer: Recomposer? = null
    private var recomposerJob: Job? = null
    private lateinit var lifecycleOwner: IslandLifecycleOwner

    /** Where the user has dragged the island to, in px, on top of its setting. */
    private var dragX = 0
    private var dragY = 0
    private var expanded = false

    private val visualizer = IslandVisualizer(
        onLevels = { _eqLevels.value = it },
        onLive = { _visualizerLive.value = it },
    )

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager ?: run {
            stopSelf()
            return
        }
        // The foreground notification goes up before anything else that can
        // throw: a service that never reaches startForeground is killed for
        // it, and a pill that cannot draw must stop itself, never crash the
        // app. The service runs in the app's process, so an uncaught throw
        // here is a force-close of the whole app, not just of the island.
        if (!postNotification()) {
            stopSelf()
            return
        }
        if (!DynamicIsland.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        // The window itself: addView can still throw after the permission
        // check — a permission revoked in between, an OEM window policy —
        // so the attach is guarded and a failure stops the service.
        try {
            attachIslandWindow()
        } catch (e: Throwable) {
            android.util.Log.e("DynamicIsland", "attach failed", e)
            stopSelf()
            return
        }

        // Off means off, wherever the switch was flipped.
        serviceScope.launch {
            AppSettings.dynamicIslandEnabled.collect { enabled ->
                if (!enabled) stopSelf()
            }
        }
        // The audio session changes when the player is rebuilt: the
        // Visualizer belongs to the session, so it moves with it.
        serviceScope.launch {
            AppSettings.audioSessionId.collect { sessionId ->
                if (sessionId != 0) visualizer.start(sessionId) else visualizer.stop()
            }
        }
        // The position setting moves the island home; a drag is a detour from
        // that home, not a new one, so it resets when the setting changes.
        serviceScope.launch {
            AppSettings.dynamicIslandPosition.collect {
                dragX = 0
                dragY = 0
                applyParams()
            }
        }
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                AppSettings.dynamicIslandOffsetX,
                AppSettings.dynamicIslandOffsetY,
            ) { _, _ -> }.collect { applyParams() }
        }
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                AppSettings.dynamicIslandOffsetX,
                AppSettings.dynamicIslandOffsetY,
            ) { _, _ -> Unit }.collect { applyParams() }
        }
    }

    /**
     * Builds the overlay window and its composition. Throws on failure; the
     * caller stops the service. The view is assigned to [composeView] before
     * [WindowManager.addView] so [onDestroy] can still take it down if the
     * add itself is the thing that throws.
     */
    private fun attachIslandWindow() {
        lifecycleOwner = IslandLifecycleOwner()
        lifecycleOwner.handleEvent(Lifecycle.Event.ON_CREATE)
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setContent { DynamicIslandUi(host = this@DynamicIslandService) }
        }
        composeView = view
        windowManager.addView(view, islandParams(expanded = false))
        lifecycleOwner.handleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!DynamicIsland.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_REPOST_NOTIFICATION) {
            // The language picker deleted the notification channel; the
            // overlay itself is untouched, only the foreground notification
            // is rebuilt — which recreates the channel in the new language.
            postNotification()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Closing Auva from recents closes the island with it; stopSelf()
        // also cancels the START_STICKY restart, and playback (a separate
        // service) can bring it back by calling DynamicIsland.sync when the
        // app is opened again.
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // Every step is guarded: onDestroy also runs after a failed onCreate
        // — a view that was never added, a recomposer that never started —
        // and teardown must never be the thing that crashes.
        runCatching { visualizer.stop() }
        runCatching { composeView?.let(windowManager::removeViewImmediate) }
        runCatching { composeView?.disposeComposition() }
        composeView = null
        recomposerJob?.cancel()
        // Closing a still-running Recomposer throws, and the cancel above is
        // asynchronous, so a refused close is swallowed: the cancelled job
        // lets the loop exit on its own.
        runCatching { recomposer?.close() }
        recomposer = null
        if (::lifecycleOwner.isInitialized) {
            runCatching { lifecycleOwner.handleEvent(Lifecycle.Event.ON_DESTROY) }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    /** Called by the UI when a track arrives or the queue runs out. */
    override fun onVisibilityChanged(visible: Boolean) {
        composeView?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    override fun openApp() {
        runCatching {
            startActivity(Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            })
        }
    }

    private var expandedHeightDp = EXPANDED_WINDOW_HEIGHT_DP

    override fun onExpandedHeightChanged(heightDp: Float) {
        if (kotlin.math.abs(heightDp - expandedHeightDp) < 1f) return
        expandedHeightDp = heightDp
        if (expanded) applyParams()
    }

    /** Called by the UI when the island expands or collapses. */
    override fun onExpandedChanged(expanded: Boolean) {
        this.expanded = expanded
        // Open: make the window big enough *before* the first frame, so the
        // whole morph happens inside Compose with no WindowManager relayout
        // mid-animation. Close: keep that room until the animation has
        // finished, then shrink back to wrap-content.
        if (expanded) {
            applyParams()
        } else {
            mainHandler.postDelayed({
                if (!this.expanded) applyParams()
            }, ISLAND_COLLAPSE_SETTLE_MS)
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Called by the UI as the island is dragged. */
    override fun onDrag(dx: Float, dy: Float) {
        val (width, height) = windowSize()
        val maxDx = (width / 2 - (60 * resources.displayMetrics.density).roundToInt())
            .coerceAtLeast(0)
        val maxDy = (height - (200 * resources.displayMetrics.density).roundToInt())
            .coerceAtLeast(0)
        dragX = (dragX + dx.roundToInt()).coerceIn(-maxDx, maxDx)
        dragY = (dragY + dy.roundToInt()).coerceIn(-topMarginPx(), maxDy)
        applyParams()
    }

    private fun applyParams() {
        val view = composeView ?: return
        runCatching { windowManager.updateViewLayout(view, islandParams(expanded)) }
    }

    /** The window's own size, with the pre-30 display path for old phones. */
    private fun windowSize(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.let { display ->
                val metrics = android.util.DisplayMetrics()
                display.getMetrics(metrics)
                metrics.widthPixels to metrics.heightPixels
            }
        }

    private fun statusBarPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else (24 * resources.displayMetrics.density).roundToInt()
    }

    private fun displayCutoutRect(): android.graphics.Rect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val rects = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.cutout?.boundingRects.orEmpty()
        }
        val (w, _) = windowSize()
        return rects.firstOrNull { r -> r.top <= statusBarPx() + (40 * resources.displayMetrics.density) }
            ?: rects.minByOrNull { kotlin.math.abs((it.centerX()) - (w / 2)) }
    }

    private fun collapsedHeightPx(): Int = (40 * resources.displayMetrics.density * AppSettings.dynamicIslandSize.value).roundToInt()

    private fun topMarginPx(): Int {
        // Pony (notch): the island hangs from the top edge itself.
        if (AppSettings.islandShapeMode.value == com.music.bitchord.data.settings.IslandShapeMode.NOTCH) return 0
        val minTop = 0
        val rect = displayCutoutRect()
        return if (rect != null) {
            (rect.centerY() - (collapsedHeightPx() / 2)).coerceAtLeast(minTop)
        } else {
            val sb = statusBarPx()
            (sb - collapsedHeightPx()).coerceAtLeast(minTop)
        }
    }

    private fun islandParams(expanded: Boolean): WindowManager.LayoutParams {
        val position = AppSettings.dynamicIslandPosition.value
        val gravity = Gravity.TOP or when (position) {
            DynamicIslandPosition.TOP_LEFT -> Gravity.START
            DynamicIslandPosition.TOP_CENTER -> Gravity.CENTER_HORIZONTAL
            DynamicIslandPosition.TOP_RIGHT -> Gravity.END
        }
        return WindowManager.LayoutParams(
            // Full width so a growing island never asks WindowManager to
            // re-measure horizontally. Expanded gets a reserved strip tall
            // enough for the card; collapsed wraps, so touches below the pill
            // keep falling through to the app underneath.
            WindowManager.LayoutParams.MATCH_PARENT,
            if (expanded) {
                // The card's own measured height (already scaled by the
                // island size setting in the UI), so the reserved strip
                // ends where the card ends — lyrics off included — instead
                // of a fixed guess that left dead space below the controls.
                (expandedHeightDp * resources.displayMetrics.density).roundToInt()
                    .coerceAtLeast((110 * resources.displayMetrics.density).roundToInt())
            } else {
                WindowManager.LayoutParams.WRAP_CONTENT
            },
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Not focusable, and touches outside the window fall through to
            // the app underneath: the island must never swallow a tap meant
            // for something else. Layout in screen so it can sit over the
            // status bar's own strip, where the camera cutout lives.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity
            val density = resources.displayMetrics.density
            x = dragX + (AppSettings.dynamicIslandOffsetX.value * density).roundToInt()
            y = topMarginPx() + dragY +
                (AppSettings.dynamicIslandOffsetY.value * density).roundToInt()
            // The island sits in the cutout's own strip rather than under
            // it: the short edges are where a centred camera lives. The
            // field only exists from API 28 — the app runs from 26 — and
            // touching it below that throws NoSuchFieldError.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = "Auva Dynamic Island"
        }
    }

    /**
     * (Re)posts the foreground notification, recreating its channel in the
     * current language when the language picker deleted it. Returns false
     * when the notification could not be posted at all (build or
     * startForeground refused) — the caller stops the service instead of
     * crashing the app. The three-argument startForeground is API 29+;
     * below that the type rides on the manifest entry alone.
     */
    private fun postNotification(): Boolean {
        val notification = runCatching { buildNotification() }.getOrNull() ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (_: Exception) {
            // The type is declared in the manifest, but an OEM or a future
            // platform rule can still refuse the start: report, don't crash.
            false
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.dynamic_island_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.dynamic_island_subtitle)
                    setShowBadge(false)
                },
            )
        }
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.music.bitchord.AppIcon.notificationSmallIcon(this))
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.dynamic_island_notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4401
        private const val CHANNEL_ID = "dynamic_island"
        const val EQ_BARS = 5

        /** Fallback room for the expanded card before the UI's first measurement lands. */
        private const val EXPANDED_WINDOW_HEIGHT_DP = 260f

        /** One animation's worth of slack before the collapsed window shrinks again. */
        private const val ISLAND_COLLAPSE_SETTLE_MS = 300L

        /** Sent by [DynamicIsland.repostNotification]; handled in [onStartCommand]. */
        const val ACTION_REPOST_NOTIFICATION = "com.music.bitchord.island.REPOST_NOTIFICATION"
    }
}

/**
 * A [LifecycleOwner] (and saved-state owner) for the island's ComposeView.
 * A service has no window of its own to borrow one from, so the island owns
 * its lifecycle outright: created and resumed with the service, destroyed
 * with it.
 */
private class IslandLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    fun handleEvent(event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_CREATE) {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(null)
        }
        lifecycleRegistry.handleLifecycleEvent(event)
        if (event == Lifecycle.Event.ON_DESTROY) {
            viewModelStore.clear()
        }
    }
}

/**
 * The EQ's ears: a [Visualizer] on the player's audio session, turning the
 * FFT into one magnitude per bar. Anything it cannot do — an unsupported
 * session, a device that refuses the capture — reports not-live instead of
 * throwing, and the UI falls back to bars animated from the playing state.
 */
private class IslandVisualizer(
    private val onLevels: (FloatArray) -> Unit,
    private val onLive: (Boolean) -> Unit,
) {
    private var visualizer: Visualizer? = null
    private var lastFrameAt = 0L

    fun start(sessionId: Int) {
        stop()
        if (sessionId == 0) return
        var viz: Visualizer? = null
        try {
            viz = Visualizer(sessionId)
            viz.captureSize = Visualizer.getCaptureSizeRange()[1]
            viz.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) = Unit

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (fft == null || fft.size < 4) return
                        // The bars only need about 30 fps; dropping the rest
                        // keeps the capture thread and the Compose invalidations
                        // bounded on a busy device.
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastFrameAt < 33) return
                        lastFrameAt = now
                        // The capture thread is not the main thread: an
                        // exception here is uncaught on it and takes the
                        // process down, so a malformed buffer only drops a
                        // frame of bars.
                        runCatching {
                            onLevels(FloatArray(DynamicIslandService.EQ_BARS) { band ->
                                // Five log-spaced bands across the FFT's bins. The
                                // bins live at fft[2 + bin * 2] — the first pair is
                                // the DC header — so the last addressable bin is
                                // (size - 2) / 2 - 1, and the bands are clamped to
                                // it: reading past the array would throw on the
                                // capture thread.
                                val bins = (fft.size - 2) / 2
                                val low = (Math.pow(2.0, band.toDouble() * 2.0) - 1).toInt()
                                    .coerceIn(0, bins - 1)
                                val high = (Math.pow(2.0, (band + 1).toDouble() * 2.0) - 1).toInt()
                                    .coerceIn(low + 1, bins)
                                var sum = 0f
                                var count = 0
                                for (bin in low until high) {
                                    val re = fft[2 + bin * 2].toInt()
                                    val im = fft[2 + bin * 2 + 1].toInt()
                                    sum += kotlin.math.sqrt((re * re + im * im).toFloat())
                                    count++
                                }
                                ((sum / count.coerceAtLeast(1)) / 96f).coerceIn(0f, 1f)
                            })
                        }
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,
                false,
                true,
            )
            viz.enabled = true
            visualizer = viz
            onLive(true)
        } catch (_: Throwable) {
            // The Visualizer is a best-effort extra — an unsupported session,
            // a refused capture, a native failure on the device — so anything
            // it throws, including Errors from its native side, only costs
            // the live bars and the UI falls back to animated ones.
            runCatching { viz?.release() }
            visualizer = null
            onLive(false)
        }
    }

    fun stop() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        onLive(false)
    }
}
