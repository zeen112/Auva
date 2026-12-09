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
            val inferSource = if (maxOf(photo.width, photo.height) > 1080) {
                val scale = 1080f / maxOf(photo.width, photo.height)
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
            if (inferSource !== photo) inferSource.recycle()
            val pixels = IntArray(RESOLUTION * RESOLUTION)
            resized.getPixels(pixels, 0, RESOLUTION, 0, 0, RESOLUTION, RESOLUTION)
            val stride = RESOLUTION * RESOLUTION
            val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
            val std = floatArrayOf(0.229f, 0.224f, 0.225f)
            val data = FloatArray(3 * stride)
            for (i in pixels.indices) {
                val c = pixels[i]
                data[i] = (Color.red(c) / 255f - mean[0]) / std[0]
                data[stride + i] = (Color.green(c) / 255f - mean[1]) / std[1]
                data[2 * stride + i] = (Color.blue(c) / 255f - mean[2]) / std[2]
            }
            val tensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(data),
                longArrayOf(1, 3, RESOLUTION.toLong(), RESOLUTION.toLong()),
            )
            val mask = try {
                session.run(mapOf(inputName to tensor)).use { result ->
                    // U2NetP returns the main mask plus six side outputs, all
                    // 320x320, so "the largest tensor" could not tell them
                    // apart. The export puts the fused mask first (this is
                    // what the reference remove-bg implementation reads), so
                    // trust that order, and only fall back to any output of
                    // the right size when the first is not one.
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
            } ?: return null

            // A saliency map that keeps almost everything (a failed or
            // near-uniform output) would cover the whole poster with an
            // opaque copy of the photo and hide the cards under it. Reject
            // it: no subject layer is drawn, and the plain photo stays.
            // The ceiling is deliberately high: a close-up portrait fills
            // most of the frame, and rejecting it at 82% was why a clear
            // person photo produced no cutout at all.
            var kept = 0
            for (pixel in mask) if (Color.red(pixel) > 127) kept++
            val coverage = kept.toFloat() / mask.size
            android.util.Log.d("AuvaPoster", "subject mask coverage=$coverage")
            if (coverage > 0.985f || coverage < 0.005f) return null
            val maskBitmap = Bitmap.createScaledBitmap(
                Bitmap.createBitmap(mask, RESOLUTION, RESOLUTION, Bitmap.Config.ARGB_8888),
                photo.width,
                photo.height,
                true,
            )
            val maskPixels = IntArray(photo.width * photo.height)
            maskBitmap.getPixels(maskPixels, 0, photo.width, 0, 0, photo.width, photo.height)
            val outPixels = IntArray(photo.width * photo.height)
            photo.getPixels(outPixels, 0, photo.width, 0, 0, photo.width, photo.height)
            for (i in outPixels.indices) {
                val c = outPixels[i]
                val raw = Color.red(maskPixels[i]) / 255f
                // A gentle S-curve: the model's edge is a soft ramp, and a
                // linear alpha leaves a halo of background around the subject.
                val alpha = (raw * raw * (3f - 2f * raw) * 255f).toInt().coerceIn(0, 255)
                outPixels[i] = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
            }
            return Bitmap.createBitmap(outPixels, photo.width, photo.height, Bitmap.Config.ARGB_8888)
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
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            val result = Tasks.await(segmenter.process(InputImage.fromBitmap(photo, 0)))
            // The mask is a ByteBuffer of floats: remaining() counts bytes,
            // so it has to be viewed as a FloatBuffer first or the mask
            // reads a quarter of its length and is always rejected.
            val mask = result.buffer?.asFloatBuffer() ?: return null
            mask.rewind()
            val count = minOf(mask.remaining(), photo.width * photo.height)
            if (count < photo.width * photo.height) return null
            val pixels = IntArray(photo.width * photo.height)
            photo.getPixels(pixels, 0, photo.width, 0, 0, photo.width, photo.height)
            var kept = 0
            for (i in pixels.indices) {
                // A lower floor than the raw confidence: the model's edge
                // fades early, and cutting at 0.5 was losing hair, hands and
                // the outline of the subject, which then vanished behind the
                // cards. 0.2 starts the ramp, 0.6 is fully opaque.
                val t = ((mask.get(i) - 0.2f) / 0.4f).coerceIn(0f, 1f)
                val alpha = (t * t * (3f - 2f * t) * 255f).toInt().coerceIn(0, 255)
                if (alpha > 127) kept++
                val c = pixels[i]
                pixels[i] = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
            }
            val coverage = kept.toFloat() / pixels.size
            android.util.Log.d("AuvaPoster", "ML Kit subject coverage=$coverage")
            if (coverage > 0.985f || coverage < 0.005f) return null
            return Bitmap.createBitmap(pixels, photo.width, photo.height, Bitmap.Config.ARGB_8888)
        } finally {
            segmenter.close()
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
