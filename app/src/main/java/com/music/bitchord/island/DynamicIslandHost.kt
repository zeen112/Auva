package com.music.bitchord.island

interface DynamicIslandHost {
    fun onVisibilityChanged(visible: Boolean)
    fun onExpandedChanged(expanded: Boolean)
    fun onDrag(dx: Float, dy: Float)
    fun openApp()
}
