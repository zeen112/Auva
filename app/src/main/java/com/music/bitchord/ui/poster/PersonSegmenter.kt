package com.music.bitchord.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cuts the main subject out of a still with a bundled U2NetP model running
 * on the app's own ONNX Runtime — the same u2netp weights the remove-bg
 * project ships, as a 4.5 MB asset instead of a service call.
 *
 * A person, an animal or a character, at any distance: the model returns a
 * saliency mask for the foreground subject, which becomes the cutout's
 * alpha channel. Null when the model or the runtime fails; the caller then
 * draws the photo as it is.
 */
object PersonSegmenter {

    /** Recent cutouts by source URI, so layout edits never re-segment. */
    private val cache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        // Only forget the entry: the bitmap may still be on screen (the
        // artwork holds it), and recycling it there would blank the cutout
        // or crash the next draw. The garbage collector owns it from here.
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 2
    }
    private const val MODEL_ASSET = "u2netp.onnx"
    private const val RESOLUTION = 320
    private const val MAX_INFER_SIDE = 1280

    @Volatile
    private var modelBytes: ByteArray? = null

    private fun bytes(context: Context): ByteArray =
        synchronized(this) {
            modelBytes ?: context.assets.open(MODEL_ASSET).use { it.readBytes() }
                .also { modelBytes = it }
        }

    suspend fun cutout(context: Context, photo: Bitmap, cacheKey: String? = null): Bitmap? {
        if (cacheKey != null) {
            synchronized(cache) { cache[cacheKey]?.let { return it } }
        }
        val cut = withContext(Dispatchers.Default) {
            runCatching { segment(context, photo) }
                .onFailure { android.util.Log.w("AuvaPoster", "U2NetP segmentation failed", it) }
                .getOrNull()
                // The bundled ONNX runtime is compiled with Automix's
                // operators only, so U2NetP usually cannot run here at all.
                // ML Kit's segmenter ships its own model and is the working
                // path; a subject it misses still leaves the plain photo.
                ?: runCatching { segmentWithMlKit(photo) }
                    .onFailure { android.util.Log.w("AuvaPoster", "ML Kit segmentation failed", it) }
                    .getOrNull()
        }
        if (cut != null && cacheKey != null) {
            synchronized(cache) { cache[cacheKey] = cut }
        }
        return cut
    }

    private fun segment(context: Context, photo: Bitmap): Bitmap? {
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions()
        val session = env.createSession(bytes(context), options)
        try {
            val inputName = session.inputNames.first()
            val inferSource = if (maxOf(photo.width, photo.height) > MAX_INFER_SIDE) {
                val scale = MAX_INFER_SIDE.toFloat() / maxOf(photo.width, photo.height)
                Bitmap.createScaledBitmap(
                    photo,
                    (photo.width * scale).toInt().coerceAtLeast(1),
                    (photo.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                photo
            }
            val resized = Bitmap.createScaledBitmap(inferSource, RESOLUTION, RESOLUTION, true)
            val pixels = IntArray(RESOLUTION * RESOLUTION)
            resized.getPixels(pixels, 0, RESOLUTION, 0, 0, RESOLUTION, RESOLUTION)
            val stride = RESOLUTION * RESOLUTION
            val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
            val std = floatArrayOf(0.229f, 0.224f, 0.225f)
            val data = FloatArray(3 * stride)
            var minLuma = 255
            var maxLuma = 0
            for (c in pixels) {
                val luma = (Color.red(c) * 30 + Color.green(c) * 59 + Color.blue(c) * 11) / 100
                if (luma < minLuma) minLuma = luma
                if (luma > maxLuma) maxLuma = luma
            }
            val contrastScale = when {
                maxLuma - minLuma < 40 -> 1.35f
                maxLuma - minLuma < 80 -> 1.15f
                else -> 1f
            }
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = (((Color.red(c) / 255f - 0.5f) * contrastScale) + 0.5f).coerceIn(0f, 1f)
                val g = (((Color.green(c) / 255f - 0.5f) * contrastScale) + 0.5f).coerceIn(0f, 1f)
                val b = (((Color.blue(c) / 255f - 0.5f) * contrastScale) + 0.5f).coerceIn(0f, 1f)
                data[i] = (r - mean[0]) / std[0]
                data[stride + i] = (g - mean[1]) / std[1]
                data[2 * stride + i] = (b - mean[2]) / std[2]
            }
            val tensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(data),
                longArrayOf(1, 3, RESOLUTION.toLong(), RESOLUTION.toLong()),
            )
            val mask = try {
                session.run(mapOf(inputName to tensor)).use { result ->
                    val names = session.outputNames
                    val preferred = names.firstOrNull()?.let { result.get(it) as OnnxTensor }
                    val out = preferred?.takeIf { it.info.shape.fold(1L) { acc, d -> acc * d } == stride.toLong() }
                        ?: names.map { name -> result.get(name) as OnnxTensor }
                            .firstOrNull { it.info.shape.fold(1L) { acc, d -> acc * d } == stride.toLong() }
                        ?: return@use null
                    val buffer = out.floatBuffer
                    buffer.rewind()
                    val count = minOf(stride, buffer.remaining())
                    if (count < stride) return@use null
                    val values = FloatArray(stride)
                    buffer.get(values)
                    normalisedMask(values)
                }
            } finally {
                tensor.close()
            } ?: run {
                if (inferSource !== photo) inferSource.recycle()
                return null
            }

            // A saliency map that keeps almost everything (a failed or
            // near-uniform output) would cover the whole poster with an
            // opaque copy of the photo and hide the cards under it. Reject
            // it: no subject layer is drawn, and the plain photo stays.
            // The ceiling is deliberately high: a close-up portrait fills
            // most of the frame, and rejecting it at 82% was why a clear
            // person photo produced no cutout at all.
            val cleanMask = cleanMask(mask, RESOLUTION, RESOLUTION)
            var kept = 0
            for (pixel in cleanMask) if (Color.red(pixel) > 127) kept++
            val coverage = kept.toFloat() / cleanMask.size
            android.util.Log.d("AuvaPoster", "subject mask coverage=$coverage")
            if (coverage > 0.985f || coverage < 0.005f) {
                if (inferSource !== photo) inferSource.recycle()
                return null
            }
            val cut = applyMask(photo, cleanMask, RESOLUTION, RESOLUTION)
            if (inferSource !== photo) inferSource.recycle()
            return cut
        } finally {
            session.close()
            options.close()
        }
    }

    /**
     * Offline fallback cutout with ML Kit's bundled selfie segmenter, which
     * returns a confidence mask the size of the input image. It handles
     * people (the common poster subject); anything else stays the plain
     * photo rather than a wrong blob.
     */
    private fun segmentWithMlKit(photo: Bitmap): Bitmap? {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            val result = Tasks.await(segmenter.process(InputImage.fromBitmap(photo, 0)))
            // The mask is a ByteBuffer of floats: remaining() counts bytes,
            // so it has to be viewed as a FloatBuffer first or the mask
            // reads a quarter of its length and is always rejected.
            val maskBuffer = result.buffer?.asFloatBuffer() ?: return null
            maskBuffer.rewind()
            val maskWidth = result.width
            val maskHeight = result.height
            val count = minOf(maskBuffer.remaining(), maskWidth * maskHeight)
            if (count < maskWidth * maskHeight) return null
            val raw = FloatArray(maskWidth * maskHeight)
            maskBuffer.get(raw)
            val softened = blurFloatMask(raw, maskWidth, maskHeight)
            val maskPixels = IntArray(raw.size) { i ->
                val t = ((softened[i] - 0.18f) / 0.42f).coerceIn(0f, 1f)
                val a = (t * t * (3f - 2f * t) * 255f).toInt().coerceIn(0, 255)
                Color.rgb(a, a, a)
            }
            val clean = cleanMask(maskPixels, maskWidth, maskHeight)
            var kept = 0
            for (pixel in clean) if (Color.red(pixel) > 127) kept++
            val coverage = kept.toFloat() / clean.size
            android.util.Log.d("AuvaPoster", "ML Kit subject coverage=$coverage")
            if (coverage > 0.985f || coverage < 0.005f) return null
            return applyMask(photo, clean, maskWidth, maskHeight)
        } finally {
            segmenter.close()
        }
    }

    private fun applyMask(photo: Bitmap, maskPixels: IntArray, maskWidth: Int, maskHeight: Int): Bitmap {
        val maskBitmap = Bitmap.createScaledBitmap(
            Bitmap.createBitmap(maskPixels, maskWidth, maskHeight, Bitmap.Config.ARGB_8888),
            photo.width,
            photo.height,
            true,
        )
        val scaledMask = IntArray(photo.width * photo.height)
        maskBitmap.getPixels(scaledMask, 0, photo.width, 0, 0, photo.width, photo.height)
        if (maskBitmap !== photo) maskBitmap.recycle()
        val outPixels = IntArray(photo.width * photo.height)
        photo.getPixels(outPixels, 0, photo.width, 0, 0, photo.width, photo.height)
        val feathered = featherAlpha(scaledMask, photo.width, photo.height)
        for (i in outPixels.indices) {
            val c = outPixels[i]
            val raw = Color.red(feathered[i]) / 255f
            val alpha = (raw * raw * (3f - 2f * raw) * 255f).toInt().coerceIn(0, 255)
            outPixels[i] = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        }
        return Bitmap.createBitmap(outPixels, photo.width, photo.height, Bitmap.Config.ARGB_8888)
    }

    private fun cleanMask(mask: IntArray, width: Int, height: Int): IntArray {
        val blurred = blurMask(mask, width, height)
        val threshold = adaptiveThreshold(blurred)
        val binary = BooleanArray(blurred.size) { Color.red(blurred[it]) >= threshold }
        keepLargestComponent(binary, width, height)
        fillSmallHoles(binary, width, height)
        val out = IntArray(mask.size)
        for (i in out.indices) {
            val a = if (binary[i]) 255 else 0
            out[i] = Color.rgb(a, a, a)
        }
        return blurMask(out, width, height)
    }

    private fun adaptiveThreshold(mask: IntArray): Int {
        val values = IntArray(mask.size) { Color.red(mask[it]) }
        values.sort()
        val median = values[values.size / 2]
        return (median + 96).coerceIn(72, 170)
    }

    private fun blurMask(mask: IntArray, width: Int, height: Int): IntArray {
        val out = IntArray(mask.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                var count = 0
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy < 0 || yy >= height) continue
                    val row = yy * width
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx < 0 || xx >= width) continue
                        sum += Color.red(mask[row + xx])
                        count++
                    }
                }
                val a = (sum / count.coerceAtLeast(1)).coerceIn(0, 255)
                out[y * width + x] = Color.rgb(a, a, a)
            }
        }
        return out
    }

    private fun blurFloatMask(mask: FloatArray, width: Int, height: Int): FloatArray {
        val out = FloatArray(mask.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0f
                var count = 0
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy < 0 || yy >= height) continue
                    val row = yy * width
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx < 0 || xx >= width) continue
                        sum += mask[row + xx]
                        count++
                    }
                }
                out[y * width + x] = sum / count.coerceAtLeast(1)
            }
        }
        return out
    }

    private fun featherAlpha(mask: IntArray, width: Int, height: Int): IntArray {
        val out = IntArray(mask.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                var weightSum = 0
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy < 0 || yy >= height) continue
                    val row = yy * width
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx < 0 || xx >= width) continue
                        val weight = if (dx == 0 && dy == 0) 4 else 1
                        sum += Color.red(mask[row + xx]) * weight
                        weightSum += weight
                    }
                }
                val a = (sum / weightSum.coerceAtLeast(1)).coerceIn(0, 255)
                out[y * width + x] = Color.rgb(a, a, a)
            }
        }
        return out
    }

    private fun keepLargestComponent(binary: BooleanArray, width: Int, height: Int) {
        val labels = IntArray(binary.size)
        var label = 0
        var bestLabel = 0
        var bestSize = 0
        val queue = IntArray(binary.size)
        for (i in binary.indices) {
            if (!binary[i] || labels[i] != 0) continue
            label++
            var head = 0
            var tail = 0
            queue[tail++] = i
            labels[i] = label
            var size = 0
            while (head < tail) {
                val idx = queue[head++]
                size++
                val x = idx % width
                val y = idx / width
                if (x > 0) {
                    val n = idx - 1
                    if (binary[n] && labels[n] == 0) { labels[n] = label; queue[tail++] = n }
                }
                if (x + 1 < width) {
                    val n = idx + 1
                    if (binary[n] && labels[n] == 0) { labels[n] = label; queue[tail++] = n }
                }
                if (y > 0) {
                    val n = idx - width
                    if (binary[n] && labels[n] == 0) { labels[n] = label; queue[tail++] = n }
                }
                if (y + 1 < height) {
                    val n = idx + width
                    if (binary[n] && labels[n] == 0) { labels[n] = label; queue[tail++] = n }
                }
            }
            if (size > bestSize) {
                bestSize = size
                bestLabel = label
            }
        }
        if (bestLabel == 0) return
        val minKeep = max(64, (width * height * 0.002f).roundToInt())
        for (i in binary.indices) {
            binary[i] = labels[i] == bestLabel && bestSize >= minKeep
        }
    }

    private fun fillSmallHoles(binary: BooleanArray, width: Int, height: Int) {
        val visited = BooleanArray(binary.size)
        val queue = IntArray(binary.size)
        var tail = 0
        fun enqueue(idx: Int) {
            if (idx < 0 || idx >= binary.size || visited[idx] || binary[idx]) return
            visited[idx] = true
            queue[tail++] = idx
        }
        for (x in 0 until width) {
            enqueue(x)
            enqueue((height - 1) * width + x)
        }
        for (y in 0 until height) {
            enqueue(y * width)
            enqueue(y * width + width - 1)
        }
        var head = 0
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % width
            val y = idx / width
            if (x > 0) enqueue(idx - 1)
            if (x + 1 < width) enqueue(idx + 1)
            if (y > 0) enqueue(idx - width)
            if (y + 1 < height) enqueue(idx + width)
        }
        for (i in binary.indices) {
            if (!binary[i] && !visited[i]) binary[i] = true
        }
    }

    /** Min-max normalises the saliency output to 0..255 alpha values. */
    private fun normalisedMask(values: FloatArray): IntArray {
        var min = Float.POSITIVE_INFINITY
        var max = Float.NEGATIVE_INFINITY
        for (v in values) {
            if (v < min) min = v
            if (v > max) max = v
        }
        val range = max - min
        if (range <= 0f) return IntArray(values.size)
        return IntArray(values.size) { i ->
            val a = ((values[i] - min) / range * 255f).toInt().coerceIn(0, 255)
            // Greyscale with full alpha, NOT alpha-only: Bitmap scaling and
            // the readers downstream work on the colour channels, and an
            // alpha-carrying pixel read back through Color.red() is always
            // 255 (which made every mask look like it covered everything
            // and every cutout get rejected).
            Color.rgb(a, a, a)
        }
    }
}
