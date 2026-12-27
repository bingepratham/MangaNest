@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import java.util.Locale
import androidx.core.app.NotificationCompat
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import com.example.manhwanest.DownloadLibraryActivity
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.example.manhwanest.R

class AnimeDownloadService : DownloadService(
    NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.anime_download_channel,
    0
) {
    override fun getDownloadManager(): DownloadManager = AnimeDownloads.manager(this)

    // No background scheduler yet: downloads continue when the app is reopened.
    override fun getScheduler(): Scheduler? = null

    /** Saved show name and episode number per download id. */
    private val titles = HashMap<String, String>()

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val openDownloads = PendingIntent.getActivity(
            this, 0, Intent(this, DownloadLibraryActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val current = downloads.firstOrNull { it.state == Download.STATE_DOWNLOADING }
            // Nothing is transferring (waiting for network, finishing): keep Media3's message.
            ?: return DownloadNotificationHelper(this, CHANNEL_ID).buildProgressNotification(
                this, R.drawable.ic_download, openDownloads, null, downloads, notMetRequirements
            )

        val bytes = current.bytesDownloaded
        val percent = current.percentDownloaded   // below zero until known
        val size = if (percent >= 1f) {
            "${formatSize(bytes)} / ~${formatSize((bytes * 100.0 / percent).toLong())}"
        } else {
            "${formatSize(bytes)} downloaded"
        }
        val waiting = downloads.count { it.state == Download.STATE_QUEUED }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(titleFor(current.request.id))
            .setContentText(size)
            .setSubText(if (waiting > 0) "$waiting queued" else null)
            .setProgress(100, percent.toInt().coerceIn(0, 100), percent < 0f)
            .setContentIntent(openDownloads)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    private fun titleFor(id: String): String {
        titles[id]?.let { return it }
        // The record is written just after queueing, so only remember it once it exists.
        val record = AnimeOfflineStore.info(this, id) ?: return "Downloading episode"
        val title = "${record.optString("showTitle")} : Episode ${record.optString("episodeNumber")}"
        titles[id] = title
        return title
    }

    private fun formatSize(bytes: Long): String =
        if (bytes >= 1_073_741_824L) String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        else "${bytes / 1_048_576L} MB"

    private companion object {
        const val CHANNEL_ID = "manganest_anime_downloads"
        const val NOTIFICATION_ID = 8402
    }
}
