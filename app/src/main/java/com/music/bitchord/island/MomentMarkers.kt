package com.music.bitchord.island

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

object MomentMarkers {
    private const val PREFS_NAME = "moment_markers_prefs"
    private const val KEY_PREFIX = "markers_"
    private const val MAX_MARKERS = 20

    private fun getPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun markerKey(songId: String): String = KEY_PREFIX + songId

    fun list(context: Context, songId: String): List<Long> {
        val json = getPrefs(context).getString(markerKey(songId), null)
        if (json.isNullOrEmpty()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { index -> array.getLong(index) }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, songId: String, positionMs: Long) {
        val prefs = getPrefs(context)
        val key = markerKey(songId)
        val existing = list(context, songId).toMutableList()
        if (existing.contains(positionMs)) return
        existing.add(positionMs)
        // Batasi ke 20, keep paling terakhir
        val clipped = existing.sortedDescending().take(MAX_MARKERS).sorted()
        prefs.edit().putString(key, JSONArray(clipped).toString()).apply()
    }

    fun remove(context: Context, songId: String, positionMs: Long) {
        val prefs = getPrefs(context)
        val key = markerKey(songId)
        val existing = list(context, songId).toMutableList()
        if (existing.remove(positionMs)) {
            prefs.edit().putString(key, JSONArray(existing).toString()).apply()
        }
    }
}
