package com.music.bitchord.island

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.music.bitchord.MainActivity
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The island's home when accessibility is on: an accessibility overlay is
 * drawn above every app *and* above the notification shade, which the plain
 * application overlay cannot be. It hosts the same island UI as the
 * foreground service; [DynamicIsland.sync] keeps only one of the two running.
 */
class IslandAccessibilityService : AccessibilityService(), DynamicIslandHost {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: DynamicIslandOverlayView? = null
    private lateinit var params: WindowManager.LayoutParams
    private var dragX = 0
    private var dragY = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
        }
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        scope.launch {
            AppSettings.islandHost.collect { host ->
                if (host == com.music.bitchord.data.settings.IslandHost.ACCESSIBILITY) {
                    // One island only: the accessibility overlay replaces the
                    // foreground service's window while it is chosen.
                    runCatching { stopService(Intent(this@IslandAccessibilityService, DynamicIslandService::class.java)) }
                    attachOverlay()
                } else {
                    detachOverlay()
                    DynamicIsland.sync(this@IslandAccessibilityService)
                }
            }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(
                AppSettings.dynamicIslandEnabled,
                IslandAppState.appOpen,
            ) { enabled, open -> enabled && !open }.collect { visible ->
                overlayView?.visibility = if (visible) View.VISIBLE else View.GONE
            }
        }
        scope.launch {
            AppSettings.dynamicIslandPosition.collect {
                dragX = 0
                dragY = 0
                applyParams()
            }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(
                AppSettings.dynamicIslandOffsetX,
                AppSettings.dynamicIslandOffsetY,
            ) { _, _ -> }.collect { applyParams() }
        }
    }

    private fun detachOverlay() {
        overlayView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
        overlayView = null
    }

    private fun attachOverlay() {
        val manager = windowManager ?: return
        if (overlayView != null) return
        params = islandParams()
        val view = DynamicIslandOverlayView(this, this)
        view.visibility = if (AppSettings.dynamicIslandEnabled.value && !IslandAppState.appOpen.value) View.VISIBLE else View.GONE
        overlayView = view
        runCatching { manager.addView(view, params) }
            .onFailure {
                Log.w("DynamicIsland", "accessibility overlay attach failed", it)
                overlayView = null
            }
    }

    private fun islandParams(): WindowManager.LayoutParams {
        val position = AppSettings.dynamicIslandPosition.value
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or when (position) {
                DynamicIslandPosition.TOP_LEFT -> Gravity.START
                DynamicIslandPosition.TOP_CENTER -> Gravity.CENTER_HORIZONTAL
                DynamicIslandPosition.TOP_RIGHT -> Gravity.END
            }
            val density = resources.displayMetrics.density
            x = dragX + (AppSettings.dynamicIslandOffsetX.value * density).roundToInt()
            y = topMargin() + dragY +
                (AppSettings.dynamicIslandOffsetY.value * density).roundToInt()
            title = "Auva Dynamic Island"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun topMargin(): Int {
        if (AppSettings.islandShapeMode.value == com.music.bitchord.data.settings.IslandShapeMode.NOTCH) return 0
        val density = resources.displayMetrics.density
        val height = (40 * density * AppSettings.dynamicIslandSize.value).roundToInt()
        val cutout = cutoutRect()
        return if (cutout != null) {
            (cutout.centerY() - height / 2).coerceAtLeast(0)
        } else {
            val statusBar = resources.getIdentifier("status_bar_height", "dimen", "android")
                .takeIf { it > 0 }
                ?.let { resources.getDimensionPixelSize(it) }
                ?: (24 * density).roundToInt()
            (statusBar - height).coerceAtLeast(0)
        }
    }

    private fun cutoutRect(): Rect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val manager = windowManager ?: return null
        val rects = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            manager.defaultDisplay.cutout?.boundingRects.orEmpty()
        }
        return rects.minByOrNull { it.top }
    }

    private fun applyParams() {
        val view = overlayView ?: return
        val density = resources.displayMetrics.density
        params.x = dragX + (AppSettings.dynamicIslandOffsetX.value * density).roundToInt()
        params.y = topMargin() + dragY +
            (AppSettings.dynamicIslandOffsetY.value * density).roundToInt()
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    override fun onVisibilityChanged(visible: Boolean) {
        val active = AppSettings.dynamicIslandEnabled.value &&
            AppSettings.islandHost.value == com.music.bitchord.data.settings.IslandHost.ACCESSIBILITY &&
            !IslandAppState.appOpen.value
        overlayView?.visibility = if (visible && active) View.VISIBLE else View.GONE
    }

    override fun onExpandedChanged(expanded: Boolean) = Unit

    override fun onDrag(dx: Float, dy: Float) {
        dragX += dx.roundToInt()
        dragY += dy.roundToInt()
        applyParams()
    }

    override fun openApp() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        overlayView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
        overlayView = null
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any {
                it.endsWith("${context.packageName}/${IslandAccessibilityService::class.java.name}")
            }
        }

        /**
         * Opens accessibility settings. The details screen for our own service
         * is tried first (it lands on Auva instead of the top of a long list);
         * the plain list is the fallback when the OEM doesn't expose it.
         */
        fun openAccessibilitySettings(context: Context) {
            val component = ComponentName(context, IslandAccessibilityService::class.java)
            val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(Intent.EXTRA_COMPONENT_NAME, component)
                data = android.net.Uri.parse("package:${context.packageName}")
            }
            val list = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            runCatching {
                if (details.resolveActivity(context.packageManager) != null) {
                    context.startActivity(details)
                } else {
                    context.startActivity(list)
                }
            }
        }
    }
}
