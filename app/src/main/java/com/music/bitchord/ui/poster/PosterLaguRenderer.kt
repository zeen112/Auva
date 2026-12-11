package com.music.bitchord.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import java.io.ByteArrayInputStream
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import android.net.Uri
import com.music.bitchord.R
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.youTubeThumbnailFallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One song as the poster draws it: its id (which keys the user's card
 * offsets), its words, its sleeve, and how long it runs.
 */
data class PosterSong(
    val id: String,
    val title: String,
    val artist: String,
    val cover: Bitmap?,
    val durationMs: Long,
)

/** Everything a frame needs, with the expensive decoding already done. */
data class PosterArtwork(
    val photo: Bitmap?,
    /** The person, cut out of [photo] by ML Kit; drawn in front of the cards. */
    val person: Bitmap?,
    val songs: List<PosterSong>,
    /** The app's own notification mark, so the poster signs itself with Auva's real icon. */
    val appIcon: Bitmap?,
    val state: PosterState,
)

private const val MAX_DECODE = 2048

/**
 * Decoded sleeves and subject cutouts, keyed so editing the poster reuses
 * them instead of re-downloading covers and re-running segmentation on
 * every change (which is what made the preview blink and lag).
 */
private object PosterBitmapCache {
    private val covers = object : LinkedHashMap<String, Bitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>) = size > 64
    }
    private val cutouts = object : LinkedHashMap<String, Bitmap?>(4, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>) = size > 4
    }

    fun cover(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        synchronized(this) {
            covers[url]?.let { return it }
        }
        // artworkAt upgrades a YouTube thumbnail to a rendition old or
        // low-resolution uploads don't have (maxresdefault answers 404 for
        // those), so fall back to the copy every video has, then to the URL
        // exactly as it came before giving up.
        val sized = url.artworkAt(CARD_ART_PX) ?: url
        val loaded = loadBitmap(context, sized)
            ?: youTubeThumbnailFallback(sized)?.let { loadBitmap(context, it) }
            ?: if (sized != url) loadBitmap(context, url) else null
        // Only successes are cached: a cover that failed because the network
        // was down is retried the next time the poster is built.
        if (loaded == null) {
            android.util.Log.w("AuvaPoster", "cover failed for $url")
        } else {
            synchronized(this) { covers[url] = loaded }
        }
        return loaded
    }

    fun cutout(key: String): Bitmap? = synchronized(this) { cutouts[key] }

    fun putCutout(key: String, bitmap: Bitmap?) {
        synchronized(this) { cutouts[key] = bitmap }
    }
}


/** Loads the photo (or the video's first frame) and every sleeve once. */
suspend fun preparePosterArtwork(
    context: Context,
    photoUri: Uri?,
    videoUri: Uri?,
    songs: List<Song>,
    state: PosterState,
): PosterArtwork = withContext(Dispatchers.IO) {
    val photo = when {
        photoUri != null -> loadBitmap(context, photoUri.toString())
        videoUri != null -> videoFrame(context, videoUri)
        else -> null
    }
    val posters = songs.take(PosterState.MAX_SONGS).map { song ->
        PosterSong(
            id = song.videoId,
            title = song.title,
            artist = song.artist,
            cover = PosterBitmapCache.cover(context, song.thumbnailUrl),
            durationMs = parseDurationMs(song.durationText) ?: 210_000L,
        )
    }
    val person = photo?.let { decoded ->
        val key = (photoUri ?: videoUri)?.toString() ?: "photo-${decoded.width}x${decoded.height}"
        PosterBitmapCache.cutout(key) ?: run {
            val cut = PersonSegmenter.cutout(context, decoded)
            if (cut != null) PosterBitmapCache.putCutout(key, cut)
            cut
        }
    }
    val appIcon = ContextCompat.getDrawable(context, R.drawable.ic_notification_logo)
        ?.toBitmap(width = 96, height = 96)
    PosterArtwork(photo, person, posters, appIcon, state)
}

private fun loadBitmap(context: Context, source: String?): Bitmap? {
    if (source.isNullOrBlank()) return null
    return runCatching {
        val bytes = if (source.startsWith("content://") || source.startsWith("file://")) {
            context.contentResolver.openInputStream(Uri.parse(source))?.use { it.readBytes() }
        } else {
            val request = okhttp3.Request.Builder()
                .url(source)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36",
                )
                .build()
            com.music.bitchord.data.Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.bytes()
            }
        } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_DECODE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        applyExifOrientation(bytes, decoded)
    }.getOrNull()
}

/**
 * Puts a decoded photo back the way the camera saw it. Without this a
 * portrait photo decodes rotated and every later transform (including the
 * subject mask) lands beside the subject instead of on it.
 */
private fun applyExifOrientation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    if (orientation == ExifInterface.ORIENTATION_NORMAL) return bitmap
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private fun videoFrame(context: Context, uri: Uri): Bitmap? = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } finally {
        retriever.release()
    }
}.getOrNull()

/**
 * One poster frame. Pure Android Canvas so the same code draws the preview's
 * still, the saved picture and every frame of the video.
 */
fun renderPosterFrame(
    artwork: PosterArtwork,
    width: Int,
    height: Int,
    timeMs: Long,
    into: Bitmap? = null,
    fast: Boolean = false,
): Bitmap {
    val state = artwork.state
    val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    if (into != null) into.eraseColor(Color.TRANSPARENT)
    val canvas = Canvas(bitmap)
    val seconds = timeMs / 1000f
    val moving = state.motion == PosterMotion.MOVE

    drawBackground(canvas, artwork, width, height)
    drawPhoto(canvas, artwork, width, height, if (moving) seconds else 0f)

    // Dim and vignette over the photo, under the cards.
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.BLACK, state.dim / 100f * 255))
    if (state.vignette > 0f) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width / 2f, height / 2f, max(width, height) * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.BLACK),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            alpha = (state.vignette / 100f * 210).toInt()
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    drawCards(canvas, artwork, width, height, seconds, moving, fast)
    drawPerson(canvas, artwork, width, height, if (moving) seconds else 0f)
    drawTexts(canvas, artwork, width, height)
    drawStickers(canvas, artwork, width, height, seconds)
    drawWatermark(canvas, width, height, artwork.appIcon)
    drawLook(canvas, state, width, height)
    return bitmap
}

fun renderPosterPhotoLayer(
    artwork: PosterArtwork,
    width: Int,
    height: Int,
    timeMs: Long,
    into: Bitmap? = null,
    fast: Boolean = false,
): Bitmap {
    val state = artwork.state
    val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    if (into != null) into.eraseColor(Color.TRANSPARENT)
    val canvas = Canvas(bitmap)
    val seconds = timeMs / 1000f
    val moving = state.motion == PosterMotion.MOVE
    drawBackground(canvas, artwork, width, height)
    drawPhoto(canvas, artwork, width, height, if (moving) seconds else 0f)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.BLACK, state.dim / 100f * 255))
    if (state.vignette > 0f) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width / 2f, height / 2f, max(width, height) * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.BLACK),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            alpha = (state.vignette / 100f * 210).toInt()
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    return bitmap
}

fun renderPosterOverlayLayer(
    artwork: PosterArtwork,
    width: Int,
    height: Int,
    timeMs: Long,
    into: Bitmap? = null,
    fast: Boolean = false,
): Bitmap {
    val state = artwork.state
    val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    if (into != null) into.eraseColor(Color.TRANSPARENT)
    val canvas = Canvas(bitmap)
    val seconds = timeMs / 1000f
    val moving = state.motion == PosterMotion.MOVE
    drawCards(canvas, artwork, width, height, seconds, moving, fast)
    drawTexts(canvas, artwork, width, height)
    drawStickers(canvas, artwork, width, height, seconds)
    drawWatermark(canvas, width, height, artwork.appIcon)
    drawLook(canvas, state, width, height)
    return bitmap
}

fun renderPosterPersonLayer(
    artwork: PosterArtwork,
    width: Int,
    height: Int,
    timeMs: Long,
    into: Bitmap? = null,
    fast: Boolean = false,
): Bitmap {
    val state = artwork.state
    val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    if (into != null) into.eraseColor(Color.TRANSPARENT)
    val canvas = Canvas(bitmap)
    val seconds = timeMs / 1000f
    val moving = state.motion == PosterMotion.MOVE
    drawPerson(canvas, artwork, width, height, if (moving) seconds else 0f)
    return bitmap
}

private fun drawBackground(canvas: Canvas, artwork: PosterArtwork, width: Int, height: Int) {
    val state = artwork.state
    val firstCover = artwork.songs.firstOrNull()?.cover
    when (state.background) {
        // The photo itself is Layer 1 in this mode and is drawn by drawPhoto
        // with the user's pan/zoom/mirror; drawing it here too doubled it.
        BackgroundMode.ORIGINAL -> Unit
        BackgroundMode.BLURRED_COVER -> {
            val source = artwork.photo ?: firstCover
            if (source != null) {
                val blurred = blurredCopy(source, 75f)
                canvas.drawBitmap(blurred, null, centerCrop(blurred, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                if (blurred !== source) blurred.recycle()
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.BLACK, 110))
        }
        BackgroundMode.GRADIENT -> {
            val a = averageColor(firstCover ?: artwork.photo) ?: Color.DKGRAY
            val b = Color.rgb(
                (Color.red(a) * 0.35f).toInt(),
                (Color.green(a) * 0.35f).toInt(),
                (Color.blue(a) * 0.35f).toInt(),
            )
            canvas.drawRect(
                0f, 0f, width.toFloat(), height.toFloat(),
                Paint().apply { shader = LinearGradient(0f, 0f, 0f, height.toFloat(), a, b, Shader.TileMode.CLAMP) },
            )
        }
        BackgroundMode.SOLID -> {
            val a = averageColor(firstCover ?: artwork.photo) ?: Color.DKGRAY
            canvas.drawColor(a)
        }
    }
}

private fun drawPhoto(canvas: Canvas, artwork: PosterArtwork, width: Int, height: Int, seconds: Float) {
    val state = artwork.state
    val photo = artwork.photo ?: return
    if (state.background != BackgroundMode.ORIGINAL) return
    // Buram is a real downscale-and-back-up blur, not a scrim: the small
    // copy is filtered back up by the same transform, so the whole photo
    // softens together instead of just getting darker.
    val source = if (state.blur > 0f) blurredCopy(photo, state.blur) else photo
    drawTransformed(canvas, source, state, width, height, seconds, Paint(Paint.FILTER_BITMAP_FLAG))
    if (source !== photo) source.recycle()
}

/**
 * Draws [bitmap] centred on the canvas under the user's pan/zoom/rotate/
 * mirror. The transform is built the way a person expects it: move to the
 * centre, apply the offset, rotate, then scale about the centre and draw
 * the bitmap centred on the origin. (The previous Matrix scaled about the
 * canvas centre *in bitmap coordinates*, which shifted landscape photos
 * off-canvas and left black bands along one edge.)
 */
private fun drawTransformed(
    canvas: Canvas,
    bitmap: Bitmap,
    state: PosterState,
    width: Int,
    height: Int,
    seconds: Float,
    paint: Paint,
) {
    val zoom = if (state.motion == PosterMotion.MOVE) 1f + 0.02f * sin(seconds * 0.4f) else 1f
    val target = if (state.fillScreen) centerCrop(bitmap, width, height) else centerInside(bitmap, width, height)
    val sx = target.width() / bitmap.width * (state.scale / 100f) * zoom
    val sy = target.height() / bitmap.height * (state.scale / 100f) * zoom
    canvas.save()
    canvas.translate(width / 2f, height / 2f)
    canvas.translate(state.offsetX / 100f * width, state.offsetY / 100f * height)
    if (state.rotation != 0f) canvas.rotate(state.rotation)
    canvas.scale(if (state.mirror) -sx else sx, sy)
    canvas.drawBitmap(
        bitmap, null,
        RectF(-bitmap.width / 2f, -bitmap.height / 2f, bitmap.width / 2f, bitmap.height / 2f),
        paint,
    )
    canvas.restore()
}

/**
 * The cut-out person over the cards. It shares the photo's transform, so it
 * lands exactly where the person was even after a pan, zoom or mirror.
 */
private fun drawPerson(canvas: Canvas, artwork: PosterArtwork, width: Int, height: Int, seconds: Float) {
    val person = artwork.person ?: return
    if (artwork.photo == null) return
    drawTransformed(canvas, person, artwork.state, width, height, seconds, Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun drawCards(
    canvas: Canvas,
    artwork: PosterArtwork,
    width: Int,
    height: Int,
    seconds: Float,
    moving: Boolean,
    fast: Boolean = false,
) {
    val state = artwork.state
    val songs = artwork.songs
    if (songs.isEmpty()) return
    val placements = posterCards(songs.size, state.cardSeed, state.arrangement)
    // Keyed to the short side: on a 16:9 poster a width-based card grew
    // taller than the frame, and on 9:16 it stayed tiny.
    val cardW = min(width, height) * 0.30f
    val cardH = cardW * 1.36f
    songs.forEachIndexed { index, song ->
        val place = placements.getOrNull(index) ?: return@forEachIndexed
        val (dx, dy) = if (moving) orbitOffset(index, seconds) else 0f to 0f
        val manual = state.cardOffsets[song.id] ?: (0f to 0f)
        val cx = (place.x + dx + manual.first) * width
        val cy = (place.y + dy + manual.second) * height
        val scale = place.scale * (0.9f + state.perspective / 100f * 0.2f)
        canvas.save()
        canvas.rotate(place.rotation, cx, cy)
        canvas.scale(scale, scale, cx, cy)
        drawGlassCard(canvas, song, artwork.appIcon, state, cx - cardW / 2f, cy - cardH / 2f, cardW, cardH, index, timeMs = (seconds * 1000f).toLong(), fast = fast)
        canvas.restore()
    }
}

private fun drawGlassCard(
    canvas: Canvas,
    song: PosterSong,
    appIcon: Bitmap?,
    state: PosterState,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    index: Int,
    timeMs: Long,
    fast: Boolean = false,
) {
    val rect = RectF(left, top, left + width, top + height)
    // A card, not a capsule: the corner stays a fraction of the card's
    // width even at the slider's maximum.
    val radius = width * (0.045f + state.corner / 100f * 0.065f)
    val shadowShift = width * 0.06f * (state.shadowDistance / 100f)
    val angle = Math.toRadians(state.shadowAngle.toDouble())
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        alpha = (state.shadowStrength / 100f * 150).toInt()
        // The shadow blur is the priciest thing on the card; the live
        // preview skips it so dragging tracks the finger without lag.
        if (!fast) {
            setShadowLayer(
                width * 0.12f * (state.shadowBlur / 100f) * (0.6f + state.focusDepth / 100f),
                (cos(angle) * shadowShift).toFloat(),
                (sin(angle) * shadowShift).toFloat(),
                Color.BLACK,
            )
        }
    }
    canvas.drawRoundRect(rect, radius, radius, shadow)

    val lightBoost = 0.55f + state.cardLight / 100f * 0.9f
    val base = when (state.glass) {
        GlassStyle.SMOKE -> Color.argb((state.turbidity / 100f * 120 * lightBoost).toInt(), 28, 28, 30)
        GlassStyle.CLEAR -> Color.argb((state.turbidity / 100f * 70 * lightBoost).toInt(), 245, 244, 240)
        GlassStyle.MILK -> Color.argb((state.turbidity / 100f * 150 * lightBoost).toInt(), 235, 232, 225)
        GlassStyle.DARK -> Color.argb((state.turbidity / 100f * 190 * lightBoost).toInt(), 8, 8, 10)
    }
    val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = base }
    canvas.drawRoundRect(rect, radius, radius, glass)
    // A soft top-left sheen, the thing the eye reads as glass.
    val sheenColor = when (state.light) {
        PosterLight.AUTO -> Color.WHITE
        PosterLight.CREAM -> 0xFFFFF3D6.toInt()
        PosterLight.YELLOW -> 0xFFFFD54F.toInt()
        PosterLight.ORANGE -> 0xFFFF9800.toInt()
        PosterLight.PINK -> 0xFFFF80AB.toInt()
        PosterLight.GREY -> 0xFFE0E0E0.toInt()
    }
    val sheenAlpha = (state.reflection / 100f * 90 * (0.5f + state.glassBlur / 100f)).toInt().coerceIn(0, 255)
    val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.argb(sheenAlpha, Color.red(sheenColor), Color.green(sheenColor), Color.blue(sheenColor)), Color.TRANSPARENT),
            floatArrayOf(0f, 0.65f), Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, sheen)
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, width * 0.012f * (0.5f + state.thickness / 100f))
        color = Color.argb(150, 255, 255, 255)
    }
    canvas.drawRoundRect(rect, radius, radius, border)

    val pad = width * 0.085f
    val coverH = height * 0.48f
    val coverRect = RectF(left + pad, top + pad, left + width - pad, top + pad + coverH)
    val coverPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    val coverRadius = radius * 0.6f
    canvas.save()
    val coverPath = Path().apply { addRoundRect(coverRect, coverRadius, coverRadius, Path.Direction.CW) }
    canvas.clipPath(coverPath)
    val cover = song.cover
    if (cover != null) {
        // Centre-crop the sleeve into the cover rect: the destination is
        // centred on the rect itself (centreCrop() centres on the canvas
        // size it is given, which put the image up-left of the clip and
        // mostly outside it).
        // Fit the whole sleeve, never crop it: the card is a frame around
        // the artwork, not a mask over it.
        val coverScale = min(coverRect.width() / cover.width, coverRect.height() / cover.height)
        val dw = cover.width * coverScale
        val dh = cover.height * coverScale
        val dst = RectF(
            coverRect.centerX() - dw / 2f, coverRect.centerY() - dh / 2f,
            coverRect.centerX() + dw / 2f, coverRect.centerY() + dh / 2f,
        )
        canvas.drawBitmap(cover, null, dst, coverPaint)
    } else {
        canvas.drawRect(coverRect, Paint().apply { color = Color.rgb(42, 42, 44) })
        val note = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 255, 255)
            textSize = coverRect.height() * 0.4f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("♪", coverRect.centerX(), coverRect.centerY() + note.textSize * 0.35f, note)
    }
    canvas.restore()

    // Light glass (bening/susu) needs dark words; dark glass needs light
    // ones. Painting white on both made the light styles textless.
    val onGlass = if (state.glass == GlassStyle.CLEAR || state.glass == GlassStyle.MILK) {
        Color.rgb(18, 18, 20)
    } else {
        Color.WHITE
    }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = onGlass
        textSize = width * 0.105f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isSubpixelText = true
    }
    val artistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, Color.red(onGlass), Color.green(onGlass), Color.blue(onGlass))
        textSize = width * 0.085f
    }
    val textX = left + pad
    var textY = coverRect.bottom + pad * 1.4f
    canvas.drawText(ellipsize(song.title, titlePaint, width - pad * 2), textX, textY, titlePaint)
    textY += artistPaint.textSize * 1.25f
    canvas.drawText(ellipsize(song.artist, artistPaint, width - pad * 2), textX, textY, artistPaint)

    // The card's own progress: it fills as the frame's moment advances
    // through the song, with the elapsed and remaining times at its ends.
    val duration = song.durationMs.coerceAtLeast(30_000L)
    val position = ((index * 37_000L + timeMs) % duration)
    val fraction = position.toFloat() / duration
    val progressY = top + height - pad * 2.1f
    val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, Color.red(onGlass), Color.green(onGlass), Color.blue(onGlass))
        textSize = width * 0.075f
    }
    canvas.drawText(formatPosterClock(position), left + pad, progressY - pad * 0.3f, timePaint)
    val remaining = "-" + formatPosterClock(duration - position)
    canvas.drawText(remaining, left + width - pad - timePaint.measureText(remaining), progressY - pad * 0.3f, timePaint)
    val trackHeight = max(2f, width * 0.012f)
    val trackRect = RectF(left + pad, progressY, left + width - pad, progressY + trackHeight)
    canvas.drawRoundRect(trackRect, trackHeight / 2f, trackHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(80, Color.red(onGlass), Color.green(onGlass), Color.blue(onGlass)) })
    val fillRect = RectF(left + pad, progressY, left + pad + (width - pad * 2) * fraction, progressY + trackHeight)
    canvas.drawRoundRect(fillRect, trackHeight / 2f, trackHeight / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = onGlass })

    // Play/pause and the little Auva mark, as on the reference cards.
    val controlY = top + height - pad
    val play = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = onGlass }
    val tri = Path().apply {
        moveTo(left + pad, controlY - width * 0.05f)
        lineTo(left + pad + width * 0.09f, controlY)
        lineTo(left + pad, controlY + width * 0.05f)
        close()
    }
    canvas.drawPath(tri, play)
    if (appIcon != null) {
        drawAppIcon(canvas, appIcon, left + width - pad - width * 0.16f, controlY - width * 0.08f, width * 0.16f)
    }
}

private fun drawMiniMark(canvas: Canvas, x: Float, y: Float, width: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 245, 244, 240)
        strokeWidth = max(1f, width * 0.07f)
        style = Paint.Style.STROKE
    }
    val path = Path()
    val points = listOf(0f, 0.35f, 0.15f, 0.8f, 0.3f, 0.2f, 0.45f, 0.65f, 0.6f, 0.1f, 0.75f, 0.5f, 0.9f, 0.25f, 1f, 0.4f)
    points.chunked(2).forEachIndexed { index, (px, py) ->
        val xx = x + px * width
        val yy = y + (0.5f - py) * width * 0.5f
        if (index == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
    }
    canvas.drawPath(path, paint)
}

private fun drawTexts(canvas: Canvas, artwork: PosterArtwork, width: Int, height: Int) {
    val state = artwork.state
    if (state.texts.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = width * 0.06f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(8f, 0f, 3f, Color.BLACK)
    }
    state.texts.forEach { layer ->
        val cx = layer.x * width
        // The layer's y is the middle of the line, the paint's is its baseline.
        val cy = layer.y * height + paint.textSize * 0.35f
        canvas.save()
        canvas.rotate(layer.rotation, cx, cy)
        canvas.drawText(layer.text.ifBlank { " " }, cx, cy, paint)
        canvas.restore()
    }
}

private fun drawStickers(canvas: Canvas, artwork: PosterArtwork, width: Int, height: Int, seconds: Float) {
    val state = artwork.state
    state.stickers.forEachIndexed { index, sticker ->
        val x = width * (0.16f + (index % 5) * 0.17f)
        val y = height * (0.2f + (index / 5) * 0.12f + 0.01f * sin(seconds + index))
        if (sticker == "Burung") {
            drawBird(canvas, x, y, width * 0.05f)
        } else {
            drawSparkle(canvas, x, y, width * 0.045f, 0.7f + 0.3f * sin(seconds * 2f + index))
        }
    }
}

private fun drawBird(canvas: Canvas, x: Float, y: Float, size: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 245, 244, 240)
        style = Paint.Style.STROKE
        strokeWidth = max(1.5f, size * 0.1f)
    }
    val path = Path().apply {
        moveTo(x - size, y)
        quadTo(x - size / 2, y - size * 0.7f, x, y)
        quadTo(x + size / 2, y - size * 0.7f, x + size, y)
    }
    canvas.drawPath(path, paint)
}

private fun drawSparkle(canvas: Canvas, x: Float, y: Float, size: Float, strength: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb((230 * strength).toInt().coerceIn(0, 255), 255, 250, 230)
        strokeWidth = max(1f, size * 0.09f)
        style = Paint.Style.STROKE
    }
    canvas.drawLine(x - size, y, x + size, y, paint)
    canvas.drawLine(x, y - size, x, y + size, paint)
    canvas.drawCircle(x, y, size * 0.18f, paint)
}

private fun drawWatermark(canvas: Canvas, width: Int, height: Int, artworkIcon: Bitmap?) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 245, 244, 240)
        textSize = width * 0.035f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val markSize = width * 0.045f
    val y = height - height * 0.035f
    val icon = artworkIcon ?: return
    drawAppIcon(canvas, icon, width / 2f - markSize * 1.6f, y - markSize * 0.8f, markSize)
    canvas.drawText("Auva", width / 2f - markSize * 0.4f, y, paint)
}

private fun drawAppIcon(canvas: Canvas, icon: Bitmap, x: Float, y: Float, size: Float) {
    canvas.drawBitmap(icon, null, RectF(x, y, x + size, y + size), Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun drawLook(canvas: Canvas, state: PosterState, width: Int, height: Int) {
    when (state.look) {
        PosterLook.CLEAN -> Unit
        PosterLook.CINEMA -> {
            // A cinematic grade, not letterboxing: cool shadows, warm
            // highlights and a soft contrast haze, the way a film LUT leans.
            canvas.drawRect(
                0f, 0f, width.toFloat(), height.toFloat(),
                Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(),
                        Color.argb(46, 12, 32, 52), Color.argb(38, 255, 170, 92),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(16, 255, 242, 214), 16))
        }
        PosterLook.OLD -> {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(38, 120, 90, 40), 38))
        }
    }
    when (state.color) {
        PosterColor.ORIGINAL -> Unit
        PosterColor.WARM -> canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(30, 255, 150, 60), 30))
        PosterColor.COOL -> canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(30, 60, 140, 255), 30))
        PosterColor.NEON -> canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(28, 255, 0, 180), 28))
        PosterColor.FILM -> canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill(Color.argb(22, 230, 210, 170), 22))
    }
    if (state.keyLight > 0f) {
        val paint = Paint().apply {
            shader = RadialGradient(
                width * 0.5f, height * 0.18f, width * 0.8f,
                Color.argb((state.keyLight / 100f * 100).toInt(), 255, 245, 220), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    if (state.glow > 0f) {
        val paint = Paint().apply {
            shader = RadialGradient(
                width * 0.5f, height * 0.5f, width * 0.7f,
                Color.TRANSPARENT, Color.argb((state.glow / 100f * 90).toInt(), 255, 200, 120),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

private fun fill(color: Int, alpha: Float): Paint = Paint().apply {
    this.color = color
    this.alpha = alpha.toInt().coerceIn(0, 255)
}

private fun fill(color: Int, alpha: Int): Paint = Paint().apply {
    this.color = color
    this.alpha = alpha.coerceIn(0, 255)
}

private fun averageColor(bitmap: Bitmap?): Int? {
    if (bitmap == null) return null
    val scaled = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
    var r = 0L; var g = 0L; var b = 0L
    for (y in 0 until 8) for (x in 0 until 8) {
        val c = scaled.getPixel(x, y)
        r += Color.red(c); g += Color.green(c); b += Color.blue(c)
    }
    if (scaled !== bitmap) scaled.recycle()
    return Color.rgb((r / 64).toInt(), (g / 64).toInt(), (b / 64).toInt())
}

private fun centerCrop(bitmap: Bitmap, width: Int, height: Int): RectF {
    val scale = max(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
}

private fun centerInside(bitmap: Bitmap, width: Int, height: Int): RectF {
    val scale = min(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
}

private val IslandCreamArgb = Color.rgb(245, 244, 240)

private fun formatPosterClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

private fun parseDurationMs(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    val parts = text.trim().split(":").mapNotNull { it.trim().toLongOrNull() }
    if (parts.isEmpty() || parts.size > 3) return null
    return parts.fold(0L) { acc, part -> acc * 60 + part } * 1000L
}

/** A soft copy of [bitmap] at a fraction of its size; drawn filtered, it reads as blur. */
private fun blurredCopy(bitmap: Bitmap, blurAmount: Float): Bitmap {
    val down = (8f + blurAmount.coerceIn(0f, 100f) / 100f * 24f).toInt().coerceAtLeast(4)
    val w = (bitmap.width / down).coerceAtLeast(1)
    val h = (bitmap.height / down).coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, w, h, true)
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var cut = text
    while (cut.isNotEmpty() && paint.measureText("$cut…") > maxWidth) cut = cut.dropLast(1)
    return "$cut…"
}
