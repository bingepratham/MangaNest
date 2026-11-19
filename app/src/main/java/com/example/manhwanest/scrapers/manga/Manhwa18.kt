package com.example.manhwanest.scrapers.manga

import com.example.manhwanest.scrapers.BaseMangaParser
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.MangaChapter
import com.example.manhwanest.scrapers.MangaImage
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse
import kotlinx.coroutines.CancellationException

/**
 * Manhwa18 provider adapted from Saikou for MangaNest's BaseMangaParser /
 * ParserNetwork / Source adapter pipeline.
 */
class Manhwa18 : BaseMangaParser() {
    override val name = "Manhwa18"
    override val saveName = "manhwa_18"
    override val hostUrl = "https://manhwa18.cc/"
    override val isNSFW = true

    private val requestHeaders = mapOf(
        "User-Agent" to IMAGE_USER_AGENT,
        "Referer" to hostUrl
    )

    override suspend fun search(query: String): List<ShowResponse> {
        if (query.isBlank()) return emptyList()
        return try {
            val url = "${hostUrl}search?q=${encode(query.replace("'", ""))}"
            ParserNetwork.requireInitialized().get(url).document
                .select(".manga-item")
                .mapNotNull { item ->
                    val anchor = item.selectFirst(".thumb > a")
                        ?: item.selectFirst("a[href]")
                        ?: return@mapNotNull null
                    val title = item.selectFirst(".data h3")?.text()?.trim()
                        ?.ifBlank { anchor.attr("title").trim() }
                        .orEmpty()
                    val href = anchor.attr("href").trim()
                    val image = item.selectFirst("img")
                    val cover = image?.let {
                        it.attr("data-src").ifBlank { it.attr("src") }.trim()
                    }.orEmpty()
                    if (title.isBlank() || href.isBlank()) return@mapNotNull null
                    ShowResponse(
                        name = title,
                        link = resolveUrl(hostUrl, href),
                        coverUrl = FileUrl(resolveUrl(hostUrl, cover), requestHeaders)
                    )
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Manhwa18 search failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> {
        if (mangaLink.isBlank()) return emptyList()
        return try {
            val mangaUrl = resolveUrl(hostUrl, mangaLink)
            val links = ParserNetwork.requireInitialized().get(mangaUrl).document
                .select("#chapterlist > ul > li > a")
            links.mapNotNull { anchor ->
                val href = anchor.attr("href").trim()
                if (href.isBlank()) return@mapNotNull null
                val label = anchor.text().replace(Regex("\\s+"), " ").trim()
                val number = Regex("""(?i)chapter\s*([0-9]+(?:\.[0-9]+)?)""")
                    .find(label)?.groupValues?.get(1)
                    ?: label.substringAfterLast(" ").takeIf { it.any(Char::isDigit) }
                    ?: label.ifBlank { "?" }
                MangaChapter(
                    number = number,
                    link = resolveUrl(hostUrl, href),
                    title = label.ifBlank { null }
                )
            }.reversed()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Manhwa18 chapter loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadImages(chapterLink: String): List<MangaImage> {
        if (chapterLink.isBlank()) return emptyList()
        return try {
            val chapterUrl = resolveUrl(hostUrl, chapterLink)
            val doc = ParserNetwork.requireInitialized()
                .get(chapterUrl, headers = requestHeaders)
                .document
            doc.select("div.read-content.wleft.tcenter img, .read-content img")
                .mapNotNull { image ->
                    val raw = image.attr("data-src")
                        .ifBlank { image.attr("data-lazy-src") }
                        .ifBlank { image.attr("src") }
                        .trim()
                    if (raw.isBlank()) null
                    else MangaImage(FileUrl(resolveUrl(chapterUrl, raw), requestHeaders))
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Manhwa18 image loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    private fun resolveUrl(base: String, value: String): String {
        if (value.isBlank()) return value
        return runCatching { java.net.URI(base).resolve(value).toString() }.getOrDefault(value)
    }

    private companion object {
        const val IMAGE_USER_AGENT =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0.3 Mobile/15E148 Safari/604.1"
    }
}
