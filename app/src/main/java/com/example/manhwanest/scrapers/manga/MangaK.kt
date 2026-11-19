package com.example.manhwanest.scrapers.manga

import com.example.manhwanest.scrapers.BaseMangaParser
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.MangaChapter
import com.example.manhwanest.scrapers.MangaImage
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * MangaK (mangak.io) provider adapted from Saikou's MangaK/MangaBuddy parser.
 * Search and chapter metadata come from the provider API; page images are
 * embedded in the chapter page's Next.js payload.
 */
class MangaK : BaseMangaParser() {
    override val name = "MangaK"
    override val saveName = "manga_k"
    override val hostUrl = "https://mangak.io"

    private val apiUrl = "https://api.mangak.io"
    private val requestHeaders = mapOf("Referer" to "$hostUrl/")

    override suspend fun search(query: String): List<ShowResponse> {
        if (query.isBlank()) return emptyList()
        return try {
            val url = "$apiUrl/titles/search?exclude=yaoi&page=1&limit=20&q=${encode(query)}"
            val body = ParserNetwork.requireInitialized()
                .get(url, headers = requestHeaders).body.string()
            if (body.isBlank()) return emptyList()

            val root = ParserNetwork.json.parseToJsonElement(body).jsonObject
            val items = root.obj("data")?.array("items") ?: return emptyList()
            items.mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val id = item.string("id")
                val title = item.string("name")
                val cover = item.string("cover")
                if (id.isBlank() || title.isBlank()) return@mapNotNull null
                ShowResponse(
                    name = title,
                    link = id,
                    coverUrl = FileUrl(cover, requestHeaders)
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaK search failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> {
        if (mangaLink.isBlank()) return emptyList()
        return try {
            val id = mangaLink.substringAfterLast("/").substringBefore("?")
            val body = ParserNetwork.requireInitialized()
                .get("$apiUrl/titles/$id/chapters", headers = requestHeaders)
                .body.string()
            if (body.isBlank()) return emptyList()

            val root = ParserNetwork.json.parseToJsonElement(body).jsonObject
            val chapters = root.obj("data")?.array("chapters") ?: return emptyList()
            chapters.mapNotNull { element ->
                val chapter = element as? JsonObject ?: return@mapNotNull null
                val rawUrl = chapter.string("url")
                if (rawUrl.isBlank()) return@mapNotNull null
                val title = chapter.string("name")
                val explicitNumber = chapter["chapter_number"]?.let { value ->
                    value.jsonPrimitive.contentOrNull?.toFloatOrNull()?.toString()
                }
                val inferredNumber = Regex("""(?i)chapter[-\s]*(\d+(?:\.\d+)?)""")
                    .find("$rawUrl $title")?.groupValues?.get(1)
                val number = explicitNumber ?: inferredNumber ?: title.ifBlank { "?" }
                MangaChapter(
                    number = number,
                    link = resolveUrl(hostUrl, rawUrl),
                    title = title.ifBlank { null }
                )
            }.sortedWith(compareBy<MangaChapter> {
                it.number.toFloatOrNull() ?: Float.MAX_VALUE
            }.thenBy { it.number })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaK chapter loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadImages(chapterLink: String): List<MangaImage> {
        if (chapterLink.isBlank()) return emptyList()
        return try {
            val chapterUrl = resolveUrl(hostUrl, chapterLink)
            val body = ParserNetwork.requireInitialized()
                .get(chapterUrl, headers = requestHeaders).body.string()
            if (body.isBlank()) return emptyList()

            val scriptStart = body.indexOf("<script id=\"__NEXT_DATA__\"")
                .takeIf { it >= 0 } ?: body.indexOf("<script id='__NEXT_DATA__'")
            if (scriptStart < 0) return emptyList()
            val contentStart = body.indexOf('>', scriptStart) + 1
            val contentEnd = body.indexOf("</script>", contentStart)
            if (contentStart <= 0 || contentEnd <= contentStart) return emptyList()

            val root = ParserNetwork.json.parseToJsonElement(
                body.substring(contentStart, contentEnd)
            ).jsonObject
            val pageProps = root.obj("props")?.obj("pageProps") ?: return emptyList()
            val initialChapter = pageProps.obj("initialChapter") ?: return emptyList()
            val images = initialChapter.array("images") ?: return emptyList()

            images.mapNotNull { image ->
                val raw = image.jsonPrimitive.contentOrNull?.trim().orEmpty()
                if (raw.isBlank()) null else MangaImage(
                    FileUrl(resolveUrl(chapterUrl, raw), requestHeaders)
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("MangaK image loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    private fun resolveUrl(base: String, value: String): String {
        if (value.isBlank()) return value
        return runCatching { java.net.URI(base).resolve(value).toString() }.getOrDefault(value)
    }

    private fun JsonObject.obj(key: String): JsonObject? =
        this[key] as? JsonObject

    private fun JsonObject.array(key: String): JsonArray? =
        this[key] as? JsonArray

    private fun JsonObject.string(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
}
