package com.example.manhwanest.scrapers

/**
 * Saikou-compatible manga parser contract, kept separate from MangaNest's existing
 * Java Source interface until the source-integration phase.
 */
abstract class BaseMangaParser : BaseParser() {
    abstract suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter>

    abstract suspend fun loadImages(chapterLink: String): List<MangaImage>

    open suspend fun getLatestChapter(
        mangaLink: String,
        extra: Map<String, String>?,
        latest: Float
    ): MangaChapter? = loadChapters(mangaLink, extra)
        .maxByOrNull { it.number.toFloatOrNull() ?: 0f }
        ?.takeIf { latest < (it.number.toFloatOrNull() ?: 0.001f) }
}
