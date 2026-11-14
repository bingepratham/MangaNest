package com.example.manhwanest.scrapers

/**
 * Saikou-compatible anime parser contract, adapted to MangaNest's isolated scraper package.
 * Provider implementations should keep network work inside suspend functions.
 */
abstract class BaseAnimeParser : BaseParser() {
    abstract suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?
    ): List<Episode>

    abstract suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?
    ): List<VideoServer>

    open suspend fun getLatestEpisode(
        animeLink: String,
        extra: Map<String, String>?,
        latest: Float
    ): Episode? = loadEpisodes(animeLink, extra)
        .maxByOrNull { it.number.toFloatOrNull() ?: 0f }
        ?.takeIf { latest < (it.number.toFloatOrNull() ?: 0.001f) }

    /** Return an extractor for a known host; providers can override this. */
    open suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? = null

    /** True when the provider exposes separate dub/sub listings. */
    open val isDubAvailableSeparately: Boolean = false

    /** Current user preference; provider search implementations may inspect this. */
    @Volatile
    var selectDub: Boolean = false

    open val allowsPreloading: Boolean = true
}
