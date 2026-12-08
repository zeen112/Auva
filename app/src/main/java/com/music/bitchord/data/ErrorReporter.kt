package com.music.bitchord.data

import android.content.Context
import android.os.Build
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Reports crashes and caught anomalies to the developer's Telegram bot, so a
 * broken build announces itself instead of waiting for a user to notice.
 *
 * SECURITY NOTE: the bot token ships inside the APK — anyone who extracts it
 * can post to the bot (spam the owner's chat). Rotate the token from
 * @BotFather if that ever happens; a server-side relay would remove the
 * token from the app entirely.
 *
 * Reports are throttled per signature (one per hour) so a hot error loop
 * cannot flood the chat, and sending never blocks the caller except on the
 * crash path, where the process is dying anyway.
 */
object ErrorReporter {

    private const val TAG = "AuvaErrorReport"
    private const val BOT_TOKEN = "9127033565:AAE483oKECfOuY2ZiDiW0wIyrwGLpxDa80A"
    private const val CHAT_ID = "828200865"
    private const val THROTTLE_MS = 60L * 60_000L
    private const val MAX_TEXT = 4000

    private val lastSentAt = ConcurrentHashMap<String, Long>()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "auva-error-report").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    /** Chains onto the default handler: report first, then let the crash proceed. */
    fun install(context: Context) {
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { reportNow("CRASH on thread ${thread.name}", error) }
            // The HTTP call above is synchronous; this just gives a slow
            // network its last chance before the runtime kills the process.
            runCatching { Thread.sleep(2_500) }
            previous?.uncaughtException(thread, error)
            // Nothing chained (rare): die the normal way rather than hang.
            if (previous == null) throw error
        }
    }

    /** Reports a caught anomaly in the background; throttled per signature. */
    fun report(tag: String, message: String, error: Throwable? = null) {
        val signature = "$tag|${error?.javaClass?.name.orEmpty()}|${message.take(120)}"
        if (!claim(signature)) return
        executor.execute { send("[$tag] $message", error) }
    }

    private fun reportNow(title: String, error: Throwable) {
        val signature = "crash|${error.javaClass.name}|${error.stackTrace.firstOrNull()?.toString().orEmpty()}"
        if (!claim(signature)) return
        send(title, error)
    }

    private fun claim(signature: String): Boolean {
        val now = System.currentTimeMillis()
        val last = lastSentAt[signature] ?: 0L
        if (now - last < THROTTLE_MS) return false
        lastSentAt[signature] = now
        return true
    }

    private fun send(title: String, error: Throwable?) {
        runCatching {
            val stack = error?.let { throwable ->
                val writer = StringWriter()
                throwable.printStackTrace(PrintWriter(writer))
                writer.toString()
            }.orEmpty()
            var text = buildString {
                append("Auva error report\n")
                append(title).append("\n")
                appContext?.let { ctx ->
                    val version = runCatching {
                        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
                    }.getOrNull()
                    append("App: ${ctx.packageName} v$version\n")
                }
                append("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                if (stack.isNotBlank()) append("\n").append(stack.take(3000))
            }
            if (text.length > MAX_TEXT) text = text.take(MAX_TEXT)
            val body = JSONObject()
                .put("chat_id", CHAT_ID)
                .put("text", text)
                .put("disable_web_page_preview", true)
                .toString()
            val request = Request.Builder()
                .url("https://api.telegram.org/bot$BOT_TOKEN/sendMessage")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            Http.transportClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "telegram report failed: HTTP ${response.code}")
                }
            }
        }.onFailure { Log.w(TAG, "telegram report failed", it) }
    }
}
