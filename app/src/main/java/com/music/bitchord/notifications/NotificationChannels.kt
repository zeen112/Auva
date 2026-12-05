package com.music.bitchord.notifications

import android.app.NotificationManager
import android.content.Context

/**
 * The app's notification channels, by the id each owner creates them under.
 *
 * A channel's name is frozen the moment it is created: changing the app's
 * language afterwards leaves "Now playing" sitting in Settings in English
 * while the rest of the app speaks Indonesian, because the system never
 * re-reads the string. Deleting a channel makes its owner recreate it on
 * the next post, this time with the current locale's name — so a language
 * change deletes them all and lets each one come back in the new language.
 *
 * The owners recreate on their own: Media3 rebuilds the playback channel
 * the next time it posts the notification, the download and playlist
 * channels on their next post. Deleting a channel also removes the
 * notifications posted to it, so this is only called from a language change,
 * where the playback notification comes back on the next player update.
 */
object NotificationChannels {
    private val CHANNEL_IDS = listOf(
        // PlaybackService.CHANNEL_ID — Media3, R.string.playback_channel_name.
        "bitchord_playback",
        // DownloadService.CHANNEL_ID — R.string.download_channel_name.
        "downloads",
        // PlaylistSync.CHANNEL_ID — R.string.playlist_updates_channel.
        "playlist_updates",
        // WebDavUploadNotifications.CHANNEL_ID — R.string.upload_channel_name.
        "webdav_uploads",
        // DownloadRecoveryWorker.CHANNEL_ID.
        "download-recovery",
        // DynamicIslandService.CHANNEL_ID — R.string.dynamic_island_channel_name.
        // Its overlay service outlives the Activity, so without this its
        // channel name would stay in the language it was created in.
        "dynamic_island",
    )

    /** Deletes every channel so each is recreated in the current locale. */
    fun recreateAfterLocaleChange(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        CHANNEL_IDS.forEach { id ->
            runCatching { manager.deleteNotificationChannel(id) }
        }
    }
}
