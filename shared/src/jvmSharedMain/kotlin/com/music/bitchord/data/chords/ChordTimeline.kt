package com.music.bitchord.data.chords

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A stable chord label over a playback interval. */
data class ChordSegment(
    val startMs: Long,
    val endMs: Long,
    val name: String,
)

/** In-memory chord timelines keyed by media id. */
object ChordTimelineStore {
    private val _byTrack = MutableStateFlow<Map<String, List<ChordSegment>>>(emptyMap())
    val byTrack: StateFlow<Map<String, List<ChordSegment>>> = _byTrack.asStateFlow()

    private val _analyzing = MutableStateFlow<Set<String>>(emptySet())
    val analyzing: StateFlow<Set<String>> = _analyzing.asStateFlow()

    private val _requested = MutableStateFlow<String?>(null)
    val requested: StateFlow<String?> = _requested.asStateFlow()

    fun request(videoId: String) {
        if (videoId.isBlank()) return
        if (_requested.value == videoId) {
            _requested.value = null
        }
        _requested.value = videoId
    }

    fun set(videoId: String, segments: List<ChordSegment>) {
        if (videoId.isBlank()) return
        _byTrack.update { it + (videoId to segments) }
    }

    fun markAnalyzing(videoId: String, value: Boolean) {
        if (videoId.isBlank()) return
        _analyzing.update { set ->
            if (value) set + videoId else set - videoId
        }
    }

    fun clear() {
        _byTrack.value = emptyMap()
        _analyzing.value = emptySet()
        _requested.value = null
    }
}

/** Returns the chord active at [timeMs], or null when none matches. */
fun List<ChordSegment>.chordAt(timeMs: Long): String? {
    if (isEmpty() || timeMs < 0) return null
    var lo = 0
    var hi = lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val seg = this[mid]
        when {
            timeMs < seg.startMs -> hi = mid - 1
            timeMs >= seg.endMs -> {
                if (timeMs == seg.endMs) return seg.name
                lo = mid + 1
            }
            else -> return seg.name
        }
    }
    val prev = this.getOrNull((lo - 1).coerceIn(0, lastIndex))
    if (prev != null && timeMs >= prev.startMs && timeMs < prev.endMs) return prev.name
    val candidate = this.getOrNull(lo.coerceIn(0, lastIndex))
    return candidate?.takeIf { kotlin.math.abs(it.startMs - timeMs) <= 120L }?.name
}

/** Returns all chord segments overlapping startMs until endMs. */
fun List<ChordSegment>.chordsInRange(startMs: Long, endMs: Long): List<ChordSegment> {
    if (isEmpty()) return emptyList()
    val from = minOf(startMs, endMs)
    val to = maxOf(startMs, endMs)
    if (to < 0) return emptyList()
    var lo = 0
    var hi = lastIndex
    var first = size
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (this[mid].endMs <= from) lo = mid + 1 else {
            first = mid
            hi = mid - 1
        }
    }
    if (first >= size) return emptyList()
    val out = ArrayList<ChordSegment>(4)
    for (i in first until size) {
        val seg = this[i]
        if (seg.startMs >= to && out.isNotEmpty()) break
        if (seg.endMs > from && seg.startMs < to) out.add(seg)
        if (seg.startMs >= to && out.isEmpty()) break
    }
    return out
}
