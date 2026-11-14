package com.example.manhwanest.scrapers.manga

import kotlinx.coroutines.CancellationException

import com.example.manhwanest.scrapers.BaseMangaParser
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.MangaChapter
import com.example.manhwanest.scrapers.MangaImage
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse

/** Adapted from Saikou's WeebCentral provider. */
class WeebCentral : BaseMangaParser() {
    override val name = "WeebCentral"
    override val saveName = "weeb_central"
    override val hostUrl = "https://weebcentral.com"

    private val commonHeaders = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "*/*",
        "Accept-Language" to "en-US,en;q=0.5",
        "Connection" to "keep-alive"
    )

    override suspend fun search(query: String): List<ShowResponse> {
        if (query.isBlank()) return emptyList()
        return try {
            val response = ParserNetwork.requireInitialized().post(
                url = "$hostUrl/search/simple?location=main",
                data = mapOf("text" to query),
                headers = mapOf(
                    "HX-Request" to "true",
                    "HX-Trigger" to "quick-search-input",
                    "HX-Trigger-Name" to "text",
                    "HX-Target" to "quick-search-result",
                    "HX-Current-URL" to "$hostUrl/"
                )
            )
            response.document.select("a[href*=/series/]").mapNotNull { element ->
                val href = element.attr("href").takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
                val title = element.selectFirst("div.flex-1")?.text()?.trim().orEmpty()
                val cover = element.selectFirst("img")?.let {
                    it.attr("src").ifBlank { it.attr("data-src") }
                }.orEmpty()
                if (title.isBlank()) return@mapNotNull null
                ShowResponse(
                    name = title,
                    link = href.substringAfter("/series/").trim('/'),
                    coverUrl = FileUrl(resolveUrl(href, cover))
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("WeebCentral search failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> {
        if (mangaLink.isBlank()) return emptyList()
        return try {
            val mangaId = mangaLink.substringBefore("/")
            val targetUrl = "$hostUrl/series/$mangaId/full-chapter-list"
            val headers = commonHeaders + mapOf(
                "Referer" to "$hostUrl/series/$mangaLink",
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            )
            val doc = ParserNetwork.requireInitialized().get(targetUrl, headers = headers).document
            val chapterNumberRegex = Regex("""(?i)Chapter\s*(\d+(?:\.\d+)?)""")
            val fallbackNumberRegex = Regex("""\d+(?:\.\d+)?""")
            doc.select("a[href*=/chapters/]").mapNotNull { element ->
                val href = element.attr("href")
                val chapterId = href.substringAfter("/chapters/").trim('/')
                    .takeIf(String::isNotBlank) ?: return@mapNotNull null
                val label = element.text().replace(Regex("\\s+"), " ").trim()
                val number = chapterNumberRegex.find(label)?.groupValues?.get(1)
                    ?: fallbackNumberRegex.find(label)?.value
                    ?: chapterId
                MangaChapter(number = number, link = chapterId, title = label.ifBlank { null })
            }.reversed()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("WeebCentral chapter loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadImages(chapterLink: String): List<MangaImage> {
        if (chapterLink.isBlank()) return emptyList()
        return try {
            val targetUrl = "$hostUrl/chapters/${chapterLink.trimStart('/')}/images"
            val headers = commonHeaders + mapOf("Referer" to "$hostUrl/")
            val doc = ParserNetwork.requireInitialized().get(
                targetUrl,
                headers = headers,
                params = mapOf(
                    "is_prev" to "False",
                    "current_page" to "1",
                    "reading_style" to "long_strip"
                )
            ).document

            doc.select("img, source").mapNotNull { element ->
                val raw = element.attr("src")
                    .ifBlank { element.attr("data-src") }
                    .ifBlank { element.attr("data-original") }
                    .ifBlank { element.attr("srcset").substringBefore(" ") }
                    .replace("&amp;", "&").trim()
                if (raw.isBlank()) return@mapNotNull null
                val url = resolveUrl(targetUrl, raw)
                if (!url.startsWith("http", ignoreCase = true)) return@mapNotNull null
                if (!IMAGE_REGEX.containsMatchIn(url)) return@mapNotNull null
                MangaImage(
                    url = FileUrl(
                        url,
                        mapOf("User-Agent" to USER_AGENT, "Referer" to "$hostUrl/")
                    )
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("WeebCentral image loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    private fun resolveUrl(base: String, raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching { java.net.URI(base).resolve(raw).toString() }.getOrDefault(raw)
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:147.0) Gecko/20100101 Firefox/147.0"
        val IMAGE_REGEX = Regex("""\.(jpg|jpeg|png|webp)(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    }
}
