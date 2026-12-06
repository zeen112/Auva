package com.music.bitchord.island

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether the app's own task is alive. The island follows it: closed with the
 * app, back when the app is reopened.
 */
object IslandAppState {
    val appOpen = MutableStateFlow(false)
}
