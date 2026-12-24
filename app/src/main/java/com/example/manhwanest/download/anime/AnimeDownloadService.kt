@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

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

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification = DownloadNotificationHelper(this, CHANNEL_ID)
        .buildProgressNotification(
            this, R.drawable.ic_download,
            PendingIntent.getActivity(
                this, 0, Intent(this, DownloadLibraryActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            ),
            null, downloads, notMetRequirements
        )

    private companion object {
        const val CHANNEL_ID = "manganest_anime_downloads"
        const val NOTIFICATION_ID = 8402
    }
}
