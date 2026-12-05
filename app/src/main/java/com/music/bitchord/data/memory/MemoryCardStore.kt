package com.music.bitchord.data.memory

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One Kartu Kenangan: a photo and a short note pinned to a song.
 *
 * Cards are local only — a JSON file in the app's files directory, with
 * photos beside it — so a memory never leaves the device. A card
 * resurfaces on the anniversary of the day it was made: the same
 * month and day in a later year, which [isAnniversaryToday] answers.
 */
data class MemoryCard(
    val id: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val note: String,
    val photoFileName: String?,
    val createdAtMs: Long,
) {
    /**
     * Whether this card is due to resurface: today is the same month
     * and day it was created, in a later year. A card made today does
     * not resurface today — its first anniversary is a year from now.
     */
    fun isAnniversaryToday(today: LocalDate = LocalDate.now()): Boolean {
        if (createdAtMs <= 0L) return false
        val created = Instant.ofEpochMilli(createdAtMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        return created.year < today.year &&
            created.month == today.month &&
            created.dayOfMonth == today.dayOfMonth
    }
}

/** Local persistence for [MemoryCard]: one JSON file, photos beside it. */
object MemoryCardStore {

    private const val FILE_NAME = "memory_cards.json"
    private const val PHOTO_DIR = "memory_cards"

    /** Longest side of a saved photo, in pixels: gallery photos are downscaled to this on save. */
    private const val MAX_PHOTO_SIDE_PX = 1200

    /** All cards, newest first. Empty when nothing was ever saved, or the file is unreadable. */
    fun loadAll(context: Context): List<MemoryCard> = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        buildList {
            for (i in 0 until array.length()) {
                add(array.getJSONObject(i).toCard())
            }
        }.sortedByDescending { it.createdAtMs }
    }.getOrDefault(emptyList())

    /** The cards whose anniversary is today. */
    fun dueToday(context: Context): List<MemoryCard> =
        loadAll(context).filter { it.isAnniversaryToday() }

    /** Inserts or replaces [card] by id. */
    fun save(context: Context, card: MemoryCard) {
        val cards = loadAll(context).filter { it.id != card.id } + card
        writeAll(context, cards)
    }

    /** Deletes a card and its photo, if it had one. A no-op for an unknown id. */
    fun delete(context: Context, id: String) {
        val cards = loadAll(context)
        val card = cards.firstOrNull { it.id == id } ?: return
        writeAll(context, cards.filter { it.id != id })
        card.photoFileName?.let { File(photoDir(context), it).delete() }
    }

    /**
     * Copies a gallery photo into the store, downscaled so one memory
     * stays small, and returns the file name to record on the card.
     * Null when the photo could not be read.
     */
    fun savePhoto(context: Context, id: String, uri: Uri): String? = runCatching {
        val dir = photoDir(context).apply { mkdirs() }
        val file = File(dir, "$id.jpg")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > MAX_PHOTO_SIDE_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        file.name
    }.getOrNull()

    /** The saved photo file for a card, or null when the card has no photo. */
    fun photoFile(context: Context, fileName: String?): File? =
        fileName?.let { File(photoDir(context), it) }?.takeIf { it.exists() }

    private fun photoDir(context: Context) = File(context.filesDir, PHOTO_DIR)

    private fun writeAll(context: Context, cards: List<MemoryCard>) {
        val array = JSONArray()
        cards.forEach { array.put(it.toJson()) }
        File(context.filesDir, FILE_NAME).writeText(array.toString())
    }

    private fun MemoryCard.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("videoId", videoId)
        put("title", title)
        put("artist", artist)
        put("thumbnailUrl", thumbnailUrl)
        put("note", note)
        put("photoFileName", photoFileName)
        put("createdAtMs", createdAtMs)
    }

    private fun JSONObject.toCard(): MemoryCard = MemoryCard(
        id = optString("id"),
        videoId = optString("videoId"),
        title = optString("title"),
        artist = optString("artist"),
        thumbnailUrl = optString("thumbnailUrl").ifEmpty { null },
        note = optString("note"),
        photoFileName = optString("photoFileName").ifEmpty { null },
        createdAtMs = optLong("createdAtMs"),
    )
}
