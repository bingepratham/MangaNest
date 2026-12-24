@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.media3.exoplayer.offline.Download
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.anime.AnimeSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.abs

/** Resolves several episodes one at a time and adds each to the download queue. */
object AnimeBatchDownloader {
    private const val TAG = "AnimeDL"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    @JvmStatic
    fun isRunning(): Boolean = job?.isActive == true

    /** Stops adding episodes. Ones already queued stay in Downloads. */
    @JvmStatic
    fun stop() {
        job?.cancel()
    }

    @JvmStatic
    fun start(
        context: Context,
        episodes: List<Episode>,
        sourceName: String,
        serverName: String,
        quality: Int,
        showTitle: String,
        poster: String,
        aniListId: Int,
        malId: Int,
        episodeCount: Int
    ) {
        if (isRunning()) return
        val app = context.applicationContext
        AnimeDownloadStatus.start(app)

        _running.value = true
        job = scope.launch {
            ParserNetwork.initialize(app)
            val entry = AnimeSources().sources
                .firstOrNull { it.displayName.equals(sourceName, ignoreCase = true) } ?: return@launch
            var added = 0
            var skipped = 0
            var failed = 0
            for (episode in episodes) {
                val existing = AnimeDownloadStatus.state.value[
                    AnimeDownloadStatus.key(aniListId, episode.number)]
                if (existing != null && existing.state != Download.STATE_FAILED) {
                    skipped++
                    continue
                }
                try {
                    val (server, video, subtitles) = withContext(Dispatchers.IO) {
                        withTimeout(60_000) {
                            val server = entry.parser.loadVideoServers(episode.link, episode.extra)
                                .firstOrNull { it.name.equals(serverName, ignoreCase = true) }
                                ?: error("Server $serverName not offered")
                            val extractor = entry.parser.getVideoExtractor(server)
                                ?: error("No extractor")
                            val container = extractor.load()
                            val video = container.videos
                                .minByOrNull { abs((it.quality ?: quality) - quality) }
                                ?: error("No video")
                            Triple(server, video, container.subtitles)
                        }
                    }
                    val id = "$aniListId-${episode.number}-$sourceName-${server.name}-${video.quality}"
                    AnimeOfflineStore.save(
                        app, id, video, subtitles, showTitle, episode.number, episode.title,
                        poster, aniListId, malId, episodeCount, sourceName
                    )
                    AnimeLinkRefresher.save(app, id, sourceName, episode, server)
                    AnimeEpisodeDownloader.start(app, video, id)
                    added++
                } catch (e: Exception) {
                    // A timeout is a failure of this episode; a real cancel stops the batch.
                    if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    Log.e(TAG, "Batch: episode ${episode.number} failed", e)
                    failed++
                }
                delay(1500) // go easy on the source
            }
            Log.i(TAG, "Batch: added $added, skipped $skipped, failed $failed")
            if (failed > 0) toast(app, "$failed episode(s) couldn't be downloaded")
        }
        job?.invokeOnCompletion { finished() }
    }

    private fun finished() {
        _running.value = false
    }

    private fun toast(context: Context, text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
