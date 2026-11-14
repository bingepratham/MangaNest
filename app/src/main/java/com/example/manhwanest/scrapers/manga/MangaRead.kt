package com.example.manhwanest.scrapers.manga

import kotlinx.coroutines.CancellationException

import com.example.manhwanest.scrapers.BaseMangaParser
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.MangaChapter
import com.example.manhwanest.scrapers.MangaImage
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse

/** Adapted from Saikou's MangaRead provider. */
class MangaRead : BaseMangaParser() {
    override val name = "MangaRead"
    override val saveName = "manga_read"
    override val hostUrl = "https://mangaread.org"

    override suspend fun search(query: String): List<ShowResponse> {
        if (query.isBlank()) return emptyList()
        return try {
            val doc = ParserNetwork.requireInitialized()
                .get("$hostUrl/?s=${encode(query)}&post_type=wp-manga")
                .document
            doc.select("div.c-tabs-item > div > div > div > a").mapNotNull { anchor ->
                val image = anchor.selectFirst("img") ?: return@mapNotNull null
                val title = anchor.attr("title").ifBlank { image.attr("alt") }.trim()
                val link = anchor.attr("href").trim()
                val cover = image.attr("data-src").ifBlank { image.attr("src") }.trim()
                if (title.isBlank() || link.isBlank()) return@mapNotNull null
                ShowResponse(title, link, FileUrl(cover))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaRead search failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> {
        if (mangaLink.isBlank()) return emptyList()
        return try {
            val doc = ParserNetwork.requireInitialized().get(mangaLink).document
            val chapterRegex = Regex("""(?i)Chapter\s*(\d+(?:\.\d+)?)""")
            doc.select("div.page-content-listing.single-page > div > ul > li > a")
                .reversed()
                .mapNotNull { anchor ->
                    val href = anchor.attr("href").trim()
                    if (href.isBlank()) return@mapNotNull null
                    val title = anchor.text().trim()
                    val number = chapterRegex.find(title)?.groupValues?.get(1)
                        ?: title.substringAfterLast(" ").takeIf(String::isNotBlank)
                        ?: "?"
                    MangaChapter(number = number, link = href, title = title)
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaRead chapter loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadImages(chapterLink: String): List<MangaImage> {
        if (chapterLink.isBlank()) return emptyList()
        return try {
            val doc = ParserNetwork.requireInitialized().get(chapterLink).document
            doc.select("div.reading-content img.wp-manga-chapter-img").mapNotNull { image ->
                val url = image.attr("src").ifBlank { image.attr("data-src") }.trim()
                if (url.isBlank()) null else MangaImage(FileUrl(url))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaRead image loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }
}
