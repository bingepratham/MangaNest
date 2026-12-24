@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.anime.AnimeSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import kotlin.math.abs

/** Asks the original source for a fresh stream link before a download is resumed or retried. */
object AnimeLinkRefresher {
    private const val TAG = "AnimeDL"
    private const val FILE = "source.bin"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = HashSet<String>()

    private data class Source(
        val name: String,
        val episode: Episode,
        val server: VideoServer
    ) : Serializable

    @JvmStatic
    fun save(context: Context, id: String, name: String, episode: Episode, server: VideoServer) {
        try {
            val folder = AnimeOfflineStore.folder(context, id).apply { mkdirs() }
            ObjectOutputStream(File(folder, FILE).outputStream()).use {
                it.writeObject(Source(name, episode, server))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not save source for $id", e)
        }
    }

    fun canRefresh(context: Context, id: String): Boolean =
        File(AnimeOfflineStore.folder(context, id), FILE).exists()

    /** Call from the main thread. [onFailure] should fall back to the old link. */
    fun restart(context: Context, id: String, onFailure: () -> Unit) {
        if (!running.add(id)) return
        val app = context.applicationContext
        Toast.makeText(app, "Getting a fresh link\u2026", Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                val video = withContext(Dispatchers.IO) { withTimeout(60_000) { resolve(app, id) } }
                Log.i(TAG, "Fresh link for $id")
                AnimeEpisodeDownloader.start(app, video, id, resume = true)
            } catch (e: Exception) {
                Log.e(TAG, "Could not refresh $id", e)
                Toast.makeText(app, "No fresh link, trying the old one", Toast.LENGTH_LONG).show()
                onFailure()
            } finally {
                running.remove(id)
            }
        }
    }

    private suspend fun resolve(context: Context, id: String): Video {
        val file = File(AnimeOfflineStore.folder(context, id), FILE)
        val source = ObjectInputStream(file.inputStream()).use { it.readObject() as Source }
        ParserNetwork.initialize(context)
        val entry = AnimeSources().sources.first { it.displayName.equals(source.name, ignoreCase = true) }
        // Server links can expire too, so ask for the list again and match by name.
        val server = runCatching {
            entry.parser.loadVideoServers(source.episode.link, source.episode.extra)
                .firstOrNull { it.name.equals(source.server.name, ignoreCase = true) }
        }.getOrNull() ?: source.server
        val extractor = entry.parser.getVideoExtractor(server) ?: error("No extractor for ${server.name}")
        val videos = extractor.load().videos
        val wanted = AnimeOfflineStore.info(context, id)?.optInt("quality") ?: 0
        return videos.minByOrNull { abs((it.quality ?: wanted) - wanted) } ?: error("No video returned")
    }
}
