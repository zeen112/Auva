package com.music.bitchord.ui.poster

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cuts the main subject out of a still with ML Kit's on-device subject
 * segmentation: a person, an animal or a character, at any distance.
 *
 * Multiple subjects are enabled so a whole figure (not just a face) comes
 * back as one foreground bitmap with the mask as its alpha channel, ready
 * to draw over a replaced background and over the poster's cards. Null when
 * the device cannot segment (no model yet, no subject found); the caller
 * then simply draws the photo as it is.
 */
object PersonSegmenter {
    suspend fun cutout(context: Context, photo: Bitmap): Bitmap? =
        suspendCancellableCoroutine { continuation ->
            val options = SubjectSegmenterOptions.Builder()
                .enableForegroundBitmap()
                .enableMultipleSubjects(
                    SubjectSegmenterOptions.SubjectResultOptions.Builder()
                        .enableSubjectBitmap()
                        .build(),
                )
                .build()
            val client = SubjectSegmentation.getClient(options)
            client.process(InputImage.fromBitmap(photo, 0))
                .addOnSuccessListener { result ->
                    if (continuation.isActive) {
                        continuation.resume(result.foregroundBitmap)
                    }
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
                .addOnCompleteListener { client.close() }
            continuation.invokeOnCancellation { client.close() }
        }
}
