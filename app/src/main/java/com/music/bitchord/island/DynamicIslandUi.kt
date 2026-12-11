package com.music.bitchord.island

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import android.provider.Settings
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.media3.session.SessionCommand
import coil3.compose.AsyncImage
import com.music.bitchord.auth.SignedIn
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.IslandShapeMode
import com.music.bitchord.data.settings.DynamicIslandPreset
import com.music.bitchord.playback.ACTION_TOGGLE_FAVORITE
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.playback.toggleShuffle
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The island's own palette, independent of the app theme underneath it. */
val IslandBackground = Color(0xFF121212)
val IslandCream = Color(0xFFF5F4F0)

/** Cream, not the app's primary: in dark mode that primary is white. */
val IslandAccentDefault = IslandCream

/** The reference's expansion curve: fast out of the gate, long soft landing. */
val IslandMorphEasing = CubicBezierEasing(0.18f, 0f, 0.22f, 1f)

/** Size morph duration, opening is the longer half. */
private const val ISLAND_OPEN_MS = 300
private const val ISLAND_CLOSE_MS = 220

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
        val shapeMode by AppSettings.islandShapeMode.collectAsState()
        val notchTop by AppSettings.islandNotchTopRadius.collectAsState()
        val textColorArgb by AppSettings.dynamicIslandTextColor.collectAsState()
        val secondaryColorArgb by AppSettings.dynamicIslandSecondaryColor.collectAsState()
        val edgeThickness by AppSettings.dynamicIslandEdgeThickness.collectAsState()
        val edgeColorArgb by AppSettings.dynamicIslandEdgeColor.collectAsState()
        val glowEnabled by AppSettings.dynamicIslandGlowEnabled.collectAsState()
        val glowIntensity by AppSettings.dynamicIslandGlowIntensity.collectAsState()
        val glowColorArgb by AppSettings.dynamicIslandGlowColor.collectAsState()
        val artShape by AppSettings.dynamicIslandArtShape.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableLongStateOf(0L) }
    // The expanded card's buttons only separate once the morph settles.
    var settledOpen by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        settledOpen = false
        if (expanded) {
            delay(ISLAND_OPEN_MS.toLong())
            settledOpen = true
        }
    }
    // Hidden only while Auva itself is on screen. When there's no song we
    // still show the idle pill (so the island is discoverable), and when a
    // song is loaded it stays visible across pauses/track changes.
    val appOpen by IslandAppState.appOpen.collectAsState()
    // Closed while the music is stopped or paused, back when it plays again:
    // a short settle keeps a track change or a buffer from blinking it.
    val playing = player.isPlaying
    val wantsPlaying = player.playWhenReady
    var playingSettled by remember { mutableStateOf(playing) }
    LaunchedEffect(playing, wantsPlaying) {
        when {
            // Music stopped on purpose (pause, audio-focus loss): close at
            // once, no settle — the island should not linger over the app
            // that just took the audio.
            !wantsPlaying -> playingSettled = false
            playing -> playingSettled = true
            // Still wants to play but not sounding yet (buffering, track
            // change): settle briefly so the island does not blink.
            else -> {
                delay(600)
                if (!playing) playingSettled = false
            }
        }
    }
    val gone = appOpen || !playingSettled

    LaunchedEffect(expanded, interactionTick, song?.videoId, song?.title) {
        if (expanded && song != null) {
            delay(IDLE_COLLAPSE_MS)
            expanded = false
            host.onExpandedChanged(false)
        }
    }

    BitChordTheme(darkTheme = true) {
        val accent = when {
            accentArgb != 0 -> Color(accentArgb)
            preset == DynamicIslandPreset.TERANG -> Color(0xFF1C1C1E)
            else -> IslandAccentDefault
        }
        // The corner animates with the morph, like the reference's shape:
        // it reads at draw time, so a state change repaints the outline
        // instead of rebuilding the island.
        val animatedCorner by animateDpAsState(
            targetValue = (if (expanded && song != null) 36 * size else cornerRadius * size).dp,
            animationSpec = tween(
                durationMillis = if (expanded) ISLAND_OPEN_MS else ISLAND_CLOSE_MS,
                easing = IslandMorphEasing,
            ),
            label = "islandCorner",
        )
        val shape: Shape = remember(animatedCorner, shapeMode, notchTop, size) {
            if (shapeMode == IslandShapeMode.NOTCH) {
                // "Pony": flat along the top edge like the pre-14 Pro notch,
                // round only where it leaves the screen.
                RoundedCornerShape(
                    topStart = (notchTop * size).dp,
                    topEnd = (notchTop * size).dp,
                    bottomEnd = animatedCorner,
                    bottomStart = animatedCorner,
                )
            } else {
                RoundedCornerShape(animatedCorner)
            }
        }
        // 6 preset styles (Apple-like)
        val coverAccent = if (accentArgb != 0) Color(accentArgb) else Color(0xFF6CB8FF)
        val background = when (preset) {
            DynamicIslandPreset.KLASIK -> Color(0xFF000000).copy(alpha = opacity)
            DynamicIslandPreset.KACA -> Color(0xFF101010).copy(alpha = opacity.coerceAtMost(0.68f))
            DynamicIslandPreset.WARNA_SAMPUL -> coverAccent.copy(alpha = opacity.coerceAtMost(0.92f))
            DynamicIslandPreset.TERANG -> Color(0xFFF5F5F5).copy(alpha = opacity)
            DynamicIslandPreset.KACA_CAIR -> Color(0xFF0B1220).copy(alpha = opacity.coerceAtMost(0.58f))
            DynamicIslandPreset.WARNA_SENDIRI -> {
                val a = if (accentArgb != 0) Color(accentArgb) else Color(0xFF3A7AFE)
                a.copy(alpha = opacity.coerceAtMost(0.94f))
            }
        }
        val rim = when {
            edgeColorArgb != 0 -> Color(edgeColorArgb)
            preset == DynamicIslandPreset.KLASIK -> Color.White.copy(alpha = 0.14f)
            preset == DynamicIslandPreset.TERANG -> Color(0xFF1C1C1E).copy(alpha = 0.16f)
            preset == DynamicIslandPreset.KACA -> Color.White.copy(alpha = 0.30f)
            preset == DynamicIslandPreset.KACA_CAIR -> Color.White.copy(alpha = 0.45f)
            preset == DynamicIslandPreset.WARNA_SAMPUL -> Color.White.copy(alpha = 0.28f)
            preset == DynamicIslandPreset.WARNA_SENDIRI -> Color.White.copy(alpha = 0.26f)
            else -> Color.White.copy(alpha = 0.12f)
        }
        val textColor = when {
            textColorArgb != 0 -> Color(textColorArgb)
            preset == DynamicIslandPreset.TERANG -> Color(0xFF111111)
            else -> IslandCream
        }
        val backgroundBrush: Brush = when (preset) {
            DynamicIslandPreset.WARNA_SENDIRI -> {
                val a = if (accentArgb != 0) Color(accentArgb) else Color(0xFF3A7AFE)
                val b = if (secondaryColorArgb != 0) Color(secondaryColorArgb) else Color(0xFF8A5CFF)
                Brush.linearGradient(
                    listOf(a.copy(alpha = opacity.coerceAtMost(0.94f)), b.copy(alpha = opacity.coerceAtMost(0.94f))),
                )
            }
            DynamicIslandPreset.WARNA_SAMPUL -> {
                Brush.linearGradient(
                    listOf(
                        coverAccent.copy(alpha = opacity.coerceAtMost(0.96f)),
                        coverAccent.copy(alpha = (opacity * 0.72f).coerceAtMost(0.88f)),
                    ),
                )
            }
            else -> SolidColor(background)
        }
        // One surface sized by two animated values, like the reference:
        // the capsule is 170x37 at any state (playing or paused alike), the
        // card opens to nearly the screen width, and an idle island with
        // nothing playing tucks until only the pill over the camera is left.
        // Content crossfades inside that surface, so opening and closing
        // travel the same path and neither steps through layout changes.
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        // Leave a small side margin so the expanded card does not feel edge-to-edge.
        val expandedWidth = (screenWidthDp - 18).dp
        val morphSpec = tween<androidx.compose.ui.unit.Dp>(
            durationMillis = if (expanded) ISLAND_OPEN_MS else ISLAND_CLOSE_MS,
            easing = IslandMorphEasing,
        )
        // Starts at the tallest the card can be and shrinks to the measured
        // content: a first frame that is too short would clip the card.
        var expandedHeightDp by remember { mutableFloatStateOf(460f) }
        val targetWidth = when {
            gone -> 0.dp
            expanded && song != null -> expandedWidth
            else -> (170 * size).dp
        }
        val targetHeight = when {
            gone -> 0.dp
            expanded && song != null -> expandedHeightDp.dp
            else -> (37 * size).dp
        }
        // Keep the host window exactly as tall as the settled card: when
        // the lyric line is toggled off the card shrinks, and the window
        // must shrink with it instead of leaving space under the controls.
        LaunchedEffect(expandedHeightDp, expanded) {
            if (expanded) host.onExpandedHeightChanged(expandedHeightDp)
        }
        val surfaceWidth by animateDpAsState(targetWidth, morphSpec, "islandWidth")
        // While the card is open, height changes come from its content
        // (lyrics toggled, markers), not from opening/closing: a short settle
        // keeps the window glued to the card instead of leaving dead space
        // under the controls for a whole open-duration.
        val heightSpec = if (expanded && settledOpen) {
            // Content-driven change (lyrics off, markers): snap so the
            // material is never a frame behind the measured content.
            androidx.compose.animation.core.snap<androidx.compose.ui.unit.Dp>()
        } else {
            morphSpec
        }
        val surfaceHeight by animateDpAsState(targetHeight, heightSpec, "islandHeight")
        val contentAlpha by animateFloatAsState(
            targetValue = if (gone) 0f else 1f,
            animationSpec = tween(400, easing = IslandMorphEasing),
            label = "islandContentAlpha",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer(alpha = opacity)

                .padding(horizontal = 4.dp, vertical = 2.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            // While expanded, the window strip around the card is a tap
            // target that collapses it; collapsed, the window wraps the pill
            // and nothing extra is ever in the way.
            if (expanded) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(expanded) {
                            detectTapGestures(onTap = {
                                expanded = false
                                host.onExpandedChanged(false)
                            })
                        },
                )
            }
            val scene = when {
                expanded && song != null -> 2
                song != null -> 1
                else -> 0
            }
            val borderWidth = edgeThickness.coerceIn(0, 6).dp
            Box(
                Modifier
                    .width(surfaceWidth)
                    .height(surfaceHeight)
                    .then(
                        if (glowEnabled && glowIntensity > 0f) {
                            Modifier.border(
                                width = (borderWidth.value + 2f).dp,
                                color = (if (glowColorArgb != 0) Color(glowColorArgb) else accent).copy(alpha = 0.18f * glowIntensity),
                                shape = shape,
                            )
                        } else Modifier,
                    )
                    .background(backgroundBrush, shape)
                    .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, rim, shape) else Modifier)
                    .clip(shape),
                contentAlignment = Alignment.TopCenter,
            ) {
                AnimatedContent(
                    targetState = scene,
                    transitionSpec = {
                        if (targetState == 2) {
                            (fadeIn(tween(200, easing = IslandMorphEasing)) +
                                slideInVertically(
                                    animationSpec = tween(ISLAND_OPEN_MS, easing = IslandMorphEasing),
                                ) { it / 18 }) togetherWith
                                fadeOut(tween(200)) using
                                SizeTransform(clip = false) { _, _ -> snap() }
                        } else if (initialState == 2) {
                            fadeIn(tween(200, easing = IslandMorphEasing)) togetherWith
                                (fadeOut(tween(150)) +
                                    slideOutVertically(
                                        animationSpec = tween(ISLAND_CLOSE_MS, easing = IslandMorphEasing),
                                    ) { -it / 18 }) using
                                SizeTransform(clip = false) { _, _ -> snap() }
                        } else {
                            (fadeIn(tween(200, easing = IslandMorphEasing)) +
                                slideInVertically(
                                    animationSpec = tween(ISLAND_OPEN_MS, easing = IslandMorphEasing),
                                ) { it / 18 }) togetherWith
                                fadeOut(tween(160)) using
                                SizeTransform(clip = false) { _, _ -> snap() }
                        }
                    },
                    label = "islandMorph",
                ) { showScene ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer(alpha = contentAlpha),
                    ) {
                        when (showScene) {
                            0 -> IdleIsland(
                                accent = accent,
                                textColor = textColor,
                                size = size,
                                onOpen = host::openApp,
                            )
                            2 -> ExpandedIsland(
                                player = player,
                                controller = controller,
                                artwork = artwork,
                                accent = accent,
                                textColor = textColor,
                                preset = preset,
                                accentArgb = accentArgb,
                                artShape = artShape,
                                size = size,
                                settledOpen = settledOpen,
                                onInteraction = { interactionTick = SystemClock.elapsedRealtime() },
                                onCollapse = {
                                    expanded = false
                                    host.onExpandedChanged(false)
                                },
                                onOpenApp = host::openApp,
                                onContentHeight = { heightDp ->
                                    expandedHeightDp = heightDp.coerceIn(110f, 460f)
                                },
                            )
                            else -> MiniIsland(
                                player = player,
                                artwork = artwork,
                                accent = accent,
                                size = size,
                                artShape = artShape,
                                eqLevels = (host as? DynamicIslandService)?.eqLevels,
                                visualizerLive = (host as? DynamicIslandService)?.visualizerLive,
                                onExpand = {
                                    // Grow the window first, then animate inside it.
                                    host.onExpandedChanged(true)
                                    expanded = true
                                    interactionTick = SystemClock.elapsedRealtime()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdleIsland(
    accent: Color,
    textColor: Color,
    size: Float,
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
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onOpen() },
                    onDoubleTap = {
                        val entries = IslandWidget.entries
                        IslandWidgets.select(entries[(entries.indexOf(widget) + 1) % entries.size])
                    },
                )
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
            color = textColor,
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

@Composable
private fun MiniIsland(
    player: PlayerState,
    artwork: String?,
    accent: Color,
    size: Float,
    artShape: Int,
    eqLevels: StateFlow<FloatArray>?,
    visualizerLive: StateFlow<Boolean>?,
    onExpand: () -> Unit,
) {
    val song = player.song ?: return
    val active = player.isPlaying
    Row(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onExpand() }) }
            .padding(horizontal = (if (active) 8f else 6f).dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(((if (active) 23 else 20) * size).dp)
                .clip(if (artShape == 1) CircleShape else RoundedCornerShape((6 * size).dp)),
        )
        // Push the bars to the right edge: with the title gone the row
        // otherwise packed them right beside the sleeve.
        Spacer(Modifier.weight(1f))
        if (eqLevels != null && visualizerLive != null) {
            EqBars(
                isPlaying = active,
                levels = eqLevels,
                visualizerLive = visualizerLive,
                accent = accent,
                size = size * 0.9f,
            )
        } else {
            FrequencyBars(color = accent, playing = active, size = size * 0.9f)
        }
    }
}

@Composable
private fun ExpandedIsland(
    player: PlayerState,
    controller: androidx.media3.session.MediaController?,
    artwork: String?,
    accent: Color,
    textColor: Color,
    preset: DynamicIslandPreset,
    accentArgb: Int,
    artShape: Int,
    size: Float,
    settledOpen: Boolean,
    onInteraction: () -> Unit,
    onCollapse: () -> Unit,
    onOpenApp: () -> Unit,
    onContentHeight: (Float) -> Unit = {},
) {
    val controlTint = textColor
    val song = player.song ?: return
    val positionMs = player.position.positionMs
    val durationMs = player.durationMs
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    var lyricSubtitle by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val signedIn by SignedIn.state(context).collectAsState()
    val likeOverrides by LikeState.overrides.collectAsState()
    val offlineLiked by OfflinePlaylists.liked.collectAsState()
    val liked = song.localUri?.let { it in offlineLiked }
        ?: (likeOverrides[song.videoId] == LikeStatus.LIKE)
    val canLike = song.localUri != null || signedIn
    val songId = remember(song) { song.videoId.ifBlank { song.title } }
    var markers by remember(songId) { mutableStateOf(MomentMarkers.list(context, songId)) }
    val lyricShown by AppSettings.islandLyricsShown.collectAsState()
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

    val contentDensity = LocalDensity.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Unbounded on purpose: measured against the surface's animating
            // height, the card's own height fed back into the surface and
            // collapsed it to the minimum, which cut the transport controls
            // off (they drew over the seek row). Measured freely, the height
            // is the content's real one and the window grows to match.
            .wrapContentHeight(unbounded = true)
            .animateContentSize(animationSpec = tween(220, easing = IslandMorphEasing))
            .onSizeChanged { measured ->
                // This Column wraps its content, so this is the card's real
                // height (lyrics off included), not the surface it sits in.
                onContentHeight(measured.height / contentDensity.density)
            }
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onCollapse() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size((60 * size).dp)
                    .clip(if (artShape == 1) CircleShape else RoundedCornerShape((14 * size).dp))
                    .clickable { onOpenApp() },
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 10.dp, top = 6.dp),
            ) {
                Text(
                    text = song.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = textColor.copy(alpha = 0.72f),
                )
            }
            FrequencyBars(color = accent, playing = player.isPlaying, size = size)
            IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Tutup",
                    tint = textColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(19.dp),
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            val shownMs = (((sliderValue ?: smoothProgress) * durationMs).toLong()).coerceIn(0L, durationMs.coerceAtLeast(0L))
            Text(
                text = formatIslandMs(shownMs),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = textColor.copy(alpha = 0.62f),
                maxLines = 1,
                modifier = Modifier.widthIn(min = 34.dp),
            )
            PlayerWaveSeek(
                fraction = sliderValue ?: smoothProgress,
                playing = player.isPlaying,
                color = if (preset == DynamicIslandPreset.TERANG) (if (accentArgb != 0) Color(accentArgb) else Color(0xFF1C1C1E)) else accent,
                scale = size,
                onDragFraction = {
                    sliderValue = it
                    onInteraction()
                },
                onSeek = { fraction ->
                    controller?.seekTo((fraction * durationMs).toLong())
                    sliderValue = null
                    onInteraction()
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "-" + formatIslandMs((durationMs - shownMs).coerceAtLeast(0L)),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = textColor.copy(alpha = 0.62f),
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 38.dp),
            )
        }
        val lyricText = lyricSubtitle?.takeIf { it.startsWith("♪") }?.removePrefix("♪ ")
            ?: fallbackLine
            ?: song.artist
        AnimatedVisibility(
            visible = lyricShown,
            enter = fadeIn(tween(180, easing = IslandMorphEasing)) +
                expandVertically(
                    animationSpec = tween(220, easing = IslandMorphEasing),
                    expandFrom = Alignment.Top,
                ),
            exit = fadeOut(tween(140)) +
                shrinkVertically(
                    animationSpec = tween(180, easing = IslandMorphEasing),
                    shrinkTowards = Alignment.Top,
                ),
        ) {
            AnimatedContent(
                targetState = lyricText,
                transitionSpec = {
                    (fadeIn(tween(180, easing = IslandMorphEasing)) +
                        slideInVertically(tween(220, easing = IslandMorphEasing)) { it / 4 }) togetherWith
                        fadeOut(tween(120))
                },
                label = "islandLyric",
            ) { text ->
                Text(
                    text = text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
            }
        }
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
        if (!settledOpen) {
            // One piece while the card is still opening; the buttons only
            // separate once the morph has settled, so nothing chases.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(textColor.copy(alpha = 0.10f)),
            )
        } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onInteraction(); controller?.toggleShuffle() },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        tint = if (controller?.shuffleModeEnabled == true) accent else controlTint.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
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
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = if (player.repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = null,
                        tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) {
                            controlTint.copy(alpha = 0.6f)
                        } else {
                            accent
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = {
                        onInteraction()
                        MomentMarkers.add(context, songId, positionMs)
                        markers = MomentMarkers.list(context, songId)
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onInteraction(); controller?.seekToPreviousMediaItem() },
                    enabled = player.hasPrevious,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = null,
                        tint = if (player.hasPrevious) controlTint else controlTint.copy(alpha = 0.35f),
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
                        tint = if (player.hasNext) controlTint else controlTint.copy(alpha = 0.35f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canLike) {
                        IconButton(
                            onClick = {
                                onInteraction()
                                if (song.localUri != null) {
                                    OfflinePlaylists.toggleLike(song)
                                } else {
                                    controller?.sendCustomCommand(
                                        SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                                        Bundle.EMPTY,
                                    )
                                }
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = if (liked) SfIcons.HeartFill else SfIcons.Heart,
                                contentDescription = if (liked) "Hapus dari yang disukai" else "Suka",
                                tint = if (liked) accent else controlTint.copy(alpha = 0.7f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            AppSettings.setIslandLyricsShown(!lyricShown)
                            onInteraction()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = SfIcons.MusicNote,
                            contentDescription = "Tampilkan/sembunyikan lirik",
                            tint = if (lyricShown) accent else controlTint.copy(alpha = 0.5f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
        }
    }
}

/** Moving frequency bars, like a tiny spectrum analyser in the capsule. */
@Composable
private fun FrequencyBars(color: Color, playing: Boolean, size: Float) {
    val transition = rememberInfiniteTransition(label = "freqBars")
    val phases = List(4) { index ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(340 + index * 90, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "freqBar$index",
        )
    }
    Row(
        modifier = Modifier.height((20 * size).dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(4) { index ->
            val target = if (playing) 0.30f + phases[index].value * 0.70f else 0.16f
            val scale by animateFloatAsState(
                targetValue = target,
                animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
                label = "freqBarScale$index",
            )
            EqBar(scale, color, size)
        }
    }
}

/**
 * The reference's wave seekbar: a sine line that fills to the playhead,
 * brightens toward white, and grows a dot while dragged.
 */
@Composable
private fun PlayerWaveSeek(
    fraction: Float,
    playing: Boolean,
    color: Color,
    scale: Float,
    onDragFraction: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val transition = rememberInfiniteTransition(label = "seekWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "seekWavePhase",
    )
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    Box(
        modifier
            .height((24 * scale).dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragCancel = { dragging = null },
                    onDragEnd = { dragging?.let(onSeek); dragging = null },
                    onDrag = { change, _ ->
                        val value = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragging = value
                        onDragFraction(value)
                        change.consume()
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val end = this.size.width * shown
            val centerY = this.size.height / 2f
            val thickness = (if (dragging != null) 4f else 3f).dp.toPx() * scale
            val waveColor = androidx.compose.ui.graphics.lerp(color, Color.White, 0.4f)
            drawLine(
                Color.White.copy(alpha = 0.24f),
                androidx.compose.ui.geometry.Offset(end, centerY),
                androidx.compose.ui.geometry.Offset(this.size.width, centerY),
                thickness,
                androidx.compose.ui.graphics.StrokeCap.Round,
            )
            if (end > 0f) {
                drawLine(
                    waveColor,
                    androidx.compose.ui.geometry.Offset(0f, centerY),
                    androidx.compose.ui.geometry.Offset(end, centerY),
                    thickness,
                    androidx.compose.ui.graphics.StrokeCap.Round,
                )
                drawCircle(
                    waveColor,
                    (if (dragging != null) 4f else 3f).dp.toPx() * scale,
                    androidx.compose.ui.geometry.Offset(end, centerY),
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
