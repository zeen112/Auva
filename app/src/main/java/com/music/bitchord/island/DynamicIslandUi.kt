package com.music.bitchord.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPosition
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.flow.StateFlow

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
    var expanded by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableLongStateOf(0L) }

    SideEffect { service.onVisibilityChanged(true) }
    LaunchedEffect(expanded && song != null) { service.onExpandedChanged(expanded && song != null) }
    LaunchedEffect(song == null) { if (song == null) expanded = false }
    LaunchedEffect(expanded, interactionTick, song?.videoId, song?.title) {
        if (expanded && song != null) {
            delay(2000)
            expanded = false
        }
    }

    BitChordTheme(darkTheme = true) {
        val accent =
            if (accentArgb == 0) MaterialTheme.colorScheme.primary else Color(accentArgb)
        val shape = RoundedCornerShape((cornerRadius * size).dp)
        val background = Color(0xFF1C1C1E).copy(alpha = opacity)
        val compactHeight by animateDpAsState(
            targetValue = ((if (song == null) 36f else 40f) * size).dp,
            animationSpec = spring(stiffness = 520f, dampingRatio = 0.82f),
            label = "islandHeight",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = when (position) {
                DynamicIslandPosition.TOP_LEFT -> Alignment.TopStart
                DynamicIslandPosition.TOP_CENTER -> Alignment.TopCenter
                DynamicIslandPosition.TOP_RIGHT -> Alignment.TopEnd
            },
        ) {
            AnimatedContent(
                targetState = expanded && song != null,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = spring(stiffness = 520f, dampingRatio = 0.78f))) togetherWith
                        (fadeOut(tween(120)) + scaleOut(targetScale = 0.96f, animationSpec = tween(120))) using
                        SizeTransform(clip = false) { _, _ -> spring(stiffness = 520f, dampingRatio = 0.82f) }
                },
                label = "islandMorph",
            ) { showExpanded ->
                if (showExpanded) {
                    ExpandedIsland(
                        player = player,
                        controller = controller,
                        accent = accent,
                        shape = RoundedCornerShape((28f * size).dp),
                        background = background,
                        size = size,
                        onInteraction = { interactionTick = SystemClock.elapsedRealtime() },
                        onCollapse = { expanded = false },
                        onDrag = service::onDrag,
                    )
                } else if (song == null) {
                    IdleIsland(
                        accent = accent,
                        shape = shape,
                        background = background,
                        size = size,
                        height = compactHeight,
                        onDrag = service::onDrag,
                        onOpen = service::openApp,
                    )
                } else {
                    MiniIsland(
                        player = player,
                        controller = controller,
                        accent = accent,
                        shape = shape,
                        background = background,
                        size = size,
                        height = compactHeight,
                        eqLevels = service.eqLevels,
                        visualizerLive = service.visualizerLive,
                        onExpand = { expanded = true; interactionTick = SystemClock.elapsedRealtime() },
                        onDrag = service::onDrag,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdleIsland(
    accent: Color,
    shape: Shape,
    background: Color,
    size: Float,
    height: Dp,
    onDrag: (Float, Float) -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .widthIn(min = (118 * size).dp, max = (170 * size).dp)
            .height(height)
            .background(background, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clip(shape)
            .pointerInput(Unit) { detectTapGestures(onTap = { onOpen() }) }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size((7 * size).dp)
                .background(accent, RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Auva",
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFF5F4F0),
        )
    }
}

@Composable
private fun MiniIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    accent: Color,
    shape: Shape,
    background: Color,
    size: Float,
    height: Dp,
    eqLevels: StateFlow<FloatArray>,
    visualizerLive: StateFlow<Boolean>,
    onExpand: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    val artwork = rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX)
    Row(
        modifier = Modifier
            .widthIn(min = (210 * size).dp, max = (290 * size).dp)
            .height(height)
            .background(background, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clip(shape)
            .pointerInput(Unit) { detectTapGestures(onTap = { onExpand() }) }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size((30 * size).dp)
                .clip(RoundedCornerShape((9 * size).dp)),
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        ) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF5F4F0),
                modifier = Modifier.basicMarquee(),
            )
            Text(
                text = song.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFF5F4F0).copy(alpha = 0.68f),
            )
        }
        EqBars(
            isPlaying = player.isPlaying,
            levels = eqLevels,
            visualizerLive = visualizerLive,
            accent = accent,
            size = size * 0.9f,
        )
        IconButton(
            onClick = { if (player.isPlaying) controller?.pause() else controller?.play() },
            modifier = Modifier.size((34 * size).dp),
        ) {
            Icon(
                imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color(0xFFF5F4F0),
                modifier = Modifier.size((20 * size).dp),
            )
        }
    }
}

@Composable
private fun ExpandedIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    accent: Color,
    shape: Shape,
    background: Color,
    size: Float,
    onInteraction: () -> Unit,
    onCollapse: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val song = player.song ?: return
    val artwork = rememberRemoteArtworkUrl(song)?.artworkAt(CARD_ART_PX)
    // The playhead alone is read here, so its twice-a-second tick recomposes
    // this card and nothing above it — see PlaybackPosition.
    val positionMs = player.position.positionMs
    val durationMs = player.durationMs
    var sliderValue by remember { mutableStateOf<Float?>(null) }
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
            .widthIn(max = (332 * size).dp)
            .background(background, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clip(shape)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onInteraction() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onDrag(dragAmount.x, dragAmount.y); onInteraction() }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size((58 * size).dp)
                    .clip(RoundedCornerShape((16 * size).dp)),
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
                    color = Color(0xFFF5F4F0),
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFF5F4F0).copy(alpha = 0.72f),
                )
            }
            IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = Color(0xFFF5F4F0).copy(alpha = 0.8f),
                )
            }
        }
        val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
        Slider(
            value = sliderValue ?: progress,
            onValueChange = { sliderValue = it; onInteraction() },
            onValueChangeFinished = {
                controller?.seekTo(((sliderValue ?: progress) * durationMs).toLong())
                sliderValue = null
                onInteraction()
            },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .padding(top = 8.dp)
                .height(28.dp),
        )
        Row(
            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatIslandMs(((sliderValue ?: progress) * durationMs).toLong()),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFF5F4F0).copy(alpha = 0.62f),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatIslandMs(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFF5F4F0).copy(alpha = 0.62f),
            )
        }
        Text(
            text = lyricSubtitle?.takeIf { it.startsWith("♪") }?.removePrefix("♪ ") ?: song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            modifier = Modifier
                .padding(top = 2.dp, bottom = 6.dp)
                .basicMarquee(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onInteraction(); controller?.seekToPreviousMediaItem() },
                enabled = player.hasPrevious,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = Color(0xFFF5F4F0),
                    modifier = Modifier.size(26.dp),
                )
            }
            IconButton(
                onClick = { onInteraction(); if (player.isPlaying) controller?.pause() else controller?.play() },
                modifier = Modifier
                    .size(52.dp)
                    .background(accent, RoundedCornerShape(26.dp)),
            ) {
                Icon(
                    imageVector = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xFF121212),
                    modifier = Modifier.size(28.dp),
                )
            }
            IconButton(
                onClick = { onInteraction(); controller?.seekToNextMediaItem() },
                enabled = player.hasNext,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = Color(0xFFF5F4F0),
                    modifier = Modifier.size(26.dp),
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
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = if (player.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    contentDescription = null,
                    tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) {
                        Color(0xFFF5F4F0).copy(alpha = 0.6f)
                    } else {
                        accent
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }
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
                val height by animateFloatAsState(
                    targetValue = 3f + level * 18f,
                    animationSpec = tween(120),
                    label = "islandEq",
                )
                EqBar(height * size, accent)
            }
        } else if (isPlaying) {
            val transition = rememberInfiniteTransition(label = "islandEq")
            magnitudes.forEachIndexed { index, _ ->
                val phase by transition.animateFloat(
                    initialValue = 0.2f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(380 + index * 110, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "islandEq$index",
                )
                EqBar((3f + phase * 18f) * size, accent)
            }
        } else {
            repeat(magnitudes.size) {
                EqBar(3f * size, accent.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun EqBar(heightDp: Float, color: Color) {
    Box(
        Modifier
            .width(3.dp)
            .height(heightDp.dp)
            .background(color, RoundedCornerShape(1.5.dp)),
    )
}

private fun formatIslandMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
