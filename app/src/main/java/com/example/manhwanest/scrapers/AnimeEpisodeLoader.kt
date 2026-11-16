package com.example.manhwanest.scrapers

import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Mirrors Saikou's WatchSources.loadEpisodesFromMedia / loadEpisodes / saveResponse. */
object AnimeEpisodeLoader {

    suspend fun loadEpisodesFromMedia(
        context: Context,
        parser: BaseAnimeParser,
        media: AutoSearchMedia
    ): EpisodeLoadResult {
        currentCoroutineContext().ensureActive()

        val res = parser.autoSearch(context, media) ?: return EpisodeLoadResult(null, emptyList())

        val preloaded = res.episodes
        if (!preloaded.isNullOrEmpty()) {
            return EpisodeLoadResult(res, preloaded.associateBy { it.number }.values.toList())
        }

        val link = res.link
        if (link.isBlank()) return EpisodeLoadResult(res, emptyList())

        currentCoroutineContext().ensureActive()

        return EpisodeLoadResult(res, loadEpisodes(parser, link, res.extra))
    }

    suspend fun loadEpisodes(
        parser: BaseAnimeParser,
        showLink: String,
        extra: Map<String, String>?
    ): List<Episode> {
        if (showLink.isBlank()) return emptyList()
        currentCoroutineContext().ensureActive()
        // Saikou keys episodes by number, so duplicate numbers collapse (last one wins).
        return parser.loadEpisodes(showLink, extra).associateBy { it.number }.values.toList()
    }

    /** Saikou's overrideEpisodes: the user picked a result manually, so save it as "Selected". */
    suspend fun overrideEpisodes(
        context: Context,
        parser: BaseAnimeParser,
        mediaId: Int,
        show: ShowResponse
    ): EpisodeLoadResult {
        parser.saveShowResponse(context, mediaId, show, true)
        return EpisodeLoadResult(show, loadEpisodes(parser, show.link, show.extra))
    }
}
