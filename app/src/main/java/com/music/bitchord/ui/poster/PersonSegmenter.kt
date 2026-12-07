package com.music.bitchord.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Cuts the person out of a still with ML Kit's on-device selfie segmentation.
 *
 * The returned bitmap keeps the original pixels and takes the mask as its
 * alpha channel, so it can be drawn over a replaced background and over the
 * poster's cards without a visible rectangle.
 */
object PersonSegmenter {
    suspend fun cutout(context: Context, photo: Bitmap): Bitmap? {
        val mask = segment(context, photo) ?: return null
        return withContext(Dispatchers.Default) { applyMask(photo, mask) }
    }

    private suspend fun segment(context: Context, photo: Bitmap): SegmentationMask? =
        suspendCancellableCoroutine { continuation ->
            val options = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
            val client = Segmentation.getClient(options)
            val image = InputImage.fromBitmap(photo, 0)
            client.process(image)
                .addOnSuccessListener { mask ->
                    if (continuation.isActive) continuation.resume(mask)
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
                .addOnCompleteListener { client.close() }
            continuation.invokeOnCancellation { client.close() }
        }

    private fun applyMask(photo: Bitmap, mask: SegmentationMask): Bitmap {
        val width = photo.width
        val height = photo.height
        val maskWidth = mask.width
        val maskHeight = mask.height
        val buffer = mask.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val pixels = IntArray(width * height)
        photo.getPixels(pixels, 0, width, 0, 0, width, height)
        for (y in 0 until height) {
            val my = (y.toLong() * maskHeight / height).toInt().coerceIn(0, maskHeight - 1)
            for (x in 0 until width) {
                val mx = (x.toLong() * maskWidth / width).toInt().coerceIn(0, maskWidth - 1)
                val confidence = (bytes[my * maskWidth + mx].toInt() and 0xFF) / 255f
                val index = y * width + x
                val original = pixels[index]
                pixels[index] = Color.argb(
                    (confidence * 255).toInt(),
                    Color.red(original),
                    Color.green(original),
                    Color.blue(original),
                )
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
