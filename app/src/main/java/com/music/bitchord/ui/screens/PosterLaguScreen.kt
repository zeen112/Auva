package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.ui.components.floatingBarInsets
import com.music.bitchord.data.settings.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.rotate
import android.content.ContentValues
import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.poster.BackgroundMode
import com.music.bitchord.ui.poster.CardPlacement
import com.music.bitchord.ui.poster.PosterArtwork
import com.music.bitchord.ui.poster.GlassStyle
import com.music.bitchord.ui.poster.PosterArrangement
import com.music.bitchord.ui.poster.PosterAspect
import com.music.bitchord.ui.poster.PosterColor
import com.music.bitchord.ui.poster.PosterFormat
import com.music.bitchord.ui.poster.PosterLight
import com.music.bitchord.ui.poster.PosterLook
import com.music.bitchord.ui.poster.PosterMotion
import com.music.bitchord.ui.poster.PosterQuality
import com.music.bitchord.ui.poster.PosterState
import com.music.bitchord.ui.poster.PosterText
import com.music.bitchord.ui.poster.ShareAudio
import com.music.bitchord.ui.poster.ShareFormat
import com.music.bitchord.ui.poster.ShareQuality
import com.music.bitchord.ui.poster.posterCards
import com.music.bitchord.ui.poster.preparePosterArtwork
import com.music.bitchord.ui.poster.renderPosterFrame
import com.music.bitchord.ui.poster.renderPosterOverlayLayer
import com.music.bitchord.ui.poster.renderPosterPersonLayer
import com.music.bitchord.ui.poster.renderPosterPhotoLayer
import com.music.bitchord.ui.player.exportPosterVideo
import com.music.bitchord.ui.player.shareVideoIntent
import com.music.bitchord.ui.replay.cacheForSharing
import com.music.bitchord.ui.replay.sendIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

private enum class PosterTab(val label: String) {
    PHOTO("Foto"), CARD("Kartu"), CARD_STYLE("Gaya kartu"), BACKGROUND("Gaya latar"),
    EFFECT("Efek"), TEXT("Teks"), STICKER("Stiker"), SONG("Lagu"),
}

/**
 * Poster lagu: a photo, glass song cards over it, and the controls that shape
 * both. The preview is the same renderer the export uses, just smaller.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosterLaguScreen(
    songs: List<Song>,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // The host's list padding reserves 210dp at the bottom for the floating
    // bars; inside this studio that read as a dead black block under the
    // controls. Keep only the bars' own height (+ the mini player when one
    // is loaded) so the studio runs down to the bars instead of stopping
    // a screenful above them.
    val posterPadding = PaddingValues(
        top = contentPadding.calculateTopPadding(),
        bottom = floatingBarInsets.asPaddingValues().calculateBottomPadding() +
            if (songs.isNotEmpty()) 84.dp else 0.dp,
    )
    val imageQualityTier by AppSettings.imageQuality.collectAsStateWithLifecycle()
    val shareVideoQuality by AppSettings.shareVideoQuality.collectAsStateWithLifecycle()
    val previewWidthPx = when (imageQualityTier) {
        "TINGGI" -> 780
        "RENDAH" -> 360
        else -> 540
    }
    var state by remember { mutableStateOf(PosterState()) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var tab by remember { mutableStateOf(PosterTab.PHOTO) }
    var previewRunning by remember { mutableStateOf(true) }
    var shareOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableFloatStateOf(0f) }
    var previewTick by remember { mutableIntStateOf(0) }
    // True while a card or a text layer is being dragged, so the animated
    // preview pauses and the gesture never competes with a bitmap redraw.
    var interacting by remember { mutableStateOf(false) }
    // Which text layer the text tab's controls act on. UI-only: the layer's
    // position and rotation live in [PosterState].
    var selectedTextId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(previewRunning, interacting) {
        if (!previewRunning || interacting) return@LaunchedEffect
        while (true) {
            delay(250)
            previewTick++
        }
    }

    val chosen = remember(songs) { songs.distinctBy { it.videoId } }
    var picked by remember { mutableStateOf(listOfNotNull(chosen.firstOrNull())) }
    val selected: Set<String> = picked.map { it.videoId }.toSet()
    fun togglePick(song: Song) {
        picked = if (picked.any { it.videoId == song.videoId }) {
            picked.filterNot { it.videoId == song.videoId }
        } else if (picked.size < PosterState.MAX_SONGS) {
            picked + song
        } else {
            picked
        }
    }
    var picking by remember { mutableStateOf(true) }
    val posterSongs = picked

    // Set when a photo is picked so the cutout can run; background tetap foto asli.
    var autoCutoutPending by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            photoUri = uri
            videoUri = null
            autoCutoutPending = true
            state = state.copy(background = BackgroundMode.ORIGINAL)
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            videoUri = uri
            photoUri = null
        }
    }

    // A row's own thumbnail is used as it is; remote-library tracks that have
    // none resolve theirs through the app's existing artwork helper, so the
    // poster never draws an empty sleeve for a song the rest of the app shows.
    val resolvedArt = posterSongs.map { rememberRemoteArtworkUrl(it) }
    val artworkSongs = remember(posterSongs, resolvedArt) {
        posterSongs.mapIndexed { index, song ->
            if (song.thumbnailUrl == null && resolvedArt[index] != null) {
                song.copy(thumbnailUrl = resolvedArt[index])
            } else {
                song
            }
        }
    }
    // Decode once per media choice; slider changes reuse these bitmaps.
    val loaded by produceState<PosterArtwork?>(null, photoUri, videoUri, artworkSongs) {
        value = preparePosterArtwork(context, photoUri, videoUri, artworkSongs, state)
    }
    val artwork = loaded?.copy(state = state)
    LaunchedEffect(loaded, autoCutoutPending) {
        val art = loaded
        if (autoCutoutPending && art != null && art.photo != null) {
            autoCutoutPending = false
            if (art.person != null && state.background == BackgroundMode.ORIGINAL) {
                state = state.copy(background = BackgroundMode.BLURRED_COVER)
            }
        }
    }

    // Satu kunci untuk semua ekspor/simpan agar file output tidak saling menimpa.
    val exportLock = remember { Mutex() }
    // Offset foto digambar lewat graphicsLayer; bitmap dirender pada offset 0 agar drag/slider tidak memicu render ulang.
    val previewOffsetX = remember { Animatable(state.offsetX) }
    val previewOffsetY = remember { Animatable(state.offsetY) }
    LaunchedEffect(state.offsetX, interacting) {
        if (!interacting && previewOffsetX.value != state.offsetX) {
            previewOffsetX.animateTo(
                state.offsetX,
                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
            )
        }
    }
    LaunchedEffect(state.offsetY, interacting) {
        if (!interacting && previewOffsetY.value != state.offsetY) {
            previewOffsetY.animateTo(
                state.offsetY,
                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
            )
        }
    }
    val renderBaseState = remember(
        state.aspect, state.quality, state.scale, state.fillScreen, state.rotation, state.mirror,
        state.motion, state.dim, state.blur, state.cardLight, state.light, state.arrangement,
        state.cardSeed, state.cardOffsets, state.glass, state.perspective, state.thickness,
        state.glassBlur, state.turbidity, state.corner, state.reflection, state.focusDepth,
        state.shadowStrength, state.shadowBlur, state.shadowDistance, state.shadowAngle,
        state.background, state.vignette, state.look, state.color, state.keyLight, state.glow,
        state.stickers, state.format,
    ) {
        state.copy(texts = emptyList(), offsetX = 0f, offsetY = 0f)
    }
    val previewArtwork = artwork?.copy(state = renderBaseState)
    var previewPhoto by remember { mutableStateOf<Pair<Bitmap, Int>?>(null) }
    var previewPerson by remember { mutableStateOf<Pair<Bitmap, Int>?>(null) }
    var previewOverlay by remember { mutableStateOf<Pair<Bitmap, Int>?>(null) }
    val previewPhotoBuffers = remember { arrayOfNulls<Bitmap>(2) }
    val previewPersonBuffers = remember { arrayOfNulls<Bitmap>(2) }
    val previewOverlayBuffers = remember { arrayOfNulls<Bitmap>(2) }
    var previewPhotoIndex by remember { mutableIntStateOf(0) }
    var previewPersonIndex by remember { mutableIntStateOf(0) }
    var previewOverlayIndex by remember { mutableIntStateOf(0) }
    val previewPhotoLock = remember { Mutex() }
    val previewPersonLock = remember { Mutex() }
    val previewOverlayLock = remember { Mutex() }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            previewPhotoBuffers.forEach { it?.recycle() }
            previewPersonBuffers.forEach { it?.recycle() }
            previewOverlayBuffers.forEach { it?.recycle() }
            previewPhotoBuffers[0] = null
            previewPhotoBuffers[1] = null
            previewPersonBuffers[0] = null
            previewPersonBuffers[1] = null
            previewOverlayBuffers[0] = null
            previewOverlayBuffers[1] = null
        }
    }

    LaunchedEffect(loaded?.photo, loaded?.songs, renderBaseState.aspect, renderBaseState.quality, renderBaseState.scale, renderBaseState.fillScreen, renderBaseState.rotation, renderBaseState.mirror, renderBaseState.motion, renderBaseState.dim, renderBaseState.blur, renderBaseState.background, renderBaseState.vignette, previewTick, previewWidthPx) {
        val rendered = withContext(Dispatchers.Default) {
            previewPhotoLock.withLock {
                previewArtwork?.let {
                    val width = previewWidthPx
                    val height = (width / it.state.aspect.ratio).roundToInt().coerceAtLeast(2)
                    val oldWidth = previewPhotoBuffers[0]?.width
                    val oldHeight = previewPhotoBuffers[0]?.height
                    if (oldWidth != width || oldHeight != height) {
                        previewPhotoBuffers[0] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewPhotoBuffers[1] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewPhotoIndex = 0
                    }
                    val index = previewPhotoIndex
                    previewPhotoIndex = 1 - index
                    val target = previewPhotoBuffers[index]!!
                    renderPosterPhotoLayer(it, width, height, previewTick * 250L, into = target, fast = true) to previewTick
                }
            }
        }
        if (rendered != null) previewPhoto = rendered
    }

    LaunchedEffect(loaded?.person, loaded?.photo, renderBaseState.aspect, renderBaseState.scale, renderBaseState.fillScreen, renderBaseState.rotation, renderBaseState.mirror, renderBaseState.motion, previewTick, previewWidthPx) {
        val rendered = withContext(Dispatchers.Default) {
            previewPersonLock.withLock {
                previewArtwork?.let {
                    val width = previewWidthPx
                    val height = (width / it.state.aspect.ratio).roundToInt().coerceAtLeast(2)
                    val oldWidth = previewPersonBuffers[0]?.width
                    val oldHeight = previewPersonBuffers[0]?.height
                    if (oldWidth != width || oldHeight != height) {
                        previewPersonBuffers[0] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewPersonBuffers[1] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewPersonIndex = 0
                    }
                    val index = previewPersonIndex
                    previewPersonIndex = 1 - index
                    val target = previewPersonBuffers[index]!!
                    renderPosterPersonLayer(it, width, height, previewTick * 250L, into = target, fast = true) to previewTick
                }
            }
        }
        if (rendered != null) previewPerson = rendered
    }

    LaunchedEffect(previewArtwork, state.aspect, previewTick, previewWidthPx) {
        val rendered = withContext(Dispatchers.Default) {
            previewOverlayLock.withLock {
                previewArtwork?.let {
                    val width = previewWidthPx
                    val height = (width / it.state.aspect.ratio).roundToInt().coerceAtLeast(2)
                    val oldWidth = previewOverlayBuffers[0]?.width
                    val oldHeight = previewOverlayBuffers[0]?.height
                    if (oldWidth != width || oldHeight != height) {
                        previewOverlayBuffers[0] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewOverlayBuffers[1] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        previewOverlayIndex = 0
                    }
                    val index = previewOverlayIndex
                    previewOverlayIndex = 1 - index
                    val target = previewOverlayBuffers[index]!!
                    renderPosterOverlayLayer(it, width, height, previewTick * 250L, into = target, fast = true) to previewTick
                }
            }
        }
        if (rendered != null) previewOverlay = rendered
    }
    val cardPlacements = posterCards(posterSongs.size, state.cardSeed, state.arrangement)

    fun snapshot(full: Boolean): Bitmap? {
        val art = artwork ?: return null
        val aspect = state.aspect
        val width = if (full) aspect.width else previewWidthPx
        val height = if (full) aspect.height else (width / aspect.ratio).roundToInt().coerceAtLeast(2)
        return renderPosterFrame(art, width, height, 0L)
    }

    fun save() {
        if (saving || exporting) return
        saving = true
        saveProgress = 0f
        scope.launch {
            var snapshotBitmap: Bitmap? = null
            var reusable: Bitmap? = null
            var outFile: File? = null
            try {
                exportLock.withLock {
                    val art = artwork
                    if (art == null) {
                        Toast.makeText(context, "Poster belum siap", Toast.LENGTH_SHORT).show()
                        return@withLock
                    }
                    // The Gerakan setting decides what a save means: a still image
                    // for Diam, a short looping video for Bergerak. Saving a still
                    // while the preview moved was the reported mismatch.
                    if (state.motion == PosterMotion.MOVE) {
                        val (w, h) = videoSize(state.aspect, ShareQuality.HD720)
                        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
                        outFile = File(folder, "Auva-poster-${System.currentTimeMillis()}.mp4")
                        reusable = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val frameBitmap = reusable!!
                        // 16 seconds: the shortest a poster clip is worth saving as
                        // a video, and long enough for the slow drift to read.
                        val durationMs = 16_000L
                        val ok = exportPosterVideo(
                            context = context,
                            song = posterSongs.firstOrNull(),
                            startMs = 0L,
                            durationMs = durationMs,
                            withAudio = false,
                            width = w,
                            height = h,
                            fps = 30,
                            out = outFile!!,
                        ) { timeMs ->
                            saveProgress = (timeMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            renderPosterFrame(art, w, h, timeMs, into = frameBitmap, fast = true)
                        }
                        val saved = ok && withContext(Dispatchers.IO) { savePosterVideo(context, outFile!!) }
                        Toast.makeText(
                            context,
                            if (saved) "Video poster disimpan" else "Gagal menyimpan video",
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        saveProgress = 0.3f
                        snapshotBitmap = withContext(Dispatchers.Default) { snapshot(true) }
                        val bitmap = snapshotBitmap
                        if (bitmap == null) {
                            Toast.makeText(context, "Poster belum siap", Toast.LENGTH_SHORT).show()
                            return@withLock
                        }
                        saveProgress = 0.8f
                        val saved = withContext(Dispatchers.IO) { savePoster(context, bitmap, state.format) }
                        Toast.makeText(
                            context,
                            if (saved) "Berhasil disimpan" else "Gagal menyimpan",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            } finally {
                runCatching { reusable?.recycle() }
                runCatching { snapshotBitmap?.recycle() }
                runCatching { outFile?.delete() }
                saving = false
                saveProgress = 0f
            }
        }
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    if (picking) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(posterPadding)
                .imePadding(),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Rounded.ArrowBack,
                            contentDescription = "Kembali",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        text = "Pilih lagu",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "Pilih maksimal 5 lagu yang akan masuk ke poster.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                var query by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari lagu di internet…") },
                    singleLine = true,
                    colors = posterFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                val searchResults by produceState(initialValue = emptyList<Song>(), query) {
                    value = if (query.isBlank()) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                YtMusicRepository.search(query.trim(), SearchFilter.SONGS)
                                    .getOrNull()
                                    ?.filterIsInstance<SearchResult.Track>()
                                    ?.map { it.song }
                                    .orEmpty()
                            }.getOrDefault(emptyList())
                        }
                    }
                }
                val atLimit = selected.size >= PosterState.MAX_SONGS
                (chosen + searchResults).distinctBy { it.videoId }.forEach { song ->
                    val isPicked = song.videoId in selected
                    PosterPickRow(
                        song = song,
                        picked = isPicked,
                        dimmed = atLimit && !isPicked,
                        onClick = { togglePick(song) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            Button(
                onClick = { picking = false },
                enabled = selected.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text("Lanjut")
            }
        }
    } else {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(posterPadding)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PosterHeader(
            onBack = { picking = true },
            onSave = { shareOpen = true },
        )

        val photoImage = previewPhoto?.first
        val overlayImage = previewOverlay?.first
        val covers = artwork?.songs?.map { it.cover }.orEmpty()
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .heightIn(min = 260.dp, max = 560.dp)
                .aspectRatio(state.aspect.ratio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val canDragPhoto = photoUri != null || videoUri != null
            if (photoImage != null) {
                Image(
                    bitmap = photoImage.asImageBitmap(),
                    contentDescription = "Pratinjau foto poster",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = (previewOffsetX.value / 100f) * size.width
                            translationY = (previewOffsetY.value / 100f) * size.height
                        },
                )
            } else {
                Text(
                    "Menyiapkan poster…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (overlayImage != null) {
                Image(
                    bitmap = overlayImage.asImageBitmap(),
                    contentDescription = "Pratinjau elemen poster",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val personImage = previewPerson?.first
            if (personImage != null) {
                Image(
                    bitmap = personImage.asImageBitmap(),
                    contentDescription = "Pratinjau subjek poster",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = (previewOffsetX.value / 100f) * size.width
                            translationY = (previewOffsetY.value / 100f) * size.height
                        },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (canDragPhoto) {
                            Modifier.pointerInput(canDragPhoto, maxWidth, maxHeight) {
                                detectDragGestures(
                                    onDragStart = { interacting = true },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        val dx = amount.x / size.width * 100f
                                        val dy = amount.y / size.height * 100f
                                        val nx = (previewOffsetX.value + dx).coerceIn(-50f, 50f)
                                        val ny = (previewOffsetY.value + dy).coerceIn(-50f, 50f)
                                        scope.launch { previewOffsetX.snapTo(nx) }
                                        scope.launch { previewOffsetY.snapTo(ny) }
                                    },
                                    onDragEnd = {
                                        val nx = previewOffsetX.value.coerceIn(-50f, 50f)
                                        val ny = previewOffsetY.value.coerceIn(-50f, 50f)
                                        scope.launch {
                                            previewOffsetX.snapTo(nx)
                                            previewOffsetY.snapTo(ny)
                                        }
                                        state = state.copy(offsetX = nx, offsetY = ny)
                                        interacting = false
                                    },
                                    onDragCancel = {
                                        val nx = previewOffsetX.value.coerceIn(-50f, 50f)
                                        val ny = previewOffsetY.value.coerceIn(-50f, 50f)
                                        scope.launch {
                                            previewOffsetX.snapTo(nx)
                                            previewOffsetY.snapTo(ny)
                                        }
                                        state = state.copy(offsetX = nx, offsetY = ny)
                                        interacting = false
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
            )
            PosterCardDragLayer(
                songs = posterSongs,
                covers = covers,
                placements = cardPlacements,
                offsets = state.cardOffsets,
                onOffsetsChange = { state = state.copy(cardOffsets = it) },
                onInteractingChange = { interacting = it },
                perspective = state.perspective,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
            )
            run {
                state.texts.forEach { layer ->
                    PosterTextLayer(
                        layer = layer,
                        selected = selectedTextId == layer.id,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        onSelect = { selectedTextId = layer.id },
                        onChange = { updated ->
                            state = state.copy(
                                texts = state.texts.map { if (it.id == updated.id) updated else it },
                            )
                        },
                        onInteractingChange = { interacting = it },
                    )
                }
            }
            if (saving) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.CircularProgressIndicator(
                        progress = { saveProgress },
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                    Text(
                        text = "Menyimpan ${(saveProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                var ratioMenu by remember { mutableStateOf(false) }
                PosterChip(
                    label = state.aspect.label,
                    selected = false,
                    onClick = { ratioMenu = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownMenu(expanded = ratioMenu, onDismissRequest = { ratioMenu = false }) {
                    PosterAspect.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                state = state.copy(aspect = option)
                                ratioMenu = false
                            },
                            trailingIcon = if (option == state.aspect) {
                                { Icon(Icons.Rounded.Check, null) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            PosterChip(
                label = "Acak desain",
                selected = false,
                onClick = { state = state.randomized() },
                icon = { Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PosterTab.entries.forEach { entry ->
                PosterChip(
                    label = entry.label,
                    selected = tab == entry,
                    onClick = { tab = entry },
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            when (tab) {
                PosterTab.PHOTO -> PhotoTab(
                    state = state,
                    onChange = { state = it },
                    onPickPhoto = { photoPicker.launch("image/*") },
                    onPickVideo = { videoPicker.launch("video/*") },
                    onClear = { photoUri = null; videoUri = null },
                    subjectStatus = when {
                        photoUri == null && videoUri == null -> null
                        loaded == null -> "Memproses objek utama…"
                        loaded?.person != null -> "Objek utama terdeteksi dan dipotong otomatis"
                        else -> "Objek utama tidak terdeteksi — foto dipakai utuh"
                    },
                )
                PosterTab.CARD -> CardTab(
                    state = state,
                    onChange = { state = it },
                )
                PosterTab.CARD_STYLE -> CardStyleTab(state) { state = it }
                PosterTab.BACKGROUND -> BackgroundTab(state) { state = it }
                PosterTab.EFFECT -> EffectTab(state) { state = it }
                PosterTab.TEXT -> TextTab(
                    state = state,
                    onChange = { state = it },
                    selectedTextId = selectedTextId,
                    onSelect = { selectedTextId = it },
                )
                PosterTab.STICKER -> StickerTab(state) { state = it }
                PosterTab.SONG -> SongTab(
                    songs = posterSongs,
                    selected = selected,
                    onToggle = { id ->
                        posterSongs.firstOrNull { it.videoId == id }?.let { togglePick(it) }
                    },
                )
            }
            // The player bar and the fade under it are drawn over the page by
            // the host, so the last control has to be able to scroll clear of
            // them, not just to the padded edge of this list.
            Spacer(Modifier.height(120.dp))
        }
    }
    }

    }
    if (shareOpen) {
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            // Swiping it away mid-export would strand the job: the sheet
            // only hides once the work is done.
            confirmValueChange = { value ->
                !((saving || exporting) && value == androidx.compose.material3.SheetValue.Hidden)
            },
        )
        var format by remember { mutableStateOf(ShareFormat.VIDEO) }
        var duration by remember { mutableIntStateOf(16) }
        var audio by remember { mutableStateOf(ShareAudio.SONG) }
        var songIndex by remember { mutableIntStateOf(0) }
        var startMs by remember { mutableLongStateOf(113_000L) }
        var quality by remember {
            mutableStateOf(if (shareVideoQuality == "1080p") ShareQuality.Q2K else ShareQuality.HD720)
        }
        var fps by remember { mutableIntStateOf(30) }
        var exportProgress by remember { mutableFloatStateOf(0f) }
        val shareSongs = posterSongs.ifEmpty { chosen }
        val safeSongIndex = songIndex.coerceIn(0, (shareSongs.size - 1).coerceAtLeast(0))
        if (songIndex != safeSongIndex) {
            songIndex = safeSongIndex
        }
        // While something is being made the sheet stays: closing it would
        // hide the only progress the user has and leave the work running
        // with no way to see how it went.
        ModalBottomSheet(
            onDismissRequest = { if (!exporting && !saving) shareOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.padding(horizontal = 22.dp)) {
                Text(
                    "Simpan poster",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(16.dp))
                Text("Format", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                SegmentedControl(
                    options = ShareFormat.entries.map { it.label },
                    selectedIndex = format.ordinal,
                    onSelect = { format = ShareFormat.entries[it] },
                )
                if (format != ShareFormat.IMAGE) {
                    Spacer(Modifier.height(16.dp))
                    Text("Durasi", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = listOf("16 dtk", "20 dtk", "30 dtk"),
                        selectedIndex = when (duration) { 16 -> 0; 20 -> 1; else -> 2 },
                        onSelect = { duration = listOf(16, 20, 30)[it] },
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Suara", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = ShareAudio.entries.map { it.label },
                        selectedIndex = audio.ordinal,
                        onSelect = { audio = ShareAudio.entries[it] },
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Pilih lagu", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    // Every song on the poster, not a sample of three: the
                    // user picked them, so all of them are choosable.
                    if (shareSongs.isEmpty()) {
                        Text(
                            "Belum ada lagu dipilih.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            shareSongs.forEachIndexed { index, song ->
                                PosterChip(
                                    label = song.title.take(18),
                                    selected = songIndex == index,
                                    onClick = { songIndex = index },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SliderRow(
                        icon = SfIcons.MusicNote,
                        title = "Mulai dari",
                        value = clock(startMs),
                        sliderValue = startMs.toFloat(),
                        onSliderValue = { startMs = it.toLong() },
                        valueRange = 0f..600_000f,
                        steps = 0,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Kualitas", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = ShareQuality.entries.map { it.label },
                        selectedIndex = quality.ordinal,
                        onSelect = { quality = ShareQuality.entries[it] },
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("FPS", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = listOf("24", "30", "60"),
                        selectedIndex = when (fps) { 24 -> 0; 30 -> 1; else -> 2 },
                        onSelect = { fps = listOf(24, 30, 60)[it] },
                    )
                    Spacer(Modifier.height(12.dp))
                    val (w, h) = videoSize(state.aspect, quality)
                    // Honest ballpark: the encoder targets roughly this
                    // bitrate at each tier, so the estimate scales with
                    // duration, quality and (a little) with fps.
                    val videoMbps = if (quality == ShareQuality.Q2K) 10.0 else 5.5
                    val fpsFactor = fps / 30.0
                    val audioKbps = if (audio == ShareAudio.SONG) 128.0 else 0.0
                    val bytes = ((videoMbps * fpsFactor + audioKbps / 1000.0) * 1_000_000.0 / 8.0 * duration).toLong()
                    Text(
                        "$w x $h px · $fps fps · $duration dtk · ±${"%.1f".format(bytes / 1_000_000.0)} MB",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (exporting) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { exportProgress },
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(
                            "${(exportProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = {
                        if (saving || exporting) return@Button
                        val shareSongsNow = posterSongs.ifEmpty { chosen }
                        val selectedSong = shareSongsNow.getOrNull(songIndex.coerceIn(0, (shareSongsNow.size - 1).coerceAtLeast(0)))
                        if (format == ShareFormat.IMAGE) {
                            exporting = true
                            exportProgress = 0f
                            scope.launch {
                                var bitmap: Bitmap? = null
                                try {
                                    exportLock.withLock {
                                        exportProgress = 0.3f
                                        bitmap = withContext(Dispatchers.Default) { snapshot(true) }
                                        val result = bitmap
                                        if (result == null) {
                                            Toast.makeText(context, "Poster belum siap", Toast.LENGTH_SHORT).show()
                                            return@withLock
                                        }
                                        exportProgress = 0.8f
                                        val saved = withContext(Dispatchers.IO) { savePoster(context, result, state.format) }
                                        exportProgress = 1f
                                        Toast.makeText(
                                            context,
                                            if (saved) "Poster disimpan" else "Gagal menyimpan poster",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        // Kept open on failure so the user can retry.
                                        if (saved) shareOpen = false
                                    }
                                } finally {
                                    runCatching { bitmap?.recycle() }
                                    exporting = false
                                }
                            }
                            return@Button
                        }
                        if (audio == ShareAudio.SONG && selectedSong == null) {
                            Toast.makeText(context, "Pilih lagu untuk audio dulu", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        exporting = true
                        exportProgress = 0f
                        scope.launch {
                            var reusable: Bitmap? = null
                            var out: File? = null
                            try {
                                exportLock.withLock {
                                    val art = artwork
                                    if (art == null) {
                                        Toast.makeText(context, "Poster belum siap", Toast.LENGTH_SHORT).show()
                                        return@withLock
                                    }
                                    val (w, h) = videoSize(state.aspect, quality)
                                    val folder = File(context.cacheDir, "shared").apply { mkdirs() }
                                    out = File(folder, "Auva-poster-${System.currentTimeMillis()}.mp4")
                                    reusable = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    val frameBitmap = reusable!!
                                    val ok = exportPosterVideo(
                                        context = context,
                                        song = selectedSong,
                                        startMs = startMs,
                                        durationMs = duration.toLong() * 1000L,
                                        withAudio = audio == ShareAudio.SONG,
                                        width = w,
                                        height = h,
                                        fps = fps,
                                        out = out!!,
                                    ) { timeMs ->
                                        exportProgress = (timeMs.toFloat() / (duration * 1000f)).coerceIn(0f, 1f)
                                        renderPosterFrame(art, w, h, timeMs, into = frameBitmap, fast = true)
                                    }
                                    if (ok) {
                                        val saved = withContext(Dispatchers.IO) { savePosterVideo(context, out!!) }
                                        exportProgress = 1f
                                        val noAudioSource = audio == ShareAudio.SONG && selectedSong?.localUri.isNullOrBlank() && withContext(Dispatchers.IO) { com.music.bitchord.ui.player.posterHasShareAudio(selectedSong) } == false
                                        val message = when {
                                            !saved -> "Gagal menyimpan video"
                                            audio == ShareAudio.SONG && noAudioSource -> "Video disimpan tanpa audio (sumber audio tidak tersedia)"
                                            else -> "Video poster disimpan"
                                        }
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        if (saved) shareOpen = false
                                    } else {
                                        Toast.makeText(context, "Gagal membuat video", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } finally {
                                runCatching { reusable?.recycle() }
                                runCatching { out?.delete() }
                                exporting = false
                            }
                        }
                    },
                    enabled = !exporting && !saving,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(
                        when {
                            exporting -> "Membuat… ${(exportProgress * 100).toInt()}%"
                            format == ShareFormat.IMAGE -> "Simpan gambar"
                            format == ShareFormat.MOTION -> "Simpan foto bergerak"
                            else -> "Simpan video"
                        },
                    )
                }
                TextButton(
                    onClick = { if (!exporting && !saving) shareOpen = false },
                    enabled = !exporting && !saving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Batal")
                }
                Spacer(Modifier.height(26.dp))
            }
        }
    }
}

@Composable
private fun PosterHeader(
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = "Kembali",
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(
            "Poster lagu",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.onBackground)
                .clickable(onClick = onSave)
                .padding(horizontal = 18.dp, vertical = 9.dp),
        ) {
            Text(
                "Simpan",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.background,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun PosterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    // Every state names both colours explicitly. Leaving the label or an icon
    // to LocalContentColor defaulted them to black, which vanished on the
    // dark surfaces the poster studio is drawn on.
    val container = if (selected) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        selected -> MaterialTheme.colorScheme.background
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            icon?.invoke()
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Explicit colours for the poster's text fields, in every focus state. */
/** Explicit colours for the poster's text fields, in every focus state. */
@Composable
private fun posterFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * One card over the preview: the sleeve itself is the drag target, so the
 * whole card area moves, and it follows the finger 1:1 while held. Position is
 * committed to [PosterState] on release, keyed by the song's video id.
 */
@Composable
private fun PosterCardDragTarget(
    song: Song,
    cover: Bitmap?,
    place: CardPlacement,
    visualScale: Float,
    committed: Pair<Float, Float>,
    onCommit: (Pair<Float, Float>) -> Unit,
    onInteractingChange: (Boolean) -> Unit,
    maxWidth: Dp,
    maxHeight: Dp,
) {
    var dragOffset by remember(song.videoId) { mutableStateOf(0f to 0f) }
    var dragging by remember(song.videoId) { mutableStateOf(false) }
    val shown = if (dragging) {
        (committed.first + dragOffset.first) to (committed.second + dragOffset.second)
    } else {
        committed
    }
    val cardW = maxWidth * 0.27f * visualScale
    val cardH = cardW * 1.36f
    // A finger is wider than the card looks: the touch box is padded all
    // round while the visible card keeps its exact size inside it, so a
    // grab that lands just beside the card still starts the drag instead
    // of feeling like the card refused to move.
    val grabPad = 14.dp
    Box(
        Modifier
            .offset(
                x = maxWidth * (place.x + shown.first) - cardW / 2 - grabPad,
                y = maxHeight * (place.y + shown.second) - cardH / 2 - grabPad,
            )
            .size(cardW + grabPad * 2, cardH + grabPad * 2)
            .zIndex(if (dragging) 1f else 0f)
            .rotate(place.rotation)
            .pointerInput(song.videoId, committed, maxWidth, maxHeight) {
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        dragOffset = 0f to 0f
                        onInteractingChange(true)
                    },
                    onDrag = { change, amount ->
                        // Consumed, so nothing behind the preview (a parent
                        // scroll, a tap guard) can take the gesture over.
                        change.consume()
                        dragOffset = (dragOffset.first + amount.x / density / maxWidth.value) to
                            (dragOffset.second + amount.y / density / maxHeight.value)
                    },
                    onDragEnd = {
                        onCommit(
                            (committed.first + dragOffset.first) to
                                (committed.second + dragOffset.second),
                        )
                        dragging = false
                        dragOffset = 0f to 0f
                        onInteractingChange(false)
                    },
                    onDragCancel = {
                        dragging = false
                        dragOffset = 0f to 0f
                        onInteractingChange(false)
                    },
                )
            }
            .padding(grabPad),
    ) {
        // The ghost mirrors the rendered card (glass ground, sleeve on top,
        // title under it) instead of stretching the sleeve over the whole
        // card, which read as a different picture jumping under the finger.
        // The ghost is the rendered card in miniature: modest corners (a
        // fixed 12dp on a ~60dp card rounded it into a capsule), the sleeve in
        // the top half, then title, artist and the progress line.
        val ghostShape = RoundedCornerShape(cardW * 0.10f)
        Box(
            Modifier
                .fillMaxSize()
                // Invisible while at rest: the preview bitmap already draws
                // this card, and a second, static copy over it read as two
                // cards, one still and one moving with the poster's motion.
                .graphicsLayer { alpha = if (dragging) 1f else 0f }
                .clip(ghostShape)
                .background(Color(0xFF1B1B1D))
                .then(
                    if (dragging) Modifier.border(1.5.dp, Color.White, ghostShape)
                    else Modifier,
                ),
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(4.dp)
                        .fillMaxWidth()
                        .fillMaxHeight(0.44f)
                        .clip(RoundedCornerShape(cardW * 0.05f)),
                )
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp, vertical = 4.dp),
            ) {
                Text(
                    song.title,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(1.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.55f)),
                )
            }
        }
    }
}

/** The drag targets for every card on the poster, drawn over the preview. */
@Composable
private fun PosterCardDragLayer(
    songs: List<Song>,
    covers: List<Bitmap?>,
    placements: List<CardPlacement>,
    offsets: Map<String, Pair<Float, Float>>,
    onOffsetsChange: (Map<String, Pair<Float, Float>>) -> Unit,
    onInteractingChange: (Boolean) -> Unit,
    perspective: Float,
    maxWidth: Dp,
    maxHeight: Dp,
) {
    songs.forEachIndexed { index, song ->
        val place = placements.getOrNull(index) ?: return@forEachIndexed
        PosterCardDragTarget(
            song = song,
            cover = covers.getOrNull(index),
            place = place,
            // The renderer scales the card by the perspective too; matching it
            // keeps the ghost exactly over the card it is dragging.
            visualScale = place.scale * (0.9f + perspective / 100f * 0.2f),
            committed = offsets[song.videoId] ?: (0f to 0f),
            onCommit = { offset -> onOffsetsChange(offsets + (song.videoId to offset)) },
            onInteractingChange = onInteractingChange,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
        )
    }
}

/**
 * One text layer over the preview: drag moves it, and the round handle above a
 * selected layer rotates it. Both follow the finger and commit on release, so
 * the bitmap preview is only re-rendered once per gesture.
 */
@Composable
private fun PosterTextLayer(
    layer: PosterText,
    selected: Boolean,
    maxWidth: Dp,
    maxHeight: Dp,
    onSelect: () -> Unit,
    onChange: (PosterText) -> Unit,
    onInteractingChange: (Boolean) -> Unit,
) {
    var dragOffset by remember(layer.id) { mutableStateOf(0f to 0f) }
    var dragRotation by remember(layer.id) { mutableFloatStateOf(0f) }
    var dragging by remember(layer.id) { mutableStateOf(false) }
    val x = (layer.x + if (dragging) dragOffset.first / maxWidth.value else 0f).coerceIn(0f, 1f)
    val y = (layer.y + if (dragging) dragOffset.second / maxHeight.value else 0f).coerceIn(0f, 1f)
    val rotation = layer.rotation + if (dragging) dragRotation else 0f
    val overlayWidth = (maxWidth.value * 0.55f).coerceIn(110f, 240f).dp
    val textFrameHeight = 36.dp
    // Room above the text for the rotation handle, so the handle stays inside
    // the hit area's bounds and can actually receive touches.
    val handleRoom = 34.dp
    Box(
        Modifier
            .offset(
                x = maxWidth * x - overlayWidth / 2,
                y = maxHeight * y - textFrameHeight / 2 - handleRoom,
            )
            .size(overlayWidth, textFrameHeight + handleRoom)
            .rotate(rotation)
            // A tap selects the layer without starting a drag.
            .pointerInput(layer.id) {
                detectTapGestures(onPress = { onSelect() })
            }
            // One finger pans, two fingers pan + rotate together: the
            // transform detector reports both deltas per event, and the
            // layer follows live, committing once on release.
            .pointerInput(layer.id, layer.x, layer.y, maxWidth, maxHeight) {
                detectTransformGestures(panZoomLock = true) { _, pan, _, gestureRotation ->
                    if (!dragging) {
                        dragging = true
                        dragOffset = 0f to 0f
                        dragRotation = 0f
                        onSelect()
                        onInteractingChange(true)
                    }
                    dragOffset = (dragOffset.first + pan.x / density) to
                        (dragOffset.second + pan.y / density)
                    dragRotation += gestureRotation
                }
                if (dragging) {
                    onChange(
                        layer.copy(
                            x = (layer.x + dragOffset.first / maxWidth.value).coerceIn(0f, 1f),
                            y = (layer.y + dragOffset.second / maxHeight.value).coerceIn(0f, 1f),
                            rotation = normalizeRotation(layer.rotation + dragRotation),
                        ),
                    )
                    dragging = false
                    dragOffset = 0f to 0f
                    dragRotation = 0f
                    onInteractingChange(false)
                }
            },
    ) {
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .zIndex(2f)
                    .pointerInput(layer.id, layer.rotation) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = true
                                dragRotation = 0f
                                onInteractingChange(true)
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragRotation += (amount.x + amount.y) * 0.35f
                            },
                            onDragEnd = {
                                onChange(layer.copy(rotation = normalizeRotation(layer.rotation + dragRotation)))
                                dragging = false
                                dragRotation = 0f
                                onInteractingChange(false)
                            },
                            onDragCancel = {
                                dragging = false
                                dragRotation = 0f
                                onInteractingChange(false)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SfIcons.Cached,
                    contentDescription = "Putar teks",
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        // The text's own frame, at the bottom of the hit area. It is always
        // drawn (not only while held): an invisible layer can't be grabbed,
        // which read as "the text can't be moved". The preview bitmap
        // excludes texts, so this Compose copy is the one true picture.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(textFrameHeight)
                .then(
                    if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = layer.text.ifBlank { "Teks" },
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .background(
                        Color.Black.copy(alpha = if (dragging || selected) 0.45f else 0.3f),
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** Wraps any angle into the -180..180 range the text controls use. */
private fun normalizeRotation(degrees: Float): Float {
    var value = degrees % 360f
    if (value > 180f) value -= 360f
    if (value < -180f) value += 360f
    return value
}

@Composable
private fun PhotoTab(
    state: PosterState,
    onChange: (PosterState) -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onClear: () -> Unit,
    subjectStatus: String?,
) {
    subjectStatus?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        PosterChip("Ganti foto", false, onPickPhoto)
        PosterChip("Pilih video", false, onPickVideo)
        PosterChip("Hapus foto", false, onClear)
    }
    Spacer(Modifier.height(8.dp))
    PosterChip("Kembalikan latar", false, { onChange(state.copy(background = BackgroundMode.ORIGINAL, offsetX = 0f, offsetY = 0f)) })
    Spacer(Modifier.height(16.dp))
    Text("Tingkatkan kualitas", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = PosterQuality.entries.map { it.label },
        selectedIndex = state.quality.ordinal,
        onSelect = { onChange(state.copy(quality = PosterQuality.entries[it])) },
    )
    SliderRow(SfIcons.MotionPhotosOff, "Ukuran", "${state.scale.roundToInt()}%", state.scale, { onChange(state.copy(scale = it)) }, 40f..200f, 0)
    SliderRow(SfIcons.GraphicEq, "Geser kiri-kanan", "${state.offsetX.roundToInt()}%", state.offsetX, { onChange(state.copy(offsetX = it)) }, -50f..50f, 0)
    SliderRow(SfIcons.GraphicEq, "Geser atas-bawah", "${state.offsetY.roundToInt()}%", state.offsetY, { onChange(state.copy(offsetY = it)) }, -50f..50f, 0)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PosterChip("Isi layar", state.fillScreen, onClick = { onChange(state.copy(fillScreen = true)) })
        PosterChip("Tampilkan utuh", !state.fillScreen, onClick = { onChange(state.copy(fillScreen = false)) })
        PosterChip("Putar", state.rotation != 0f, onClick = { onChange(state.copy(rotation = (state.rotation + 90f) % 360f)) })
        PosterChip("Cermin", state.mirror, onClick = { onChange(state.copy(mirror = !state.mirror)) })
    }
    Spacer(Modifier.height(16.dp))
    Text("Gerakan foto", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = PosterMotion.entries.map { it.label },
        selectedIndex = state.motion.ordinal,
        onSelect = { onChange(state.copy(motion = PosterMotion.entries[it])) },
    )
    Spacer(Modifier.height(16.dp))
    Text("Latar", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 20.sp))
    SliderRow(SfIcons.Brightness, "Redup", "${state.dim.roundToInt()}%", state.dim, { onChange(state.copy(dim = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.BlurOn, "Buram", "${state.blur.roundToInt()}%", state.blur, { onChange(state.copy(blur = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.AutoAwesome, "Cahaya kartu", "${state.cardLight.roundToInt()}%", state.cardLight, { onChange(state.copy(cardLight = it)) }, 0f..100f, 0)
}

@Composable
private fun CardTab(state: PosterState, onChange: (PosterState) -> Unit) {
    Text(
        "Ketuk kartu untuk mengubahnya",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    Text("Susunan", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PosterArrangement.entries.forEach { preset ->
            PosterChip(preset.label, state.arrangement == preset, onClick = {
                onChange(state.copy(arrangement = preset, cardOffsets = emptyMap()))
            })
        }
        // Puts every card back where its template put it. It never re-rolls
        // the layout: that is what "Acak desain" is for.
        PosterChip("Susun ulang", false, { onChange(state.copy(cardOffsets = emptyMap())) }, icon = {
            Icon(SfIcons.Cached, null, modifier = Modifier.size(16.dp))
        })
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Geser kartu di pratinjau untuk memindahkannya.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CardStyleTab(state: PosterState, onChange: (PosterState) -> Unit) {
    Text("Kaca", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = GlassStyle.entries.map { it.label },
        selectedIndex = state.glass.ordinal,
        onSelect = { onChange(state.copy(glass = GlassStyle.entries[it])) },
    )
    SliderRow(SfIcons.FrameRate, "Perspektif", "${state.perspective.roundToInt()}%", state.perspective, { onChange(state.copy(perspective = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.FrameRate, "Ketebalan", "${state.thickness.roundToInt()}%", state.thickness, { onChange(state.copy(thickness = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.BlurOn, "Kaca buram", "${state.glassBlur.roundToInt()}%", state.glassBlur, { onChange(state.copy(glassBlur = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.BlurOn, "Kekeruhan", "${state.turbidity.roundToInt()}%", state.turbidity, { onChange(state.copy(turbidity = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.Gradient, "Sudut", "${state.corner.roundToInt()}%", state.corner, { onChange(state.copy(corner = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.Brightness, "Pantulan", "${state.reflection.roundToInt()}%", state.reflection, { onChange(state.copy(reflection = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.GraphicEq, "Kedalaman fokus", "${state.focusDepth.roundToInt()}%", state.focusDepth, { onChange(state.copy(focusDepth = it)) }, 0f..100f, 0)
    Spacer(Modifier.height(14.dp))
    Text("Bayangan", style = MaterialTheme.typography.titleSmall)
    SliderRow(SfIcons.Brightness, "Kekuatan", "${state.shadowStrength.roundToInt()}%", state.shadowStrength, { onChange(state.copy(shadowStrength = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.BlurOn, "Buram", "${state.shadowBlur.roundToInt()}%", state.shadowBlur, { onChange(state.copy(shadowBlur = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.GraphicEq, "Jarak", "${state.shadowDistance.roundToInt()}%", state.shadowDistance, { onChange(state.copy(shadowDistance = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.GraphicEq, "Arah", "${state.shadowAngle.roundToInt()}°", state.shadowAngle, { onChange(state.copy(shadowAngle = it)) }, 0f..360f, 0)
    Spacer(Modifier.height(10.dp))
    PosterChip("Atur ulang gaya kartu", false, { onChange(PosterState()) })
}

@Composable
private fun BackgroundTab(state: PosterState, onChange: (PosterState) -> Unit) {
    SegmentedControl(
        options = BackgroundMode.entries.map { it.label },
        selectedIndex = state.background.ordinal,
        onSelect = { onChange(state.copy(background = BackgroundMode.entries[it])) },
    )
    Spacer(Modifier.height(10.dp))
    Text(
        "Orang yang dipotong tetap di depan.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SliderRow(SfIcons.Brightness, "Vinyet", "${state.vignette.roundToInt()}%", state.vignette, { onChange(state.copy(vignette = it)) }, 0f..100f, 0)
}

@Composable
private fun EffectTab(state: PosterState, onChange: (PosterState) -> Unit) {
    Text("Tampilan", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = PosterLook.entries.map { it.label },
        selectedIndex = state.look.ordinal,
        onSelect = { onChange(state.copy(look = PosterLook.entries[it])) },
    )
    Spacer(Modifier.height(14.dp))
    Text("Warna", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = PosterColor.entries.map { it.label },
        selectedIndex = state.color.ordinal,
        onSelect = { onChange(state.copy(color = PosterColor.entries[it])) },
    )
    SliderRow(SfIcons.Brightness, "Cahaya utama", "${state.keyLight.roundToInt()}%", state.keyLight, { onChange(state.copy(keyLight = it)) }, 0f..100f, 0)
    SliderRow(SfIcons.AutoAwesome, "Pendar", "${state.glow.roundToInt()}%", state.glow, { onChange(state.copy(glow = it)) }, 0f..100f, 0)
}

@Composable
private fun TextTab(
    state: PosterState,
    onChange: (PosterState) -> Unit,
    selectedTextId: Int?,
    onSelect: (Int?) -> Unit,
) {
    val nextId = (state.texts.maxOfOrNull { it.id } ?: 0) + 1
    PosterChip(
        label = "+ Tambah teks",
        selected = false,
        onClick = {
            if (state.texts.size < PosterState.MAX_TEXTS) {
                val layer = PosterText(id = nextId, text = "Teks baru")
                onChange(state.copy(texts = state.texts + layer))
                onSelect(layer.id)
            }
        },
        enabled = state.texts.size < PosterState.MAX_TEXTS,
        icon = { Icon(SfIcons.Add, null, modifier = Modifier.size(16.dp)) },
    )
    Spacer(Modifier.height(6.dp))
    Text(
        "Geser teks di pratinjau untuk memindahkannya. Putar dengan dua jari di atas teks, atau tarik pegangan bundar di atasnya.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    state.texts.forEach { layer ->
        val selected = selectedTextId == layer.id
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = layer.text,
                onValueChange = { value ->
                    onChange(
                        state.copy(
                            texts = state.texts.map {
                                if (it.id == layer.id) it.copy(text = value) else it
                            },
                        ),
                    )
                },
                colors = posterFieldColors(),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { if (it.isFocused) onSelect(layer.id) },
                singleLine = true,
            )
            IconButton(onClick = {
                onChange(state.copy(texts = state.texts.filterNot { it.id == layer.id }))
                if (selected) onSelect(null)
            }) {
                Icon(SfIcons.DeleteSweep, contentDescription = "Hapus teks", modifier = Modifier.size(20.dp))
            }
        }
        if (selected) {
            SliderRow(
                icon = SfIcons.Cached,
                title = "Rotasi",
                value = "${layer.rotation.roundToInt()}°",
                sliderValue = layer.rotation,
                onSliderValue = { degrees ->
                    onChange(
                        state.copy(
                            texts = state.texts.map {
                                if (it.id == layer.id) it.copy(rotation = degrees) else it
                            },
                        ),
                    )
                },
                valueRange = -180f..180f,
                steps = 0,
            )
            SliderRow(
                icon = SfIcons.GraphicEq,
                title = "Posisi kiri-kanan",
                value = "${(layer.x * 100).roundToInt()}%",
                sliderValue = layer.x * 100f,
                onSliderValue = { percent ->
                    onChange(
                        state.copy(
                            texts = state.texts.map {
                                if (it.id == layer.id) it.copy(x = percent / 100f) else it
                            },
                        ),
                    )
                },
                valueRange = 0f..100f,
                steps = 0,
            )
            SliderRow(
                icon = SfIcons.GraphicEq,
                title = "Posisi atas-bawah",
                value = "${(layer.y * 100).roundToInt()}%",
                sliderValue = layer.y * 100f,
                onSliderValue = { percent ->
                    onChange(
                        state.copy(
                            texts = state.texts.map {
                                if (it.id == layer.id) it.copy(y = percent / 100f) else it
                            },
                        ),
                    )
                },
                valueRange = 0f..100f,
                steps = 0,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StickerTab(state: PosterState, onChange: (PosterState) -> Unit) {
    Text("${state.stickers.size} dari ${PosterState.MAX_STICKERS}", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    val canAddSticker = state.stickers.size < PosterState.MAX_STICKERS
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PosterChip("Burung", false, {
            onChange(state.copy(stickers = state.stickers + "Burung"))
        }, enabled = canAddSticker)
        PosterChip("Kilau", false, {
            onChange(state.copy(stickers = state.stickers + "Kilau"))
        }, enabled = canAddSticker, icon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp)) })
        PosterChip("+ Tambah stiker", false, {
            onChange(state.copy(stickers = state.stickers + "Kilau"))
        }, enabled = canAddSticker)
    }
    Spacer(Modifier.height(16.dp))
    Text("Stiker kamu", style = MaterialTheme.typography.titleMedium)
    if (state.stickers.isEmpty()) {
        Text(
            "Belum ada stiker. Tambahkan dari foto kamu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.stickers.forEachIndexed { index, sticker ->
                PosterChip(sticker, false, {
                    onChange(state.copy(stickers = state.stickers.filterIndexed { i, _ -> i != index }))
                })
            }
        }
    }
}

@Composable
private fun PosterPickRow(song: Song, picked: Boolean, dimmed: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (dimmed) 0.35f else 1f }
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = song.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    if (picked) MaterialTheme.colorScheme.onBackground
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (picked) {
                Icon(
                    Icons.Rounded.Check,
                    null,
                    tint = MaterialTheme.colorScheme.background,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SongTab(songs: List<Song>, selected: Set<String>, onToggle: (String) -> Unit) {
    Text("${selected.size} dari ${PosterState.MAX_SONGS}", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    songs.forEach { song ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(song.videoId) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        if (song.videoId in selected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (song.videoId in selected) {
                    Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.background, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun ExportTab(state: PosterState, onChange: (PosterState) -> Unit) {
    Text("Format", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    SegmentedControl(
        options = PosterFormat.entries.map { it.label },
        selectedIndex = state.format.ordinal,
        onSelect = { onChange(state.copy(format = PosterFormat.entries[it])) },
    )
    Spacer(Modifier.height(12.dp))
    Text(
        state.aspect.sizeLabel,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun videoSize(aspect: PosterAspect, quality: ShareQuality): Pair<Int, Int> {
    val short = if (quality == ShareQuality.HD720) 720f else 1440f
    return if (aspect.ratio < 1f) {
        short.toInt() to (short / aspect.ratio).roundToInt()
    } else {
        (short * aspect.ratio).roundToInt() to short.toInt()
    }
}

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
}

/** Copies an exported poster video into Movies/Auva so it survives the cache. */
private suspend fun savePosterVideo(context: Context, file: File): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val name = "auva-poster-${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Auva")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            resolver.openOutputStream(uri)?.use { stream ->
                file.inputStream().use { it.copyTo(stream) }
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

private suspend fun savePoster(context: Context, bitmap: Bitmap, format: PosterFormat): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val mime = if (format == PosterFormat.PNG) "image/png" else "image/jpeg"
            val ext = if (format == PosterFormat.PNG) "png" else "jpg"
            val name = "auva-poster-${System.currentTimeMillis()}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Auva")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            val savedToMediaStore = if (uri != null) {
                val wrote = resolver.openOutputStream(uri)?.use { stream ->
                    val fmt = if (format == PosterFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    bitmap.compress(fmt, 95, stream)
                } ?: false
                if (!wrote) runCatching { resolver.delete(uri, null, null) }
                wrote
            } else {
                false
            }
            if (savedToMediaStore) return@runCatching true

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Auva")
                folder.mkdirs()
                FileOutputStream(File(folder, name)).use { stream ->
                    val fmt = if (format == PosterFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    bitmap.compress(fmt, 95, stream)
                }
                return@runCatching true
            }
            false
        }.getOrDefault(false)
    }
