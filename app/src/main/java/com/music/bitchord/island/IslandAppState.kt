package com.music.bitchord.island

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether the app's own task is alive. The island follows it: closed with the
 * app, back when the app is reopened.
 */
object IslandAppState {
    // Default false so a running overlay never hides itself just because the
    // app process was recreated without an onStart (the real "not showing" bug).
    val appOpen = MutableStateFlow(false)
}
