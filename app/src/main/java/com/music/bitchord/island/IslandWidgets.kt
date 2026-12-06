package com.music.bitchord.island

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The widget the island shows when no track is playing. */
enum class IslandWidget { MUSIC, TIMER, STOPWATCH, BATTERY }

/**
 * The island's non-music widgets: a countdown timer, a stopwatch and the
 * battery level, plus which one the idle island shows. All of it is plain
 * state with timestamps against [SystemClock.elapsedRealtime], so the UI can
 * tick itself without a coroutine of its own and nothing here holds a Context.
 */
object IslandWidgets {
    private val _active = MutableStateFlow(IslandWidget.MUSIC)
    val active: StateFlow<IslandWidget> = _active.asStateFlow()

    private val _timerRunning = MutableStateFlow(false)
    val timerRunning: StateFlow<Boolean> = _timerRunning.asStateFlow()
    private var timerEndAt = 0L
    private var timerRemaining = 0L
    private var timerTotal = 0L

    private val _stopwatchRunning = MutableStateFlow(false)
    val stopwatchRunning: StateFlow<Boolean> = _stopwatchRunning.asStateFlow()
    private var stopwatchStartedAt = 0L
    private var stopwatchAccumulated = 0L

    fun select(widget: IslandWidget) {
        _active.value = widget
    }

    fun timerRemainingMs(): Long =
        if (_timerRunning.value) (timerEndAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        else timerRemaining

    fun timerTotalMs(): Long = timerTotal

    fun startTimer(totalMs: Long) {
        timerTotal = totalMs.coerceAtLeast(0L)
        timerRemaining = timerTotal
        timerEndAt = SystemClock.elapsedRealtime() + timerRemaining
        _timerRunning.value = timerRemaining > 0
    }

    fun pauseTimer() {
        timerRemaining = timerRemainingMs()
        _timerRunning.value = false
    }

    fun resumeTimer() {
        if (timerRemaining <= 0L) return
        timerEndAt = SystemClock.elapsedRealtime() + timerRemaining
        _timerRunning.value = true
    }

    fun resetTimer() {
        timerRemaining = 0L
        timerTotal = 0L
        _timerRunning.value = false
    }

    fun addTimerMinute() {
        val base = timerRemainingMs()
        timerTotal = (timerTotal + 60_000L).coerceAtLeast(60_000L)
        timerRemaining = base + 60_000L
        if (_timerRunning.value) timerEndAt += 60_000L else timerEndAt = 0L
    }

    fun stopwatchMs(): Long =
        stopwatchAccumulated +
            if (_stopwatchRunning.value) SystemClock.elapsedRealtime() - stopwatchStartedAt else 0L

    fun startStopwatch() {
        if (_stopwatchRunning.value) return
        stopwatchStartedAt = SystemClock.elapsedRealtime()
        _stopwatchRunning.value = true
    }

    fun pauseStopwatch() {
        stopwatchAccumulated = stopwatchMs()
        _stopwatchRunning.value = false
    }

    fun resetStopwatch() {
        stopwatchAccumulated = 0L
        _stopwatchRunning.value = false
    }
}
