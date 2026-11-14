package com.example.manhwanest.scrapers.anime

import kotlinx.coroutines.CancellationException

import com.example.manhwanest.scrapers.BaseAnimeParser
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse
import com.example.manhwanest.scrapers.VideoExtractor
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.anime.extractors.AniZoneExtractor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLDecoder

/**
 * AniZone provider. Episode lists are loaded through the site's Livewire cursor
 * pagination; the initial HTML page contains only the first batch (normally 24).
 */
class Anizone : BaseAnimeParser() {
    override val name = "Anizone"
    override val saveName = "Anizone"
    override val hostUrl = "https://anizone.to"
    override val isDubAvailableSeparately = false

    private data class ParsedEpisode(
        val number: String,
        val title: String?,
        val thumbnail: String?
    )

    private data class HttpResult(
        val body: String,
        val setCookies: List<String>
    )

    private data class EpisodePageState(
        val snapshot: String,
        val cursor: String?,
        val hasMore: Boolean,
        val csrf: String,
        val cookies: LinkedHashMap<String, String>
    )

    override suspend fun search(query: String): List<ShowResponse> = runCatching {
        val q = query.trim().let {
            if (PERCENT_ENCODED.containsMatchIn(it)) {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
            } else it
        }
        if (q.isBlank()) return emptyList()

        val document = ParserNetwork.requireInitialized()
            .get("$hostUrl/anime", params = mapOf("search" to q)).document

        val xData = document.selectFirst("""div[x-data*="items: JSON.parse("]""")
            ?.attr("x-data") ?: return emptyList()
        val items = extractJsonArgument(xData, "items")
            ?.let { parseAlpineJson(it) }?.jsonArray ?: return emptyList()

        items.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val slug = item["slug"].string() ?: return@mapNotNull null
            val titles = item["title_list"] as? JsonObject
            val mainTitle = item["main_title"].string()
            val title = titles.firstTitle("1", "10", "5") ?: mainTitle ?: slug
            val romaji = titles.firstTitle("5") ?: mainTitle

            ShowResponse(
                name = title,
                link = slug,
                coverUrl = FileUrl(item["cover"].string().orEmpty()),
                otherNames = listOfNotNull(romaji).filter { it != title },
                total = (item["episode_count"] as? JsonPrimitive)?.intOrNull
            )
        }
    }.onFailure { if (it is CancellationException) throw it; setUserText("Anizone search failed: ${it.message ?: "unknown error"}") }
        .getOrDefault(emptyList())

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?
    ): List<Episode> = runCatching {
        if (animeLink.isBlank()) return emptyList()
        val id = animeLink.substringAfterLast('-')
        val initial = requestText(
            url = "$hostUrl/anime/$id",
            headers = pageHeaders("$hostUrl/")
        )
        val document = Jsoup.parse(initial.body)
        val xData = document.selectFirst("main > div[x-data]")?.attr("x-data").orEmpty()

        val initialItems = extractJsonArgument(xData, "items")
            ?.let { parseAlpineJson(it) as? JsonArray }
            ?.toList()
            ?: parseStaticEpisodeItems(document)

        val allItems = initialItems.toMutableList()
        val snapshot = document.getElementsByAttribute("wire:snapshot")
            .firstOrNull { it.attr("wire:snapshot").contains("pages.anime-detail") }
            ?.attr("wire:snapshot")
        val csrf = document.selectFirst("meta[name=csrf-token]")?.attr("content").orEmpty()
        val cursor = CURSOR_REGEX.find(xData)?.groupValues?.getOrNull(1)
        var hasMore = HAS_MORE_REGEX.containsMatchIn(xData)

        if (hasMore && !snapshot.isNullOrBlank() && csrf.isNotBlank() && !cursor.isNullOrBlank()) {
            val cookieJar = linkedMapOf<String, String>()
            mergeCookies(cookieJar, initial.setCookies)
            var state = EpisodePageState(snapshot, cursor, true, csrf, cookieJar)
            var pages = 1
            val seenCursors = mutableSetOf<String>()
            seenCursors.add(cursor)

            while (state.hasMore && !state.cursor.isNullOrBlank() && pages < MAX_EPISODE_PAGES) {
                val page = try {
                    loadNextEpisodePage(id, state)
                } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
                    setUserText("Anizone loaded ${allItems.size} episodes, but pagination failed: ${error.message ?: "unknown error"}")
                    break
                }
                if (page.items.isEmpty()) break
                allItems.addAll(page.items)
                pages++
                val next = page.state.cursor
                if (!next.isNullOrBlank() && !seenCursors.add(next)) break
                state = page.state
            }

            if (state.hasMore && pages >= MAX_EPISODE_PAGES) {
                setUserText("Anizone episode pagination reached the safety limit ($MAX_EPISODE_PAGES pages).")
            }
        } else if (hasMore) {
            setUserText("Anizone has more episodes, but its pagination state was missing. Showing the first batch only.")
        }

        val parsed = allItems.mapNotNull { element -> parseEpisode(element) }
            .distinctBy { it.number }
            .sortedWith(compareBy<ParsedEpisode>({ it.number.toDoubleOrNull() ?: Double.MAX_VALUE }, { it.number }))

        // Fallback to the static HTML list if the Alpine payload could not be parsed.
        val finalEpisodes = if (parsed.isNotEmpty()) parsed else parseStaticEpisodeItems(document)
            .mapNotNull { parseEpisode(it) }
            .distinctBy { it.number }

        finalEpisodes.map { ep ->
            Episode(
                number = ep.number,
                link = "$id/${ep.number}",
                title = ep.title ?: "Episode ${ep.number}",
                thumbnail = ep.thumbnail?.let(::FileUrl)
            )
        }
    }.onFailure { if (it is CancellationException) throw it; setUserText("Anizone episode loading failed: ${it.message ?: "unknown error"}") }
        .getOrDefault(emptyList())

    private data class LoadedEpisodePage(
        val items: List<JsonElement>,
        val state: EpisodePageState
    )

    private fun loadNextEpisodePage(slug: String, state: EpisodePageState): LoadedEpisodePage {
        val requestJson = JsonObject(
            mapOf(
                "components" to JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "snapshot" to JsonPrimitive(state.snapshot),
                                "updates" to JsonObject(emptyMap()),
                                "calls" to JsonArray(
                                    listOf(
                                        JsonObject(
                                            mapOf(
                                                "path" to JsonPrimitive(""),
                                                "method" to JsonPrimitive("loadPage"),
                                                "params" to JsonArray(listOf(JsonPrimitive(state.cursor!!)))
                                            )
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )
        ).toString()

        val headers = pageHeaders("$hostUrl/anime/$slug") + mapOf(
            "Accept" to "application/json, text/plain, */*",
            "Content-Type" to "application/json",
            "X-Livewire" to "",
            "X-CSRF-TOKEN" to state.csrf,
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to hostUrl
        )
        val cookieHeader = state.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val requestHeaders = if (cookieHeader.isBlank()) headers else headers + ("Cookie" to cookieHeader)
        val response = requestText(
            url = "$hostUrl/livewire/update",
            method = "POST",
            body = requestJson,
            headers = requestHeaders
        )

        val payload = json.parseToJsonElement(response.body) as? JsonObject
            ?: throw IOException("AniZone returned invalid Livewire JSON")
        val component = (payload["components"] as? JsonArray)
            ?.firstOrNull() as? JsonObject
            ?: throw IOException("AniZone pagination component was missing")
        val effects = component["effects"] as? JsonObject
        val dispatches = effects?.get("dispatches") as? JsonArray
        val event = dispatches?.firstOrNull { item ->
            (item as? JsonObject)?.get("name").string() == "items-loaded"
        } as? JsonObject
        val params = event?.get("params") as? JsonObject
            ?: throw IOException("AniZone episode page event was missing")
        val items = params["items"] as? JsonArray
            ?: throw IOException("AniZone episode page items were missing")
        val newSnapshot = component["snapshot"].string()
            ?: throw IOException("AniZone pagination snapshot was missing")
        val nextCursor = params["nextCursor"].string()
        val more = params["hasMore"]?.jsonPrimitive?.booleanOrNull == true
        val cookies = LinkedHashMap(state.cookies)
        mergeCookies(cookies, response.setCookies)

        return LoadedEpisodePage(
            items = items.toList(),
            state = EpisodePageState(newSnapshot, nextCursor, more, state.csrf, cookies)
        )
    }

    private fun requestText(
        url: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String>
    ): HttpResult {
        val builder = Request.Builder().url(url)
        headers.forEach { (key, value) -> builder.header(key, value) }
        if (method == "POST") {
            builder.post((body ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
        } else {
            builder.get()
        }

        ParserNetwork.okHttpClient.newCall(builder.build()).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("AniZone HTTP ${response.code} while loading episodes")
            }
            return HttpResult(responseBody, response.headers("Set-Cookie"))
        }
    }

    private fun pageHeaders(referer: String): Map<String, String> = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept-Language" to "en-US,en;q=0.9",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to referer
    )

    private fun mergeCookies(target: LinkedHashMap<String, String>, values: List<String>) {
        values.forEach { raw ->
            val pair = raw.substringBefore(';').trim()
            val separator = pair.indexOf('=')
            if (separator > 0) {
                target[pair.substring(0, separator)] = pair.substring(separator + 1)
            }
        }
    }

    private fun parseStaticEpisodeItems(document: org.jsoup.nodes.Document): List<JsonElement> =
        document.select("ul.grid > li, ul.grid-cols-1 > li").mapNotNull { li ->
            val href = li.selectFirst("a")?.attr("href")?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            val number = href.trimEnd('/').substringAfterLast('/')
            val title = li.selectFirst("h3")?.text()?.trim().orEmpty()
            val thumbnail = li.selectFirst("div.absolute img")?.attr("src").orEmpty()
            JsonObject(
                mapOf(
                    "slug" to JsonPrimitive(number),
                    "title_list" to JsonObject(mapOf("1" to JsonPrimitive(title))),
                    "snapshot" to JsonPrimitive(thumbnail)
                )
            )
        }

    private fun parseEpisode(element: JsonElement): ParsedEpisode? {
        val item = element as? JsonObject ?: return null
        val rawSlug = item["slug"].string().orEmpty()
        val number = rawSlug.toDoubleOrNull()?.let { rawSlug }
            ?: item["url"].string()?.trimEnd('/')?.substringAfterLast('/')
                ?.takeIf { it.toDoubleOrNull() != null }
            ?: return null
        return ParsedEpisode(
            number = number,
            title = (item["title_list"] as? JsonObject).firstTitle("1", "5"),
            thumbnail = item["snapshot"].string()?.takeIf(String::isNotBlank)
        )
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?
    ): List<VideoServer> = if (episodeLink.isBlank()) emptyList() else
        listOf(VideoServer("MULTI", "$hostUrl/anime/$episodeLink"))

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor =
        AniZoneExtractor(server)

    companion object {
        private const val MAX_EPISODE_PAGES = 100
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val PERCENT_ENCODED = Regex("%[0-9A-Fa-f]{2}")
        private val CURSOR_REGEX = Regex("""nextCursor:\s*'([^']+)'""")
        private val HAS_MORE_REGEX = Regex("""hasMore:\s*true""", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Extract JSON.parse('...') arguments without regex backtracking on escaped payloads. */
        internal fun extractJsonArgument(source: String, key: String): String? {
            var searchFrom = 0
            var argumentStart = -1
            while (searchFrom < source.length) {
                val keyStart = source.indexOf(key, searchFrom)
                if (keyStart < 0) return null
                var index = keyStart + key.length
                while (index < source.length && source[index].isWhitespace()) index++
                if (index >= source.length || source[index] != ':') {
                    searchFrom = keyStart + key.length
                    continue
                }
                index++
                while (index < source.length && source[index].isWhitespace()) index++
                val marker = "JSON.parse('"
                if (source.regionMatches(index, marker, 0, marker.length)) {
                    argumentStart = index + marker.length
                    break
                }
                searchFrom = keyStart + key.length
            }
            if (argumentStart < 0) return null

            val out = StringBuilder()
            var index = argumentStart
            while (index < source.length) {
                val character = source[index]
                when (character) {
                    '\\' -> {
                        out.append(character)
                        if (index + 1 < source.length) out.append(source[++index])
                    }
                    '\'' -> return out.toString()
                    else -> out.append(character)
                }
                index++
            }
            return null
        }

        fun parseAlpineJson(raw: String): JsonElement? = runCatching {
            json.parseToJsonElement(
                raw.replace("""\u0022""", "\"")
                    .replace("""\\/""", "/")
                    .replace("""\\u""", """\u""")
                    .replace("""\'""", "'")
            )
        }.getOrNull()

        fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.contentOrNull

        fun JsonObject?.firstTitle(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { this?.get(it).string()?.takeIf(String::isNotBlank) }
    }
}
