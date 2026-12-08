package com.music.bitchord.island

interface DynamicIslandHost {
    fun onVisibilityChanged(visible: Boolean)
    fun onExpandedChanged(expanded: Boolean)
    /**
     * The expanded card's measured height in dp, as the UI settles it
     * (lyrics on/off included). Hosts with a fixed-height expanded window
     * size themselves to this instead of a guess, so a shorter card never
     * leaves a dead strip under the controller row. Default: ignore
     * (wrap-content hosts need nothing).
     */
    fun onExpandedHeightChanged(heightDp: Float) = Unit
    fun onDrag(dx: Float, dy: Float)
    fun openApp()
}
