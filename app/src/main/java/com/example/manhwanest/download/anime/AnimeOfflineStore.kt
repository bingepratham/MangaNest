@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import com.example.manhwanest.player.AnimePlayerActivity
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.Subtitle
import com.example.manhwanest.scrapers.SubtitleType
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Keeps what the player needs to open a downloaded episode, including its subtitle files. */
object AnimeOfflineStore {
    const val OFFLINE_PREFIX = "offline:"
    private const val TAG = "AnimeDL"

    internal fun folder(context: Context, id: String): File {
        val safe = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(context.filesDir, "anime_offline/$safe")
    }

    @JvmStatic
    fun save(
        context: Context,
        id: String,
        video: Video,
        subtitles: List<Subtitle>,
        showTitle: String,
        episodeNumber: String,
        episodeTitle: String?,
        poster: String?,
        aniListId: Int,
        malId: Int,
        episodeCount: Int,
        source: String
    ) {
        val app = context.applicationContext
        Thread {
            try {
                val dir = folder(app, id).apply { mkdirs() }
                val saved = JSONArray()
                subtitles.forEachIndexed { index, subtitle ->
                    try {
                        val file = File(dir, "sub_$index.${subtitle.type.name.lowercase()}")
                        val headers = video.file.headers + subtitle.file.headers +
                            (subtitle.headers ?: emptyMap())
                        fetch(subtitle.file.url, headers, file)
                        saved.put(
                            JSONObject()
                                .put("language", subtitle.language)
                                .put("type", subtitle.type.name)
                                .put("file", file.name)
                                .put("default", subtitle.isDefault)
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Subtitle ${subtitle.language} failed", e)
                    }
                }
                val record = JSONObject()
                    .put("url", video.file.url)
                    .put("format", video.format.name)
                    .put("headers", JSONObject(video.file.headers))
                    .put("quality", video.quality ?: 0)
                    .put("showTitle", showTitle)
                    .put("episodeNumber", episodeNumber)
                    .put("episodeTitle", episodeTitle ?: "")
                    .put("poster", poster ?: "")
                    .put("aniListId", aniListId)
                    .put("malId", malId)
                    .put("episodeCount", episodeCount)
                    .put("source", source)
                    .put("subtitles", saved)
                File(dir, "episode.json").writeText(record.toString())
                Log.i(TAG, "Saved record for $id with ${saved.length()}/${subtitles.size} subtitles")
            } catch (e: Exception) {
                Log.e(TAG, "Could not save record for $id", e)
            }
        }.start()
    }

    private fun fetch(url: String, headers: Map<String, String>, target: File) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            connection.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }

    fun info(context: Context, id: String): JSONObject? =
        runCatching { JSONObject(File(folder(context, id), "episode.json").readText()) }.getOrNull()

    fun pause(context: Context, id: String) = setStopReason(context, id, 1)

    fun resume(context: Context, id: String) {
        val useOldLink = { setStopReason(context, id, Download.STOP_REASON_NONE) }
        if (AnimeLinkRefresher.canRefresh(context, id)) {
            AnimeLinkRefresher.restart(context, id, useOldLink)
        } else {
            useOldLink()
        }
    }

    internal fun setStopReason(context: Context, id: String, reason: Int) {
        DownloadService.sendSetStopReason(
            context, AnimeDownloadService::class.java, id, reason, false
        )
    }

    fun retry(context: Context, id: String) {
        if (AnimeLinkRefresher.canRefresh(context, id)) {
            AnimeLinkRefresher.restart(context, id) { retryOldLink(context, id) }
        } else {
            retryOldLink(context, id)
        }
    }

    private fun retryOldLink(context: Context, id: String) {
        val request = runCatching {
            AnimeDownloads.manager(context).downloadIndex.getDownload(id)?.request
        }.getOrNull() ?: return
        DownloadService.sendAddDownload(context, AnimeDownloadService::class.java, request, false)
    }

    /** Removes the cached video and the saved subtitles. */
    fun delete(context: Context, id: String) {
        DownloadService.sendRemoveDownload(context, AnimeDownloadService::class.java, id, false)
        folder(context, id).deleteRecursively()
    }

    /** Opens the existing player without a live source. */
    fun play(context: Context, id: String) {
        val dir = folder(context, id)
        val record = runCatching { JSONObject(File(dir, "episode.json").readText()) }.getOrNull()
        if (record == null) {
            Toast.makeText(context, "No offline info. Download this episode again.", Toast.LENGTH_LONG).show()
            return
        }
        val headersJson = record.getJSONObject("headers")
        val headers = headersJson.keys().asSequence().associateWith { headersJson.getString(it) }
        val video = Video(
            record.getInt("quality").takeIf { it > 0 },
            VideoType.valueOf(record.optString("format", "M3U8")),
            FileUrl(record.getString("url"), headers),
            null,
            OFFLINE_PREFIX + id
        )
        val array = record.getJSONArray("subtitles")
        val subtitles = ArrayList<Subtitle>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val file = File(dir, item.getString("file"))
            subtitles.add(
                Subtitle(
                    item.getString("language"),
                    FileUrl(Uri.fromFile(file).toString(), emptyMap()),
                    SubtitleType.valueOf(item.getString("type")),
                    null,
                    item.getBoolean("default")
                )
            )
        }
        val number = record.getString("episodeNumber")
        val title = record.getString("episodeTitle")
        val label = "Episode $number" + if (title.isBlank()) "" else " \u00B7 $title"

        val intent = Intent(context, AnimePlayerActivity::class.java)
            .putExtra(AnimePlayerActivity.EXTRA_VIDEO, video)
            .putExtra(AnimePlayerActivity.EXTRA_SUBTITLES, subtitles)
            .putExtra(AnimePlayerActivity.EXTRA_EPISODE, Episode(number, "offline", title))
            .putExtra(AnimePlayerActivity.EXTRA_EPISODE_TITLE, label)
            .putExtra(AnimePlayerActivity.EXTRA_PAUSED_EPISODE_TITLE, title.ifBlank { "Episode $number" })
            .putExtra(AnimePlayerActivity.EXTRA_SHOW_TITLE, record.getString("showTitle"))
            .putExtra(AnimePlayerActivity.EXTRA_SHOW_POSTER, record.getString("poster"))
            .putExtra(AnimePlayerActivity.EXTRA_SOURCE_NAME, record.getString("source"))
            .putExtra(AnimePlayerActivity.EXTRA_SERVER_NAME, "Downloaded")
            .putExtra(AnimePlayerActivity.EXTRA_ANILIST_MEDIA_ID, record.getInt("aniListId"))
            .putExtra(AnimePlayerActivity.EXTRA_MAL_ID, record.getInt("malId"))
            .putExtra(AnimePlayerActivity.EXTRA_ANILIST_EPISODE_COUNT, record.getInt("episodeCount"))
        context.startActivity(intent)
    }
}
