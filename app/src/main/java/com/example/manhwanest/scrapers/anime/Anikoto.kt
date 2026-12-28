package com.example.manhwanest.scrapers.anime

import kotlinx.coroutines.CancellationException
import com.example.manhwanest.scrapers.BaseAnimeParser
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse
import com.example.manhwanest.scrapers.VideoExtractor
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.anime.extractors.AnikotoExtractor
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/** Anikoto's site-backed provider, adapted to MangaNest's parser interfaces. */
class Anikoto : BaseAnimeParser() {
    override val name = "Anikoto"
    override val saveName = "Anikoto"
    override val hostUrl = "https://anikototv.bz"
    override val isDubAvailableSeparately = false

    override suspend fun search(query: String): List<ShowResponse> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        return try {
            // Keep this native: search Anikoto's own filter page, not Saikou's private backend.
            val html = ParserNetwork.requireInitialized().get(
                "$hostUrl/filter",
                params = mapOf("keyword" to cleanQuery),
                headers = pageHeaders("$hostUrl/")
            ).text
            val document = Jsoup.parse(html, hostUrl)
            val seen = linkedSetOf<String>()
            val results = mutableListOf<ShowResponse>()

            // Search cards have changed markup over time. Anchor-first parsing keeps each
            // title/alias/poster attached to the exact /watch/ URL that owns the result.
            for (anchor in document.select("a[href*=/watch/]").toList()) {
                val href = anchor.absUrl("href").ifBlank { anchor.attr("href").trim() }
                val path = runCatching { URI(href).path }.getOrNull().orEmpty()
                val slug = path.substringAfter("/watch/", "").trim('/').substringBefore('/')
                if (slug.isBlank() || !seen.add(slug)) continue

                val card: Element = anchor.closest(".flw-item, .item, .film_list-wrap, .film-item")
                    ?: anchor.parent()
                    ?: anchor
                val aliases = collectTitleAliases(anchor, card, slug)
                val primaryTitle = sequenceOf(
                    card.selectFirst(".film-name")?.text(),
                    card.selectFirst(".name")?.text(),
                    anchor.text(),
                    card.attr("data-title"),
                    slugToTitle(slug)
                ).mapNotNull { cleanTitleValue(it) }.firstOrNull() ?: slugToTitle(slug)

                val otherNames = aliases
                    .filterNot { it.equals(primaryTitle, ignoreCase = true) }
                    .distinctBy { normalizeTitle(it) }
                val image = card.selectFirst("img")?.let { img ->
                    sequenceOf(
                        img.attr("data-src"), img.attr("data-lazy-src"),
                        img.attr("data-original"), img.attr("src")
                    ).mapNotNull { it.trim().takeIf(String::isNotBlank) }.firstOrNull()
                }.orEmpty()

                results += ShowResponse(
                    name = primaryTitle,
                    link = slug,
                    coverUrl = FileUrl(resolveUrl(image)),
                    otherNames = otherNames,
                    extra = mapOf(
                        "slug" to slug,
                        "sourceTitle" to primaryTitle,
                        "searchQuery" to cleanQuery
                    )
                )
            }
            results
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Anikoto search failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    /** Collect every title variant exposed by one Anikoto search card. */
    private fun collectTitleAliases(anchor: Element, card: Element, slug: String): List<String> {
        val values = linkedSetOf<String>()
        fun add(value: String?) {
            cleanTitleValue(value)?.let { values.add(it) }
        }

        add(anchor.text())
        add(anchor.attr("title"))
        add(anchor.attr("data-title"))
        add(anchor.attr("data-jname"))
        add(card.attr("title"))
        add(card.attr("data-title"))
        add(card.attr("data-jname"))
        add(card.attr("data-name"))

        // These are the common primary/alternate-title fields used by Anikoto cards.
        for (selector in listOf(
            ".film-name", ".name", ".dynamic-name", ".film-title",
            ".japanese-name", ".alt-name", "[data-jname]", "[data-title]"
        )) {
            card.select(selector).forEach { element ->
                add(element.text())
                add(element.attr("title"))
                add(element.attr("data-title"))
                add(element.attr("data-jname"))
                add(element.attr("data-name"))
            }
        }
        card.select("img").forEach { image ->
            add(image.attr("alt"))
            add(image.attr("title"))
            add(image.attr("data-title"))
        }

        // The slug is a useful last-resort alias (remove the site's short random suffix).
        add(slugToTitle(slug))
        return values.toList()
    }

    private fun cleanTitleValue(value: String?): String? {
        val cleaned = value.orEmpty()
            .replace(Regex("\\s+"), " ")
            .replace(Regex("(?i)^watch\\s+"), "")
            .trim()
        return cleaned.takeIf {
            it.isNotBlank() && it.length in 2..140 &&
                !it.equals("watch", true) && !it.equals("play", true)
        }
    }

    private fun slugToTitle(slug: String): String = slug
        .replace(Regex("-[a-z0-9]{5}$", RegexOption.IGNORE_CASE), "")
        .replace('-', ' ')
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun normalizeTitle(value: String): String = value.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    override suspend fun loadEpisodes(animeLink: String, extra: Map<String, String>?): List<Episode> {
        if (animeLink.isBlank()) return emptyList()
        return try {
            val slug = extra?.get("slug") ?: animeLink.substringAfterLast('/').trim('/')
            val watchUrl = "$hostUrl/watch/$slug"
            // This page request establishes the session cookie required by the AJAX endpoints.
            val watchPage = ParserNetwork.requireInitialized().get(
                watchUrl, headers = pageHeaders("$hostUrl/")
            ).text
            val watchDoc = Jsoup.parse(watchPage, watchUrl)
            val numericId = watchDoc.selectFirst("[data-id]")?.attr("data-id")?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("Anikoto show ID was not found on the watch page.")

            val response = ParserNetwork.requireInitialized().get(
                "$hostUrl/ajax/episode/list/$numericId",
                headers = ajaxHeaders(watchUrl) + noCacheHeaders()
            ).text
            val payload = ParserNetwork.json.parseToJsonElement(response) as? JsonObject
                ?: throw IllegalStateException("Anikoto returned an invalid episode response.")
            val html = payload["result"].primitiveString().orEmpty()
            val document = Jsoup.parse(html, watchUrl)
            val episodeElements = document.select("a[data-ids], a.ep-item, [data-ids][data-num]")
            episodeElements.mapNotNull { item ->
                val ids = item.attr("data-ids").trim()
                if (ids.isBlank()) return@mapNotNull null
                val number = (item.attr("data-num").ifBlank { item.text() })
                    .trim().let { Regex("\\d+(?:\\.\\d+)?").find(it)?.value }.orEmpty()
                if (number.isBlank()) return@mapNotNull null
                val epSlug = item.attr("data-slug").ifBlank { number }
                val title = sequenceOf(
                    item.selectFirst(".ep-name, .d-title")?.text(),
                    item.attr("title")
                ).firstOrNull { !it.isNullOrBlank() }?.trim()?.takeIf { it != number }
                    ?: "Episode $number"
                Episode(
                    number = number,
                    link = "$slug/$epSlug",
                    title = title,
                    isFiller = item.classNames().any { it.contains("filler", true) } ||
                        item.parent()?.classNames()?.any { it.contains("filler", true) } == true,
                    extra = mapOf(
                        "showSlug" to slug,
                        "showId" to numericId,
                        "episodeSlug" to epSlug,
                        "serverIds" to ids,
                        "hasSub" to (item.attr("data-sub") == "1").toString(),
                        "hasDub" to (item.attr("data-dub") == "1").toString()
                    )
                )
            }.distinctBy { it.number }
                .sortedWith(compareBy({ it.number.toDoubleOrNull() ?: Double.MAX_VALUE }, { it.number }))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Anikoto episode loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadVideoServers(episodeLink: String, extra: Map<String, String>?): List<VideoServer> {
        val ids = extra?.get("serverIds").orEmpty()
        if (ids.isBlank()) {
            setUserText("Anikoto did not provide server IDs for this episode.")
            return emptyList()
        }
        return try {
            val slug = extra?.get("showSlug").orEmpty()
            val watchUrl = if (slug.isNotBlank()) "$hostUrl/watch/$slug" else "$hostUrl/"
            // Anikoto encodes the server-list parameters together as `servers&eps=...`.
            val serverParams = linkedMapOf("servers" to ids.substringBefore("&eps="))
            ids.substringAfter("&eps=", "").takeIf(String::isNotBlank)?.let { serverParams["eps"] = it }

            val response = ParserNetwork.requireInitialized().get(
                "$hostUrl/ajax/server/list",
                params = serverParams,
                headers = ajaxHeaders(watchUrl) + noCacheHeaders()
            ).text
            val payload = ParserNetwork.json.parseToJsonElement(response) as? JsonObject
                ?: throw IllegalStateException("Anikoto returned an invalid server-list response.")
            val html = payload["result"].primitiveString().orEmpty()
            val doc = Jsoup.parse(html, watchUrl)
            // Like Saikou, expose SUB and DUB servers together for each episode.
            // The site's server-list HTML groups entries under .type[data-type="sub|dub"].
            // Keep the audio type attached to each server so users can distinguish them.
            val servers = doc.select(".type li[data-link-id], li[data-link-id]").mapNotNull { li ->
                val linkId = li.attr("data-link-id").trim()
                if (linkId.isBlank()) return@mapNotNull null

                val group = li.closest(".type")
                val rawAudio = group?.attr("data-type")?.trim()?.lowercase().orEmpty()
                val audio = when (rawAudio) {
                    "sub", "" -> "sub"
                    "dub" -> "dub"
                    else -> return@mapNotNull null
                }
                val label = li.text().trim().ifBlank { "Server" }
                ServerItem(audio, linkId, label)
            }.distinctBy { it.audio to it.linkId }

            // Do not filter by selectDub here. Saikou combines both arrays and labels
            // each server (SUB - ... / DUB - ...) in the same server picker.
            val resolved = mutableListOf<VideoServer>()
            for (item in servers) {
                // Anikoto's server label can be only "HD 1"; SUB/DUB is carried
                // separately by the enclosing audio group. Filter by both fields.
                if (isHiddenServer(item.audio, item.name)) continue

                val serverResponse = ParserNetwork.requireInitialized().get(
                    "$hostUrl/ajax/server",
                    params = mapOf("get" to item.linkId),
                    headers = ajaxHeaders(watchUrl) + noCacheHeaders()
                ).text
                val data = ParserNetwork.json.parseToJsonElement(serverResponse) as? JsonObject ?: continue
                val embed = data["result"].objString("url")?.takeIf(String::isNotBlank) ?: continue
                resolved += VideoServer(
                    name = "${item.audio.uppercase()} · ${item.name}",
                    embed = FileUrl(resolveUrl(embed), mapOf("Referer" to watchUrl)),
                    extraData = mapOf("audio" to item.audio, "serverName" to item.name, "referer" to watchUrl)
                )
            }
            // Final safeguard: the picker must never receive DUB HD 1, even if
            // Anikoto changes the label formatting or a duplicate entry slips through.
            val visibleServers = resolved
                .filterNot { server ->
                    val audio = server.extraData?.get("audio").orEmpty()
                    val label = server.extraData?.get("serverName").orEmpty().ifBlank { server.name }
                    isHiddenServer(audio, label) || isHiddenServer(audio, server.name)
                }
                .distinctBy { it.embed.url }

            if (visibleServers.isEmpty()) setUserText("Anikoto returned no usable server links. Try another episode or retry later.")
            visibleServers
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("Anikoto server loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor = AnikotoExtractor(server)

    private data class ServerItem(val audio: String, val linkId: String, val name: String)

    private fun isHiddenServer(audio: String, serverName: String): Boolean {
        if (!audio.equals("dub", ignoreCase = true)) return false
        val normalized = serverName.lowercase().filter(Char::isLetterOrDigit)
        // Matches "HD 1", "HD1", "DUB HD 1", and "HD 1 Dub",
        // without accidentally hiding HD 10 or other numbered servers.
        return normalized.matches(Regex(".*hd0?1(dub)?$")) ||
                normalized == "dubhd01" ||
                normalized == "dubhd1"
    }

    private fun ajaxHeaders(referer: String) = mapOf(
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "Referer" to referer,
        "X-Requested-With" to "XMLHttpRequest"
    )

    private fun pageHeaders(referer: String) = mapOf(
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to referer
    )

    private fun noCacheHeaders() = mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache")

    private fun resolveUrl(value: String): String = when {
        value.isBlank() -> ""
        value.startsWith("https://") || value.startsWith("http://") -> value
        value.startsWith("//") -> "https:$value"
        else -> URI(hostUrl).resolve(value).toString()
    }

    private fun JsonElement?.primitiveString(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement?.objString(key: String): String? = (this as? JsonObject)?.get(key).primitiveString()
}
