package com.music.bitchord.playback

import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.flow.MutableStateFlow

enum class SoundStyle {
    NORMAL,
    SPED_UP,
    SLOWED_REVERB,
    NIGHTCORE,
    LOFI,
    EIGHT_D,
    CONCERT,
}

object SoundStyleState {
    val style = MutableStateFlow(SoundStyle.NORMAL)
}

data class SoundStyleParams(
    val speed: Float,
    val pitch: Float,
    val processorMode: SoundStyle,
)

fun SoundStyle.params(): SoundStyleParams = when (this) {
    SoundStyle.NORMAL -> SoundStyleParams(1f, 1f, SoundStyle.NORMAL)
    SoundStyle.SPED_UP -> SoundStyleParams(1.25f, 1.12f, SoundStyle.NORMAL)
    SoundStyle.SLOWED_REVERB -> SoundStyleParams(0.8f, 0.9f, SoundStyle.SLOWED_REVERB)
    SoundStyle.NIGHTCORE -> SoundStyleParams(1.35f, 1.3f, SoundStyle.NORMAL)
    SoundStyle.LOFI -> SoundStyleParams(0.95f, 1.0f, SoundStyle.LOFI)
    SoundStyle.EIGHT_D -> SoundStyleParams(1f, 1f, SoundStyle.EIGHT_D)
    SoundStyle.CONCERT -> SoundStyleParams(1f, 1f, SoundStyle.CONCERT)
}

fun SoundStyle.playbackParameters(): PlaybackParameters = params().let { PlaybackParameters(it.speed, it.pitch) }
