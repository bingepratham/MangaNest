@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import com.example.manhwanest.player.EpisodeProgressStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What one episode row needs to know. totalBytes is an estimate until completed. */
data class EpisodeDownload(
    val state: Int,
    val bytes: Long,
    val totalBytes: Long,
    val updatedAt: Long,
    val id: String
)

/** Turns Media3 downloads into a flow keyed by "aniListId|episodeNumber". */
object AnimeDownloadStatus {
    private const val TAG = "AnimeDL"
    private const val POLL_MS = 1000L

    private val handler = Handler(Looper.getMainLooper())
    private val all = HashMap<String, Download>()
    private val _state = MutableStateFlow<Map<String, EpisodeDownload>>(emptyMap())
    val state: StateFlow<Map<String, EpisodeDownload>> = _state
    private val _items = MutableStateFlow<Map<String, EpisodeDownload>>(emptyMap())
    /** Every download by id, for the Downloads screen. */
    val items: StateFlow<Map<String, EpisodeDownload>> = _items
    private var started = false

    fun key(mediaId: Int, episode: String): String =
        "$mediaId|${EpisodeProgressStore.normalize(episode)}"

    /** Call from the main thread. Safe to call many times. */
    @JvmStatic
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val manager = AnimeDownloads.manager(app)

        manager.addListener(object : DownloadManager.Listener {
            override fun onDownloadChanged(
                downloadManager: DownloadManager,
                download: Download,
                finalException: Exception?
            ) {
                all[download.request.id] = download
                publish()
                Log.i(TAG, "${download.request.id} state=${download.state}")
                if (download.state == Download.STATE_COMPLETED) toast(app, "Download complete")
                if (download.state == Download.STATE_FAILED) {
                    Log.e(TAG, "${download.request.id} failed", finalException)
                    toast(app, "Download failed: ${finalException?.message}")
                }
            }

            override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                all.remove(download.request.id)
                publish()
            }
        })

        // Restore downloads from earlier app sessions.
        Thread {
            val saved = ArrayList<Download>()
            try {
                manager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) saved.add(cursor.download)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not read saved downloads", e)
            }
            handler.post {
                saved.forEach { all.putIfAbsent(it.request.id, it) }
                publish()
                val unfinished = saved.any {
                    it.state == Download.STATE_QUEUED || it.state == Download.STATE_DOWNLOADING
                }
                if (unfinished) {
                    runCatching { DownloadService.start(app, AnimeDownloadService::class.java) }
                        .onFailure { Log.e(TAG, "Could not resume downloads", it) }
                }
            }
        }.start()

        handler.post(object : Runnable {
            override fun run() {
                val active = manager.currentDownloads
                if (active.isNotEmpty()) {
                    active.forEach { all[it.request.id] = it }
                    publish()
                }
                handler.postDelayed(this, POLL_MS)
            }
        })
    }

    private fun publish() {
        val result = HashMap<String, EpisodeDownload>()
        all.values.forEach { download ->
            val parts = download.request.id.split("-")
            val mediaId = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
            val episode = parts.getOrNull(1) ?: return@forEach
            val item = toItem(download)
            val key = key(mediaId, episode)
            val current = result[key]
            // Same episode downloaded twice (other server or quality): show the best one.
            if (current == null || rank(item.state) > rank(current.state) ||
                (rank(item.state) == rank(current.state) && item.updatedAt > current.updatedAt)
            ) {
                result[key] = item
            }
        }
        _state.value = result
        _items.value = all.mapValues { toItem(it.value) }
    }

    private fun toItem(download: Download): EpisodeDownload {
        val bytes = download.bytesDownloaded
        val percent = download.percentDownloaded
        val total = when {
            download.state == Download.STATE_COMPLETED -> bytes
            percent >= 1f -> (bytes * 100.0 / percent).toLong()
            else -> 0L
        }
        return EpisodeDownload(download.state, bytes, total, download.updateTimeMs, download.request.id)
    }

    private fun rank(state: Int): Int = when (state) {
        Download.STATE_COMPLETED -> 3
        Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> 2
        Download.STATE_QUEUED, Download.STATE_STOPPED -> 1
        else -> 0
    }

    private fun toast(context: Context, text: String) =
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
