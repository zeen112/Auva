package com.music.bitchord.island

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPreset
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.playback.toggleShuffle
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The island's own palette, independent of the app theme underneath it. */
val IslandBackground = Color(0xFF121212)
val IslandCream = Color(0xFFF5F4F0)

/** Cream, not the app's primary: in dark mode that primary is white. */
val IslandAccentDefault = IslandCream

/**
 * The island itself, drawn in whichever overlay hosts it.
 *
 * Mini is the pill: artwork, a marquee title, animated EQ bars and
 * play/pause. Expanded is the card: artwork, a progress slider, transport,
 * one line of the lyric now being sung, moment markers and a close button.
 * Tap toggles between the two; double-tap, a downward swipe or the close
 * button collapses it, and it collapses itself after five idle seconds.
 */
@Composable
fun DynamicIslandUi(host: DynamicIslandHost) {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song
    // One card-sized request, shared by the mini and expanded layouts: the
    // small pill reads the same decoded bitmap instead of fetching a second
    // copy when the island opens.
    val artwork = rememberRemoteArtworkUrl(song)?.artworkAt(CARD_ART_PX)

    val size by AppSettings.dynamicIslandSize.collectAsState()
    val preset by AppSettings.dynamicIslandPreset.collectAsState()
    val cornerRadius by AppSettings.dynamicIslandCornerRadius.collectAsState()
    val opacity by AppSettings.dynamicIslandOpacity.collectAsState()
    val accentArgb by AppSettings.dynamicIslandAccent.collectAsState()
    val enabled by AppSettings.dynamicIslandEnabled.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableLongStateOf(0L) }

    SideEffect { host.onVisibilityChanged(enabled) }
    if (!enabled) return
    LaunchedEffect(song == null) {
        if (song == null) {
            expanded = false
            host.onExpandedChanged(false)
        }
    }
    LaunchedEffect(expanded, interactionTick, song?.videoId, song?.title) {
        if (expanded && song != null) {
            delay(IDLE_COLLAPSE_MS)
            expanded = false
        }
    }

    BitChordTheme(darkTheme = true) {
        val accent =
            if (accentArgb == 0) IslandAccentDefault else Color(accentArgb)
        val shape = RoundedCornerShape((cornerRadius * size).dp)
        // Three looks, not six knobs: a solid pill, a liquid-glass one and a
        // frosted one. The sliders still tune size, radius and opacity under
        // whichever is picked.
        val background = when (preset) {
            DynamicIslandPreset.COMPACT -> IslandBackground
            DynamicIslandPreset.LIQUID_GLASS -> Color(0xFF20252C)
            DynamicIslandPreset.FROSTED_GLASS -> Color(0xFF34373C)
        }
        val rim = when (preset) {
            DynamicIslandPreset.COMPACT -> Color.White.copy(alpha = 0.08f)
            DynamicIslandPreset.LIQUID_GLASS -> Color.White.copy(alpha = 0.28f)
            DynamicIslandPreset.FROSTED_GLASS -> Color.White.copy(alpha = 0.16f)
        }
        // Nothing playing (or paused) is a glanceable pill, not a player: it
        // shrinks instead of keeping the row's full height.
        val compactHeight by animateDpAsState(
            targetValue = ((when {
                song == null -> 28f
                !player.isPlaying -> 30f
                else -> 40f
            }) * size).dp,
            animationSpec = spring(stiffness = 420f, dampingRatio = 0.9f),
            label = "islandHeight",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer(alpha = opacity)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val opening = updateTransition(
                targetState = expanded && song != null,
                label = "islandOpening",
            )
            val openFraction by opening.animateFloat(
                transitionSpec = {
                    if (targetState) {
                        spring(dampingRatio = 0.8f, stiffness = 350f)
                    } else {
                        tween(180, easing = FastOutSlowInEasing)
                    }
                },
                label = "islandOpenFraction",
            ) { if (it) 1f else 0f }
            if (song == null) {
                IdleIsland(
                    accent = accent,
                    shape = shape,
                    background = background,
                    rim = rim,
                    size = size,
                    height = compactHeight,
                    onDrag = host::onDrag,
                    onOpen = host::openApp,
                )
            } else {
                SessionIsland(
                    player = player,
                    controller = controller,
                    artwork = artwork,
                    accent = accent,
                    shape = shape,
                    background = background,
                    rim = rim,
                    size = size,
                    openFraction = openFraction,
                    expanded = expanded,
                    eqLevels = (host as? DynamicIslandService)?.eqLevels,
                    visualizerLive = (host as? DynamicIslandService)?.visualizerLive,
                    onExpand = {
                        // Grow the window first, then animate inside it.
                        host.onExpandedChanged(true)
                        expanded = true
                        interactionTick = SystemClock.elapsedRealtime()
                    },
                    onCollapse = {
                        expanded = false
                        host.onExpandedChanged(false)
                    },
                    onInteraction = { interactionTick = SystemClock.elapsedRealtime() },
                    onDrag = host::onDrag,
                )
            }
        }
    }
}

@Composable
private fun IdleIsland(
    accent: Color,
    shape: Shape,
    background: Color,
    rim: Color,
    size: Float,
    height: Dp,
    onDrag: (Float, Float) -> Unit,
    onOpen: () -> Unit,
) {
    val widget by IslandWidgets.active.collectAsState()
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(widget) {
        while (true) {
            tick = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val context = LocalContext.current
    val battery = remember {
        (context.getSystemService(android.os.BatteryManager::class.java)
            ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0)
    }
    val label = when (widget) {
        IslandWidget.MUSIC -> "Auva"
        IslandWidget.TIMER -> formatIslandMs(IslandWidgets.timerRemainingMs())
        IslandWidget.STOPWATCH -> formatIslandMs(IslandWidgets.stopwatchMs())
        IslandWidget.BATTERY -> "$battery%"
    }
    Row(
        modifier = Modifier
            .widthIn(min = (92 * size).dp, max = (136 * size).dp)
            .height(height)
            .background(background, shape)
            .border(1.dp, rim, shape)
            .clip(shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onOpen() },
                    onDoubleTap = {
                        val entries = IslandWidget.entries
                        IslandWidgets.select(entries[(entries.indexOf(widget) + 1) % entries.size])
                    },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size((18 * size).dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = IslandCream,
            modifier = Modifier.weight(1f),
        )
        StaticEqBars(accent = accent, size = size)
    }
}

/** The idle island's bars: no audio to measure, so they only breathe. */
@Composable
private fun StaticEqBars(accent: Color, size: Float) {
    val transition = rememberInfiniteTransition(label = "idleEq")
    Row(
        modifier = Modifier.height((18 * size).dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(4) { index ->
            val phase by transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(520 + index * 90, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "idleEq$index",
            )
            EqBar(0.35f + phase * 0.55f, accent, size)
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

/**
 * The playing island at any point between the pill and the card.
 *
 * One tree, not two swapped ones: the artwork, title and controls stay the
 * same composables while their size and the extra rows grow in, so nothing is
 * torn down halfway through the gesture.
 */
@Composable
private fun SessionIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: String?,
    accent: Color,
    shape: Shape,
    background: Color,
    rim: Color,
    size: Float,
    openFraction: Float,
    expanded: Boolean,
    eqLevels: StateFlow<FloatArray>?,
    visualizerLive: StateFlow<Boolean>?,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onInteraction: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    val active = player.isPlaying
    val width = (lerp(if (active) 225f else 126f, 320f, openFraction) * size).dp
    val artSize = (lerp(if (active) 28f else 20f, 52f, openFraction) * size).dp
    val artRadius = (lerp(if (active) 8f else 6f, 14f, openFraction)).dp
    val pad = lerp(8f, 12f, openFraction).dp
    val positionMs = player.position.positionMs
    val durationMs = player.durationMs
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    var lyricSubtitle by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val songId = remember(song) { song.videoId.ifBlank { song.title } }
    var markers by remember(songId) { mutableStateOf(MomentMarkers.list(context, songId)) }
    // The player's one-line subtitle is only there once the player itself has
    // lyrics. If it does not, ask every enabled provider once, in the user's
    // own order, so the island still has something to show.
    var fallbackLines by remember(song.videoId) { mutableStateOf<List<LyricLine>>(emptyList()) }
    LaunchedEffect(song.videoId, lyricSubtitle) {
        if (lyricSubtitle != null) return@LaunchedEffect
        fallbackLines = runCatching {
            LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
                prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            )?.lines.orEmpty()
        }.getOrDefault(emptyList())
    }
    val fallbackLine = fallbackLines.lastOrNull { it.timeMs <= positionMs }?.text
    val dismissThreshold = with(LocalDensity.current) { 90.dp.toPx() }
    var dragDown by remember { mutableFloatStateOf(0f) }

    DisposableEffect(controller) {
        val c = controller ?: return@DisposableEffect onDispose {}
        fun sync() { lyricSubtitle = c.playlistMetadata?.subtitle?.toString() }
        sync()
        val listener = object : Player.Listener {
            override fun onPlaylistMetadataChanged(metadata: MediaMetadata) = sync()
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = sync()
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }

    val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    val smoothProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 500, easing = androidx.compose.animation.core.LinearEasing),
        label = "islandProgress",
    )

    Column(
        modifier = Modifier
            .width(width)
            .background(background, shape)
            .border(1.dp, rim, shape)
            .clip(shape)
            .pointerInput(expanded) {
                detectTapGestures(
                    onTap = { if (expanded) onInteraction() else onExpand() },
                    onDoubleTap = { if (expanded) onCollapse() else onExpand() },
                )
            }
            .pointerInput(expanded) {
                detectDragGestures(
                    onDragStart = { dragDown = 0f },
                    onDragEnd = { if (expanded && dragDown > dismissThreshold) onCollapse() },
                    onDrag = { change, amount ->
                        if (expanded) {
                            dragDown += amount.y
                            if (dragDown <= dismissThreshold) onDrag(amount.x, minOf(amount.y, 0f))
                        } else {
                            onDrag(amount.x, amount.y)
                        }
                        onInteraction()
                        change.consume()
                    },
                )
            }
            .animateContentSize(
                animationSpec = spring(stiffness = 350f, dampingRatio = 0.8f),
            )
            .padding(horizontal = pad, vertical = lerp(5f, 10f, openFraction).dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(artSize)
                    .clip(RoundedCornerShape(artRadius)),
            )
            if (openFraction > 0.35f) {
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = lerp(8f, 10f, openFraction).dp),
                ) {
                    Text(
                        text = song.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = IslandCream,
                        modifier = Modifier.basicMarquee(),
                    )
                    if (openFraction > 0.18f) {
                        Text(
                            text = song.artist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = IslandCream.copy(alpha = openFraction.coerceIn(0f, 0.72f)),
                        )
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (openFraction < 0.55f) {
                // The capsule is artwork on the left, a wave in its colour on
                // the right, exactly as the reference does it.
                PlayerWave(
                    color = accent,
                    playing = active,
                    size = size,
                )
            } else {
                IconButton(onClick = onCollapse, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = IslandCream.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                expandVertically(spring(stiffness = 350f, dampingRatio = 0.8f)),
            exit = fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                shrinkVertically(tween(160, easing = FastOutSlowInEasing)),
        ) {
            Column {
                Slider(
                    value = sliderValue ?: smoothProgress,
                    onValueChange = {
                        sliderValue = it
                        onInteraction()
                    },
                    onValueChangeFinished = {
                        controller?.seekTo(((sliderValue ?: smoothProgress) * durationMs).toLong())
                        sliderValue = null
                        onInteraction()
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                    ),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .height(22.dp),
                )
                Row(
                    modifier = Modifier.padding(top = 0.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatIslandMs(((sliderValue ?: smoothProgress) * durationMs).toLong()),
                        style = MaterialTheme.typography.labelSmall,
                        color = IslandCream.copy(alpha = 0.62f),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatIslandMs(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = IslandCream.copy(alpha = 0.62f),
                    )
                }
                Text(
                    text = lyricSubtitle?.takeIf { it.startsWith("♪") }?.removePrefix("♪ ")
                        ?: fallbackLine
                        ?: song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 4.dp)
                        .basicMarquee(),
                )
                if (markers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        markers.takeLast(3).forEach { marker ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accent.copy(alpha = 0.16f))
                                    .clickable {
                                        controller?.seekTo(marker)
                                        onInteraction()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = formatIslandMs(marker),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                )
                            }
                        }
                    }
                }
                val nextTitle = controller?.let { c ->
                    val index = c.nextMediaItemIndex
                    if (index >= 0) c.getMediaItemAt(index).mediaMetadata.title?.toString() else null
                }
                if (!nextTitle.isNullOrBlank()) {
                    Text(
                        text = "Berikutnya: $nextTitle",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = IslandCream.copy(alpha = 0.5f),
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { onInteraction(); controller?.toggleShuffle() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            tint = IslandCream.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { onInteraction(); controller?.seekToPreviousMediaItem() },
                        enabled = player.hasPrevious,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = null,
                            tint = IslandCream,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            onInteraction()
                            if (player.isPlaying) controller?.pause() else controller?.play()
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .background(accent, RoundedCornerShape(23.dp)),
                    ) {
                        Icon(
                            imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = IslandBackground,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    IconButton(
                        onClick = { onInteraction(); controller?.seekToNextMediaItem() },
                        enabled = player.hasNext,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = null,
                            tint = IslandCream,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            onInteraction()
                            MomentMarkers.add(context, songId, positionMs)
                            markers = MomentMarkers.list(context, songId)
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            onInteraction()
                            controller?.repeatMode = when (player.repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (player.repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = null,
                            tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) {
                                IslandCream.copy(alpha = 0.6f)
                            } else {
                                accent
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: String?,
    accent: Color,
    shape: Shape,
    background: Color,
    rim: Color,
    size: Float,
    height: Dp,
    eqLevels: StateFlow<FloatArray>?,
    visualizerLive: StateFlow<Boolean>?,
    onExpand: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    val active = player.isPlaying
    Row(
        modifier = Modifier
            .widthIn(
                min = ((if (active) 150 else 92) * size).dp,
                max = ((if (active) 225 else 126) * size).dp,
            )
            .height(height)
            .background(background, shape)
            .border(1.dp, rim, shape)
            .clip(shape)
            .pointerInput(Unit) { detectTapGestures(onTap = { onExpand() }) }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
            }
            .padding(horizontal = if (active) 8.dp else 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(((if (active) 28 else 20) * size).dp)
                .clip(RoundedCornerShape(((if (active) 8 else 6) * size).dp)),
        )
        if (active) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = IslandCream,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .basicMarquee(),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (eqLevels != null && visualizerLive != null) {
            EqBars(
                isPlaying = player.isPlaying,
                levels = eqLevels,
                visualizerLive = visualizerLive,
                accent = accent,
                size = size * 0.9f,
            )
        } else {
            StaticEqBars(accent = accent, size = size * 0.9f)
        }
    }
}

@Composable
private fun ExpandedIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: String?,
    accent: Color,
    shape: Shape,
    background: Color,
    rim: Color,
    size: Float,
    onInteraction: () -> Unit,
    onCollapse: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    val positionMs = player.position.positionMs
    val durationMs = player.durationMs
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    var lyricSubtitle by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val songId = remember(song) { song.videoId.ifBlank { song.title } }
    var markers by remember(songId) { mutableStateOf(MomentMarkers.list(context, songId)) }
    // The player's one-line subtitle is only there once the player itself has
    // lyrics. If it does not, ask every enabled provider once, in the user's
    // own order, so the island still has something to show.
    var fallbackLines by remember(song.videoId) { mutableStateOf<List<LyricLine>>(emptyList()) }
    LaunchedEffect(song.videoId, lyricSubtitle) {
        if (lyricSubtitle != null) return@LaunchedEffect
        fallbackLines = runCatching {
            LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
                prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            )?.lines.orEmpty()
        }.getOrDefault(emptyList())
    }
    val fallbackLine = fallbackLines.lastOrNull { it.timeMs <= positionMs }?.text
    val dismissThreshold = with(LocalDensity.current) { 90.dp.toPx() }
    var dragDown by remember { mutableFloatStateOf(0f) }

    DisposableEffect(controller) {
        val c = controller ?: return@DisposableEffect onDispose {}
        fun sync() {
            lyricSubtitle = c.playlistMetadata?.subtitle?.toString()
        }
        sync()
        val listener = object : Player.Listener {
            override fun onPlaylistMetadataChanged(metadata: MediaMetadata) = sync()
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = sync()
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }

    Column(
        modifier = Modifier
            .widthIn(max = (320 * size).dp)
            .background(background, shape)
            .border(1.dp, rim, shape)
            .clip(shape)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onInteraction() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { onCollapse() })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { dragDown = 0f },
                        onDragEnd = {
                            if (dragDown > dismissThreshold) onCollapse()
                        },
                        onDrag = { change, amount ->
                            dragDown += amount.y
                            if (dragDown <= dismissThreshold) {
                                onDrag(amount.x, minOf(amount.y, 0f))
                            }
                            onInteraction()
                            change.consume()
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size((52 * size).dp)
                    .clip(RoundedCornerShape((14 * size).dp)),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Text(
                    text = song.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = IslandCream,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = IslandCream.copy(alpha = 0.72f),
                )
            }
            IconButton(onClick = onCollapse, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = IslandCream.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
        // Position arrives in coarse updates; animate between them so the
        // thumb glides instead of stepping. A drag still owns the value.
        val smoothProgress by animateFloatAsState(
            targetValue = progress,
            animationSpec = tween(durationMillis = 500, easing = androidx.compose.animation.core.LinearEasing),
            label = "islandProgress",
        )
        Slider(
            value = sliderValue ?: smoothProgress,
            onValueChange = {
                sliderValue = it
                onInteraction()
            },
            onValueChangeFinished = {
                controller?.seekTo(((sliderValue ?: smoothProgress) * durationMs).toLong())
                sliderValue = null
                onInteraction()
            },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .padding(top = 4.dp)
                .height(22.dp),
        )
        Row(
            modifier = Modifier.padding(top = 0.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatIslandMs(((sliderValue ?: smoothProgress) * durationMs).toLong()),
                style = MaterialTheme.typography.labelSmall,
                color = IslandCream.copy(alpha = 0.62f),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatIslandMs(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = IslandCream.copy(alpha = 0.62f),
            )
        }
        Text(
            text = lyricSubtitle?.takeIf { it.startsWith("♪") }?.removePrefix("♪ ") ?: song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            modifier = Modifier
                .padding(top = 2.dp, bottom = 4.dp)
                .basicMarquee(),
        )
        if (markers.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                markers.takeLast(3).forEach { marker ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.16f))
                            .clickable {
                                controller?.seekTo(marker)
                                onInteraction()
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = formatIslandMs(marker),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    onInteraction()
                    controller?.toggleShuffle()
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                    tint = IslandCream.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = {
                    onInteraction()
                    controller?.seekToPreviousMediaItem()
                },
                enabled = player.hasPrevious,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = IslandCream,
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(
                onClick = {
                    onInteraction()
                    if (player.isPlaying) controller?.pause() else controller?.play()
                },
                modifier = Modifier
                    .size(46.dp)
                    .background(accent, RoundedCornerShape(23.dp)),
            ) {
                Icon(
                    imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = IslandBackground,
                    modifier = Modifier.size(26.dp),
                )
            }
            IconButton(
                onClick = {
                    onInteraction()
                    controller?.seekToNextMediaItem()
                },
                enabled = player.hasNext,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = IslandCream,
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(
                onClick = {
                    onInteraction()
                    MomentMarkers.add(context, songId, positionMs)
                    markers = MomentMarkers.list(context, songId)
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = {
                    onInteraction()
                    controller?.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (player.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    contentDescription = null,
                    tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) {
                        IslandCream.copy(alpha = 0.6f)
                    } else {
                        accent
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** A small travelling sine wave, the capsule's "sound wave". */
@Composable
private fun PlayerWave(color: Color, playing: Boolean, size: Float) {
    val transition = rememberInfiniteTransition(label = "playerWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "playerWavePhase",
    )
    Canvas(
        Modifier
            .width((30 * size).dp)
            .height((18 * size).dp),
    ) {
        val path = androidx.compose.ui.graphics.Path()
        val amplitude = if (playing) this.size.height * 0.30f else this.size.height * 0.10f
        val period = this.size.width / 2.2f
        val segments = 40
        for (i in 0..segments) {
            val x = this.size.width * i / segments
            val taper = (minOf(x, this.size.width - x) / (period / 4f)).coerceIn(0f, 1f)
            val y = this.size.height / 2f +
                kotlin.math.sin((x / period + if (playing) phase else 0f) * 2f * Math.PI.toFloat()) * amplitude * taper
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = (2 * size).dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
    }
}

@Composable
private fun EqBars(
    isPlaying: Boolean,
    levels: StateFlow<FloatArray>,
    visualizerLive: StateFlow<Boolean>,
    accent: Color,
    size: Float,
) {
    val live by visualizerLive.collectAsState()
    val magnitudes by levels.collectAsState()
    val transition = rememberInfiniteTransition(label = "islandEq")
    val phases = List(5) { index ->
        transition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(380 + index * 110, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "islandEq$index",
        )
    }
    val presence by animateFloatAsState(
        targetValue = if (isPlaying || live) 1f else 0.72f,
        animationSpec = spring(stiffness = 420f, dampingRatio = 0.85f),
        label = "islandEqPresence",
    )
    Row(
        modifier = Modifier.height((22 * size).dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(5) { index ->
            val level = magnitudes.getOrElse(index) { 0f }
            val target = when {
                live -> 3f + level * 18f
                isPlaying -> 3f + phases[index].value * 18f
                else -> 3f
            }
            val scale by animateFloatAsState(
                targetValue = (target / 21f).coerceIn(0f, 1f) * presence,
                animationSpec = spring(stiffness = 520f, dampingRatio = 0.8f),
                label = "islandEqScale$index",
            )
            EqBar(scale, accent.copy(alpha = if (isPlaying || live) 1f else 0.55f), size)
        }
    }
}

@Composable
private fun EqBar(scale: Float, color: Color, size: Float) {
    // A fixed-height bar scaled from its bottom edge: the layout never
    // changes, so the five bars cannot reflow the island on every frame.
    Box(
        Modifier
            .width((3 * size).dp)
            .height((20 * size).dp)
            .graphicsLayer {
                scaleY = scale.coerceAtLeast(0.04f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }
            .background(color, RoundedCornerShape(1.5.dp)),
    )
}

private fun formatIslandMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private const val IDLE_COLLAPSE_MS = 5_000L
