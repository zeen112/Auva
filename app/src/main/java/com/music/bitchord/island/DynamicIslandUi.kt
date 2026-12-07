package com.music.bitchord.island

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPosition
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.theme.BitChordTheme
import com.music.bitchord.ui.theme.IslandAccentDefault
import com.music.bitchord.ui.theme.IslandBackground
import com.music.bitchord.ui.theme.IslandCream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * The island itself, drawn in the service's overlay window.
 *
 * The island is always dark — it is a piece of the phone's own chrome, not a
 * page — so it brings its own dark theme rather than following the app's.
 * Mini is the pill: artwork, a marquee title, animated EQ bars and
 * play/pause. Expanded is the card: big artwork, a progress slider, full
 * transport, one line of the lyric now being sung, and a close button. Tap
 * toggles between the two; tap outside the card collapses it; drag moves it.
 *
 * One card, not two: expanding animates the same card wider and reveals the
 * extra rows, instead of swapping one composable for another. The window
 * itself stays MATCH_PARENT wide throughout — see
 * [DynamicIslandService.islandParams] — so the resize is pure Compose
 * animation and never a WindowManager relayout.
 *
 * It reads nothing the main UI does not already publish: [PlayerState] from
 * its own MediaController, the lyric line from the session's playlist
 * metadata subtitle (see PlaybackService.updateLyricSubtitle), and the EQ
 * from the service's Visualizer.
 */
@Composable
fun DynamicIslandUi(service: DynamicIslandService) {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song

    val size by AppSettings.dynamicIslandSize.collectAsState()
    val cornerRadius by AppSettings.dynamicIslandCornerRadius.collectAsState()
    val opacity by AppSettings.dynamicIslandOpacity.collectAsState()
    val accentArgb by AppSettings.dynamicIslandAccent.collectAsState()
    val position by AppSettings.dynamicIslandPosition.collectAsState()
    // Hoisted to the service, not a local remember: the expanded state
    // survives the composition being torn down and rebuilt with the window.
    val expanded by service.expanded.collectAsState()

    // No track, no island: the window goes away until a track is playing
    // again, so it never sits empty over other apps.
    LaunchedEffect(song != null) { service.onVisibilityChanged(song != null) }

    if (song == null) return

    // One artwork request for both states, at the card's size: the mini pill
    // reuses the same loaded image instead of fetching a second, smaller one.
    val artwork = rememberRemoteArtworkUrl(song)?.artworkAt(CARD_ART_PX)

    BitChordTheme(darkTheme = true) {
        val accent =
            if (accentArgb == 0) IslandAccentDefault else Color(accentArgb)
        val transition = updateTransition(expanded, label = "islandExpand")
        // Opening rides a soft spring; collapsing is deliberately snappier.
        val expandSpec = spring<Dp>(dampingRatio = 0.8f, stiffness = 350f)
        val collapseSpec = spring<Dp>(dampingRatio = 0.9f, stiffness = 500f)
        val cardWidth by transition.animateDp(
            transitionSpec = { if (targetState) expandSpec else collapseSpec },
            label = "islandWidth",
        ) { if (it) (340 * size).dp else (300 * size).dp }
        val cardCorner by transition.animateDp(
            transitionSpec = { if (targetState) expandSpec else collapseSpec },
            label = "islandCorner",
        ) { (cornerRadius * size).dp }
        val shape = RoundedCornerShape(cardCorner)
        val contentAlpha by transition.animateFloat(
            transitionSpec = { tween(220, easing = FastOutSlowInEasing) },
            label = "islandContentAlpha",
        ) { if (it) 1f else 0f }

        // fillMaxWidth, never fillMaxSize: the window is wrap-content
        // tall, and a full-height root would stretch it over the whole
        // screen and swallow every tap meant for the app underneath.
        // Taps beside the card — inside this strip — collapse it; taps
        // below the strip never reach the window at all.
        Box(
            Modifier
                .fillMaxWidth()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) { service.setExpanded(false) },
            contentAlignment = when (position) {
                DynamicIslandPosition.TOP_LEFT -> Alignment.TopStart
                DynamicIslandPosition.TOP_CENTER -> Alignment.TopCenter
                DynamicIslandPosition.TOP_RIGHT -> Alignment.TopEnd
            },
        ) {
            Box(
                Modifier
                    .width(cardWidth)
                    // The opacity setting dims the whole card — artwork,
                    // text and controls alike — not just its background.
                    .graphicsLayer { alpha = opacity }
                    .background(IslandBackground, shape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
                    .clip(shape)
                    // Taps on the card itself stay on the card: only taps
                    // outside it — on the window's own background — collapse
                    // it. This no-op click consumes the tap so it never
                    // reaches the collapsing handler above.
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { },
            ) {
                Column {
                    MiniIsland(
                        player = player,
                        controller = controller,
                        artwork = artwork,
                        accent = accent,
                        size = size,
                        eqLevels = service.eqLevels,
                        visualizerLive = service.visualizerLive,
                        onExpand = { service.setExpanded(true) },
                        onDrag = service::onDrag,
                    )
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
                    ) {
                        Column(Modifier.graphicsLayer { alpha = contentAlpha }) {
                            ExpandedIsland(
                                player = player,
                                controller = controller,
                                artwork = artwork,
                                accent = accent,
                                size = size,
                                onCollapse = { service.setExpanded(false) },
                                onDrag = service::onDrag,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One artwork image, crossfaded in with a graphics layer when the track
 * changes, so the sleeve never pops from one song to the next.
 */
@Composable
private fun IslandArtwork(model: Any?, modifier: Modifier) {
    key(model) {
        var visible by remember { mutableStateOf(false) }
        val alpha by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(200),
            label = "islandArtwork",
        )
        LaunchedEffect(Unit) { visible = true }
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.graphicsLayer { this.alpha = alpha },
        )
    }
}

@Composable
private fun MiniIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: Any?,
    accent: Color,
    size: Float,
    eqLevels: StateFlow<FloatArray>,
    visualizerLive: StateFlow<Boolean>,
    onExpand: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height((56 * size).dp)
            // One gesture block for tap and drag, in order: two competing
            // pointerInput modifiers raced each other for the same down
            // event, so a drag could arrive as a tap instead. A tap is a
            // down-and-up without moving past the touch slop; anything
            // past it is a drag, and the up is consumed so the tap never
            // also reaches the collapsing handler above this card.
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var dragging = false
                    var last = down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            change.consume()
                            if (!dragging) onExpand()
                            break
                        }
                        val delta = change.position - last
                        if (!dragging && (abs(delta.x) > touchSlop || abs(delta.y) > touchSlop)) {
                            dragging = true
                        }
                        if (dragging) {
                            onDrag(delta.x, delta.y)
                            change.consume()
                            last = change.position
                        }
                    }
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IslandArtwork(
            model = artwork,
            modifier = Modifier
                .size((40 * size).dp)
                .clip(RoundedCornerShape((10 * size).dp)),
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = IslandCream,
                modifier = Modifier.basicMarquee(),
            )
            Text(
                text = song.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = IslandCream.copy(alpha = 0.7f),
            )
        }
        EqBars(
            isPlaying = player.isPlaying,
            levels = eqLevels,
            visualizerLive = visualizerLive,
            accent = accent,
            size = size,
        )
        IconButton(
            onClick = { if (player.isPlaying) controller?.pause() else controller?.play() },
            modifier = Modifier.size((40 * size).dp),
        ) {
            Icon(
                imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = IslandCream,
                modifier = Modifier.size((24 * size).dp),
            )
        }
    }
}

@Composable
private fun ExpandedIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: Any?,
    accent: Color,
    size: Float,
    onCollapse: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    var lyricSubtitle by remember { mutableStateOf<String?>(null) }

    // The lyric line rides the session's playlist-metadata subtitle, which
    // the service rewrites as the lines turn over — see
    // PlaybackService.updateLyricSubtitle. No lyrics, no line: the subtitle
    // is the artist then, and the row shows the artist instead.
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
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IslandArtwork(
                model = artwork,
                modifier = Modifier
                    .size((96 * size).dp)
                    .clip(RoundedCornerShape((16 * size).dp)),
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = song.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = IslandCream,
                )
                Text(
                    text = song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = IslandCream.copy(alpha = 0.7f),
                )
            }
            IconButton(onClick = onCollapse, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = IslandCream.copy(alpha = 0.8f),
                )
            }
        }
        IslandProgressSlider(
            controller = controller,
            player = player,
            accent = accent,
        )
        // One line of the lyric now being sung; the artist when there is none.
        Text(
            text = lyricSubtitle?.takeIf { it.startsWith("♪") }?.removePrefix("♪ ") ?: song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            modifier = Modifier
                .padding(top = 4.dp, bottom = 8.dp)
                .basicMarquee(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { controller?.seekToPreviousMediaItem() },
                enabled = player.hasPrevious,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = IslandCream,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(
                onClick = { if (player.isPlaying) controller?.pause() else controller?.play() },
                modifier = Modifier
                    .size(64.dp)
                    .background(accent, RoundedCornerShape(32.dp)),
            ) {
                Icon(
                    imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xFF121212),
                    modifier = Modifier.size(32.dp),
                )
            }
            IconButton(
                onClick = { controller?.seekToNextMediaItem() },
                enabled = player.hasNext,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = IslandCream,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(
                onClick = {
                    controller?.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                },
                modifier = Modifier.size(48.dp),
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
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/**
 * The progress slider, alone with the playhead: the position is read here,
 * not at the card's root, so its twice-a-second tick recomposes this slider
 * and nothing above it — and between the 500 ms reports the playhead is
 * carried forward on the frame clock, so the thumb glides instead of jumping
 * every half second.
 */
@Composable
private fun IslandProgressSlider(
    controller: androidx.media3.session.MediaController?,
    player: PlayerState,
    accent: Color,
) {
    val durationMs = player.durationMs
    val position = player.position
    val baseMs = position.positionMs
    val sampledAtNanos = position.sampledAtNanos
    val playing = player.isPlaying
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    var nowNanos by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(playing, baseMs) {
        while (playing) {
            nowNanos = System.nanoTime()
            delay(100)
        }
    }
    val interpolatedMs = if (playing) {
        (baseMs + (nowNanos - sampledAtNanos) / 1_000_000L).coerceAtLeast(baseMs)
    } else {
        baseMs
    }
    val progress = if (durationMs > 0) interpolatedMs.toFloat() / durationMs else 0f
    Slider(
        value = sliderValue ?: progress,
        onValueChange = { sliderValue = it },
        onValueChangeFinished = {
            controller?.seekTo(((sliderValue ?: progress) * durationMs).toLong())
            sliderValue = null
        },
        colors = SliderDefaults.colors(
            thumbColor = accent,
            activeTrackColor = accent,
            inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
        ),
        modifier = Modifier.padding(top = 12.dp),
    )
    Row(
        modifier = Modifier.padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = formatIslandMs(
                ((sliderValue ?: progress) * durationMs).toLong(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = IslandCream.copy(alpha = 0.7f),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = formatIslandMs(durationMs),
            style = MaterialTheme.typography.bodySmall,
            color = IslandCream.copy(alpha = 0.7f),
        )
    }
}

/** The EQ bars: the Visualizer's magnitudes while it holds, else bars animated from the playing state. */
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
    Row(
        modifier = Modifier.height((22 * size).dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (live) {
            magnitudes.forEach { level ->
                EqBarAnimated(
                    targetScale = (3f + level * 18f) / 22f,
                    color = accent,
                    size = size,
                )
            }
        } else if (isPlaying) {
            val transition = rememberInfiniteTransition(label = "islandEq")
            magnitudes.forEachIndexed { index, _ ->
                EqBarIdle(transition = transition, index = index, color = accent, size = size)
            }
        } else {
            repeat(magnitudes.size) {
                EqBar(scale = 3f / 22f, color = accent.copy(alpha = 0.5f), size = size)
            }
        }
    }
}

/** A live bar: its animation lives in this child, not in the loop above. */
@Composable
private fun EqBarAnimated(targetScale: Float, color: Color, size: Float) {
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(120),
        label = "islandEq",
    )
    EqBar(scale = scale, color = color, size = size)
}

/** A fallback bar: its phase comes from the shared infinite transition. */
@Composable
private fun EqBarIdle(
    transition: androidx.compose.animation.core.InfiniteTransition,
    index: Int,
    color: Color,
    size: Float,
) {
    val phase by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(380 + index * 110, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "islandEq$index",
    )
    EqBar(scale = (3f + phase * 18f) / 22f, color = color, size = size)
}

/**
 * One bar at a fixed height: the level is a vertical scale around its base,
 * never a height change, so a frame of bars costs no remeasure.
 */
@Composable
private fun EqBar(scale: Float, color: Color, size: Float) {
    Box(
        Modifier
            .width(3.dp)
            .height((22 * size).dp)
            .graphicsLayer {
                scaleY = scale.coerceIn(0f, 1.05f)
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .background(color, RoundedCornerShape(1.5.dp)),
    )
}

private fun formatIslandMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
