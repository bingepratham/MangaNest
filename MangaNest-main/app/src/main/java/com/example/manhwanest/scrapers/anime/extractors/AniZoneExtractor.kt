package com.example.manhwanest.scrapers.anime.extractors

import kotlinx.coroutines.CancellationException

import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.Subtitle
import com.example.manhwanest.scrapers.SubtitleType
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoContainer
import com.example.manhwanest.scrapers.VideoExtractor
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.VideoType
import com.example.manhwanest.scrapers.anime.Anizone
import com.example.manhwanest.scrapers.anime.Anizone.Companion.string
import org.jsoup.nodes.Document
import java.net.URI

class AniZoneExtractor(override val server: VideoServer) : VideoExtractor() {
    private val playerRegex = Regex(
        """vidstackPlayer\(JSON\.parse\('(.*?)'\)\)""",
        RegexOption.DOT_MATCHES_ALL
    )

    override suspend fun extract(): VideoContainer = try {
        val document = ParserNetwork.requireInitialized()
            .get(server.embed.url, headers = pageHeaders(server.embed.url)).document
        val data = parsePlayerData(document) ?: return VideoContainer(emptyList())

        val pageUri = URI(server.embed.url)
        val origin = "${pageUri.scheme}://${pageUri.host}"
        val requestHeaders = mapOf(
            "User-Agent" to USER_AGENT,
            "Referer" to server.embed.url,
            "Origin" to origin
        )

        val videoUrl = data["src"].string()?.takeIf(String::isNotBlank)
        val videos = if (videoUrl == null) {
            emptyList()
        } else {
            val resolvedVideoUrl = resolveUrl(server.embed.url, videoUrl)
            listOf(
                Video(
                    quality = null,
                    format = if (resolvedVideoUrl.contains("m3u8", ignoreCase = true))
                        VideoType.M3U8 else VideoType.CONTAINER,
                    file = FileUrl(resolvedVideoUrl, requestHeaders),
                    extraNote = if (resolvedVideoUrl.contains("m3u8", ignoreCase = true))
                        "M3U8" else null
                )
            )
        }

        val subtitleItems = (data["subtitles"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            .filterIsInstance<kotlinx.serialization.json.JsonObject>()

        val subtitles = buildList {
            for (sub in subtitleItems) {
                val rawFile = sub["file"].string()?.takeIf(String::isNotBlank) ?: continue
                val subtitleUrl = resolveUrl(server.embed.url, rawFile)
                val title = sub["title"].string()?.takeIf(String::isNotBlank) ?: "English"
                val languageCode = sub["language"].string().orEmpty()

                // AniZone uses more than the literal "en" value (for example en-US/eng).
                // Keep its English-labelled subtitle tracks instead of silently dropping them.
                val isEnglish = languageCode.equals("en", ignoreCase = true) ||
                    languageCode.startsWith("en-", ignoreCase = true) ||
                    languageCode.startsWith("en_", ignoreCase = true) ||
                    languageCode.equals("eng", ignoreCase = true) ||
                    title.contains("english", ignoreCase = true) ||
                    languageCode.contains("english", ignoreCase = true)
                if (!isEnglish) continue

                val subtitleType = SubtitleFormatDetector.detect(
                    url = subtitleUrl,
                    headers = requestHeaders,
                    fallback = SubtitleType.VTT
                )

                add(
                    Subtitle(
                        language = title,
                        file = FileUrl(subtitleUrl, requestHeaders),
                        type = subtitleType,
                        headers = requestHeaders,
                        isDefault = false
                    )
                )
            }
        }

        VideoContainer(videos, subtitles)
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        VideoContainer(emptyList())
    }

    private fun pageHeaders(referer: String): Map<String, String> = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept-Language" to "en-US,en;q=0.9",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to referer
    )

    private fun resolveUrl(base: String, raw: String): String {
        val value = raw.trim().replace("\\/", "/")
        return when {
            value.startsWith("https://", ignoreCase = true) ||
                value.startsWith("http://", ignoreCase = true) -> value
            value.startsWith("//") -> "https:$value"
            else -> runCatching { URI(base).resolve(value).toString() }.getOrDefault(value)
        }
    }

    private fun parsePlayerData(document: Document): kotlinx.serialization.json.JsonObject? {
        val attr = document.selectFirst("""div[x-data^="vidstackPlayer("]""")
            ?.attr("x-data") ?: return null
        val raw = playerRegex.find(attr)?.groupValues?.get(1) ?: return null
        return Anizone.parseAlpineJson(raw) as? kotlinx.serialization.json.JsonObject
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    }
}
