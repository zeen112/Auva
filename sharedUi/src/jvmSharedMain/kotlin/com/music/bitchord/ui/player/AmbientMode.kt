package com.music.bitchord.ui.player

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the player is in ambient mode, shared by the player and its menus. */
object AmbientModeState {
    val enabled = MutableStateFlow(false)

    fun toggle() {
        enabled.value = !enabled.value
    }

    fun disable() {
        enabled.value = false
    }
}
