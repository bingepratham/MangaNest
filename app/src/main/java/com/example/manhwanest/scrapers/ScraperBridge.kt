package com.example.manhwanest.scrapers

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Java-friendly callback for invoking Kotlin suspend parser methods. */
interface ScraperCallback<T> {
    fun onSuccess(value: T)
    fun onError(error: Throwable)
}

/**
 * Java interoperability layer. All parser work runs on Dispatchers.IO and callbacks
 * are delivered on the Android main thread. The returned Job can be cancelled by Java.
 */
object ScraperBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @JvmStatic
    fun search(
        parser: BaseParser,
        query: String,
        callback: ScraperCallback<List<ShowResponse>>
    ): Job = scope.launch {
        execute(callback) { parser.search(query) }
    }

    /** What opening this source would pick: the saved match, else a fresh search. */
    fun findMatch(
        context: Context,
        parser: BaseParser,
        media: AutoSearchMedia,
        callback: ScraperCallback<ShowResponse?>
    ): Job = scope.launch {
        execute(callback) {
            parser.loadSavedShowResponse(context.applicationContext, media.id) ?: parser.findMatch(media)
        }
    }

    /** Saikou-style: saved match -> autoSearch -> loadEpisodes, in one cancellable job. */
    @JvmStatic
    fun loadEpisodesFromMedia(
        context: Context,
        parser: BaseAnimeParser,
        media: AutoSearchMedia,
        callback: ScraperCallback<EpisodeLoadResult>
    ): Job = scope.launch {
        execute(callback) {
            AnimeEpisodeLoader.loadEpisodesFromMedia(context.applicationContext, parser, media)
        }
    }

    /** The user picked a search result manually: save it as the selected match and load it. */
    @JvmStatic
    fun overrideEpisodes(
        context: Context,
        parser: BaseAnimeParser,
        mediaId: Int,
        show: ShowResponse,
        callback: ScraperCallback<EpisodeLoadResult>
    ): Job = scope.launch {
        execute(callback) {
            AnimeEpisodeLoader.overrideEpisodes(context.applicationContext, parser, mediaId, show)
        }
    }

    @JvmStatic
    fun loadEpisodes(
        parser: BaseAnimeParser,
        animeLink: String,
        extra: Map<String, String>?,
        callback: ScraperCallback<List<Episode>>
    ): Job = scope.launch {
        execute(callback) { parser.loadEpisodes(animeLink, extra) }
    }

    @JvmStatic
    fun loadVideoServers(
        parser: BaseAnimeParser,
        episodeLink: String,
        extra: Map<String, String>?,
        callback: ScraperCallback<List<VideoServer>>
    ): Job = scope.launch {
        execute(callback) { parser.loadVideoServers(episodeLink, extra) }
    }

    @JvmStatic
    fun getVideoExtractor(
        parser: BaseAnimeParser,
        server: VideoServer,
        callback: ScraperCallback<VideoExtractor>
    ): Job = scope.launch {
        execute(callback) {
            parser.getVideoExtractor(server)
                ?: throw IllegalStateException("This provider does not support this video server.")
        }
    }

    @JvmStatic
    fun extractVideo(
        extractor: VideoExtractor,
        callback: ScraperCallback<VideoContainer>
    ): Job = scope.launch {
        execute(callback) {
            extractor.load()
            VideoContainer(extractor.videos, extractor.subtitles, extractor.audioTracks)
        }
    }

    @JvmStatic
    fun loadChapters(
        parser: BaseMangaParser,
        mangaLink: String,
        extra: Map<String, String>?,
        callback: ScraperCallback<List<MangaChapter>>
    ): Job = scope.launch {
        execute(callback) { parser.loadChapters(mangaLink, extra) }
    }

    @JvmStatic
    fun loadImages(
        parser: BaseMangaParser,
        chapterLink: String,
        callback: ScraperCallback<List<MangaImage>>
    ): Job = scope.launch {
        execute(callback) { parser.loadImages(chapterLink) }
    }

    private suspend fun <T> execute(
        callback: ScraperCallback<T>,
        operation: suspend () -> T
    ) {
        try {
            val result = operation()
            withContext(Dispatchers.Main) { callback.onSuccess(result) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            withContext(Dispatchers.Main) { callback.onError(error) }
        }
    }
}
