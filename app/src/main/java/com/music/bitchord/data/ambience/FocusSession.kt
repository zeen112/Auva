package com.music.bitchord.data.ambience

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.SleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One Mode Suasana session: the music already playing, an ambient loop
 * under it, and a focus timer that ends both together.
 *
 * The timer itself is the existing [SleepTimer] — the player already
 * knows how to fade out and pause on its deadline, and the playback
 * service reports the firing back here through [onSleepTimerFired],
 * which is what stops the ambience. A session owns its timer only
 * while it is running: starting one arms it, ending one cancels it,
 * and a timer the listener set by hand from the player menu is left alone.
 */
object FocusSession {

    /** Durations offered on the Suasana screen, in minutes. */
    val PRESETS = listOf(25, 45, 60)

    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()

    private val _sound = MutableStateFlow(AmbienceSound.RAIN)
    val sound = _sound.asStateFlow()

    private val _volume = MutableStateFlow(0.5f)
    val volume = _volume.asStateFlow()

    /** The focus duration in minutes, or null for no timer. */
    private val _durationMinutes = MutableStateFlow<Int?>(25)
    val durationMinutes = _durationMinutes.asStateFlow()

    /** Time left on the timer, or null when there is no timer. Ticks twice a second for the screen. */
    private val _remainingMs = MutableStateFlow<Long?>(null)
    val remainingMs = _remainingMs.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null
    private var ownsSleepTimer = false

    /**
     * Starts a session: the ambient loop starts under whatever is
     * playing, and a timer — when one is chosen — arms the sleep timer
     * that stops the music at the deadline. Last choices are remembered
     * for the next visit.
     */
    fun start(sound: AmbienceSound, volume: Float, minutes: Int?) {
        _sound.value = sound
        _volume.value = volume.coerceIn(0f, 1f)
        _durationMinutes.value = minutes
        AppSettings.setSuasanaAmbience(sound)
        AppSettings.setSuasanaVolume(_volume.value)
        AppSettings.setSuasanaMinutes(minutes)
        AmbienceEngine.play(sound, _volume.value)
        ownsSleepTimer = minutes != null
        if (minutes != null) SleepTimer.start(minutes)
        _active.value = true
        startTicker()
    }

    /** Swaps the ambient sound mid-session, or just remembers the pick when idle. */
    fun setSound(sound: AmbienceSound) {
        _sound.value = sound
        AppSettings.setSuasanaAmbience(sound)
        if (_active.value) AmbienceEngine.play(sound, _volume.value)
    }

    /** The ambient volume, live while a session is running. */
    fun setVolume(volume: Float) {
        _volume.value = volume.coerceIn(0f, 1f)
        AppSettings.setSuasanaVolume(_volume.value)
        if (_active.value) AmbienceEngine.setVolume(_volume.value)
    }

    /** Ends the session: the ambience stops, and a timer this session armed is cancelled. */
    fun stop() {
        ticker?.cancel()
        ticker = null
        AmbienceEngine.stop()
        if (ownsSleepTimer) SleepTimer.cancel()
        ownsSleepTimer = false
        _active.value = false
        _remainingMs.value = null
    }

    /**
     * Called by [PlaybackService] when a sleep timer fires: the music
     * has just been paused, so the session ends with it. A no-op when
     * no session is running, so an ordinary sleep timer is untouched.
     */
    fun onSleepTimerFired() {
        if (!_active.value) return
        ticker?.cancel()
        ticker = null
        AmbienceEngine.stop()
        ownsSleepTimer = false
        _active.value = false
        _remainingMs.value = null
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (_active.value) {
                _remainingMs.value = SleepTimer.remainingMs()
                delay(500L)
            }
        }
    }
}
