package com.example.manhwanest.history

import android.app.Activity
import android.content.Intent
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.KotlinMangaSourceAdapter
import com.example.manhwanest.sources.MangaKatanaSource
import com.example.manhwanest.sources.MangaPillSource
import com.example.manhwanest.MediaParser
import com.example.manhwanest.ReaderActivity
import com.example.manhwanest.sources.Source
import com.example.manhwanest.download.DownloadStorage
import com.example.manhwanest.download.anime.AnimeOfflineStore
import com.example.manhwanest.player.AnimePlayerActivity
import com.example.manhwanest.player.EpisodeProgressStore
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.anime.AnimeSources
import com.example.manhwanest.ui.stream.StreamCard
import kotlinx.coroutines.*
import java.util.ArrayList

/** Opens the reader or player exactly where the user stopped. */
object Resume {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** False when there is no history, so the caller can open the detail page instead. */
    @JvmStatic
    fun open(activity: Activity, mediaId: Int, type: String): Boolean {
        val entry = HistoryStore.get(activity, HistoryStore.key(type, mediaId, "")) ?: return false
        open(activity, entry)
        return true
    }

    fun open(activity: Activity, entry: HistoryEntry) {
        job?.cancel()
        if (entry.type == MediaParser.ANIME) {
            // A downloaded copy needs no network at all.
            AnimeOfflineStore.completed(activity, entry.mediaId) { _, ids ->
                val saved = ids.entries.firstOrNull {
                    EpisodeProgressStore.normalize(it.key) == EpisodeProgressStore.normalize(entry.number)
                }?.value
                if (saved != null) AnimeOfflineStore.play(activity, saved) else run(activity, entry)
            }
        } else run(activity, entry)
    }

    private fun run(activity: Activity, entry: HistoryEntry) {
        val card = StreamCard(activity, Runnable { job?.cancel() })
        card.loading()
        job = scope.launch {
            try {
                val intent = withTimeout(60_000) {
                    if (entry.type == MediaParser.ANIME) anime(activity, entry) else manga(activity, entry)
                }
                card.close()
                activity.startActivity(intent)
            } catch (e: TimeoutCancellationException) {
                card.error("The source took too long.", Runnable { run(activity, entry) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                card.error("Couldn't continue: ${e.message}", Runnable { run(activity, entry) })
            }
        }
    }

    private suspend fun anime(activity: Activity, entry: HistoryEntry): Intent {
        val show = entry.showResponse() ?: error("Open this title and play an episode once more.")
        ParserNetwork.initialize(activity.applicationContext)
        val source = AnimeSources().sources.first { it.displayName.equals(entry.source, true) }
        return withContext(Dispatchers.IO) {
            val wanted = EpisodeProgressStore.normalize(entry.number)
            val episode = source.parser.loadEpisodes(show.link, show.extra)
                .firstOrNull { EpisodeProgressStore.normalize(it.number) == wanted }
                ?: error("Episode ${entry.number} is no longer listed")
            val servers = source.parser.loadVideoServers(episode.link, episode.extra)
            val server = servers.firstOrNull { it.name.equals(entry.server, true) }
                ?: servers.firstOrNull() ?: error("No servers found")
            val container = (source.parser.getVideoExtractor(server) ?: error("Server not supported")).load()
            val video = container.videos.maxByOrNull { it.quality ?: 0 } ?: error("No video found")
            val label = "Episode ${entry.number}" +
                episode.title?.takeIf { it.isNotBlank() }?.let { " \u00B7 $it" }.orEmpty()
            Intent(activity, AnimePlayerActivity::class.java)
                .putExtra(AnimePlayerActivity.EXTRA_VIDEO, video)
                .putExtra(AnimePlayerActivity.EXTRA_SUBTITLES, ArrayList(container.subtitles))
                .putExtra(AnimePlayerActivity.EXTRA_SHOW_RESPONSE, show)
                .putExtra(AnimePlayerActivity.EXTRA_EPISODE, episode)
                .putExtra(AnimePlayerActivity.EXTRA_VIDEO_SERVER, server)
                .putExtra(AnimePlayerActivity.EXTRA_EPISODE_TITLE, label)
                .putExtra(AnimePlayerActivity.EXTRA_SHOW_TITLE, entry.title)
                .putExtra(AnimePlayerActivity.EXTRA_SHOW_POSTER, entry.cover)
                .putExtra(AnimePlayerActivity.EXTRA_SOURCE_NAME, source.displayName)
                .putExtra(AnimePlayerActivity.EXTRA_SERVER_NAME, server.name)
                .putExtra(AnimePlayerActivity.EXTRA_ANILIST_MEDIA_ID, entry.mediaId)
                .putExtra(AnimePlayerActivity.EXTRA_ANILIST_EPISODE_COUNT, entry.total)
        }
    }

    private suspend fun manga(activity: Activity, entry: HistoryEntry): Intent {
        ParserNetwork.initialize(activity.applicationContext)
        val online = runCatching {
            withTimeout(25_000) {
                suspendCancellableCoroutine<List<Chapter>> { cont ->
                    val source: Source = when (entry.source) {
                        "MangaKatana" -> MangaKatanaSource()
                        "WeebCentral", "MangaRead", "Manhwa18", "MangaK" ->
                            KotlinMangaSourceAdapter(activity, entry.source)
                        else -> MangaPillSource()
                    }
                    source.getChapters(entry.title, object : Source.ChapterCallback {
                        override fun onSuccess(chapters: MutableList<Chapter>) {
                            if (cont.isActive) cont.resumeWith(Result.success(chapters))
                        }

                        override fun onError(error: String?) {
                            if (cont.isActive) cont.resumeWith(Result.failure(Exception(error)))
                        }
                    })
                }
            }
        }.getOrNull()
        // Offline, or the source is down: fall back to the downloaded chapters.
        val chapters = online?.takeIf { list -> list.any { it.number == entry.number } }
            ?: DownloadStorage.chaptersForTitle(activity, entry.title)
        val index = chapters.indexOfFirst { it.number.removePrefix("Chapter ") == entry.number.removePrefix("Chapter ") }
        if (index < 0) error("Chapter ${entry.number} could not be loaded")
        return Intent(activity, ReaderActivity::class.java)
            .putExtra("chapter_list", ArrayList(chapters))
            .putExtra("chapter_index", index)
            .putExtra("chapter_id", chapters[index].id)
            .putExtra("chapter_number", chapters[index].number)
            .putExtra("source_name", entry.source)
            .putExtra("media_title", entry.title)
            .putExtra("media_id", entry.mediaId)
            .putExtra("total_chapters", entry.total)
            .putExtra("saved_progress", entry.server.toIntOrNull() ?: 0)
    }
}
