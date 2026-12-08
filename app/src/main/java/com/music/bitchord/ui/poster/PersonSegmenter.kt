package com.music.bitchord.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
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
    private const val MODEL_ASSET = "u2netp.onnx"
    private const val RESOLUTION = 320

    @Volatile
    private var modelBytes: ByteArray? = null

    private fun bytes(context: Context): ByteArray =
        synchronized(this) {
            modelBytes ?: context.assets.open(MODEL_ASSET).use { it.readBytes() }
                .also { modelBytes = it }
        }

    suspend fun cutout(context: Context, photo: Bitmap): Bitmap? =
        withContext(Dispatchers.Default) {
            runCatching { segment(context, photo) }.getOrNull()
        }

    private fun segment(context: Context, photo: Bitmap): Bitmap? {
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions()
        val session = env.createSession(bytes(context), options)
        try {
            val inputName = session.inputNames.first()
            val resized = Bitmap.createScaledBitmap(photo, RESOLUTION, RESOLUTION, true)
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
                    val out = result.get(0) as OnnxTensor
                    val buffer = out.floatBuffer
                    buffer.rewind()
                    val values = FloatArray(stride)
                    buffer.get(values)
                    normalisedMask(values)
                }
            } finally {
                tensor.close()
            } ?: return null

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
                outPixels[i] = Color.argb(
                    Color.red(maskPixels[i]),
                    Color.red(c),
                    Color.green(c),
                    Color.blue(c),
                )
            }
            return Bitmap.createBitmap(outPixels, photo.width, photo.height, Bitmap.Config.ARGB_8888)
        } finally {
            session.close()
            options.close()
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
            Color.argb(a, 255, 255, 255)
        }
    }
}
