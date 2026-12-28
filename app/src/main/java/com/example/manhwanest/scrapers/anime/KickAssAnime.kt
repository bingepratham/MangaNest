package com.example.manhwanest.scrapers.anime

import kotlinx.coroutines.CancellationException

import com.example.manhwanest.scrapers.BaseAnimeParser
import com.example.manhwanest.scrapers.Episode
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.ShowResponse
import com.example.manhwanest.scrapers.VideoExtractor
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.anime.extractors.KickAssAnimeExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

@OptIn(InternalSerializationApi::class)
class KickAssAnime : BaseAnimeParser() {
    override val name = "KickAssAnime"
    override val saveName = "KickAssAnime"
    override val hostUrl = "https://kaa.al"
    override val isDubAvailableSeparately = false

    private val apiUrl: String get() = "$hostUrl/api/show"

    override suspend fun search(query: String): List<ShowResponse> = runCatching {
        if (query.isBlank()) return emptyList()

        val body = buildJsonObject {
            put("page", 1)
            put("query", query)
        }.toString().toRequestBody("application/json".toMediaType())

        val response = ParserNetwork.requireInitialized().post(
            "$hostUrl/api/fsearch",
            headers = mapOf(
                "Accept" to "application/json, text/plain, */*",
                "Referer" to "$hostUrl/search?q=${URLEncoder.encode(query, "UTF-8")}"
            ),
            requestBody = body
        ).parsed<SearchResponse>()

        response.result.map { item ->
            ShowResponse(
                name = item.title.ifBlank { item.titleEn.orEmpty() },
                link = item.slug,
                coverUrl = FileUrl("$hostUrl/${item.poster.url.trimStart('/')}"),
                otherNames = listOfNotNull(item.titleEn).filter { it.isNotBlank() && it != item.title }
            )
        }
    }.onFailure { if (it is CancellationException) throw it; setUserText("KickAssAnime search failed: ${it.message ?: "unknown error"}") }
        .getOrDefault(emptyList())

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?
    ): List<Episode> {
        if (animeLink.isBlank()) return emptyList()

        return try {
            val client = ParserNetwork.requireInitialized()
            val languages = client.get("$apiUrl/$animeLink/language")
                .parsed<LanguagesResponse>().result
            val orderedLanguages = languages.sortedWith(
                compareBy<String>({ it != PREFERRED_LANG }, { it != SECONDARY_LANG })
            )

            var loadedEpisodes: List<Episode>? = null

            for (language in orderedLanguages) {
                val firstPage: EpisodesResponse = try {
                    client.get(
                        "$apiUrl/$animeLink/episodes",
                        params = mapOf("page" to "1", "lang" to language)
                    ).parsed<EpisodesResponse>()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    continue
                }

                if (firstPage.result.isEmpty()) continue

                val remainingPages: List<EpisodeItem> = coroutineScope {
                    (2..firstPage.pages.size).map { page ->
                        async<List<EpisodeItem>> {
                            try {
                                client.get(
                                    "$apiUrl/$animeLink/episodes",
                                    params = mapOf("page" to page.toString(), "lang" to language)
                                ).parsed<EpisodesResponse>().result
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList<EpisodeItem>()
                            }
                        }
                    }.awaitAll().flatten()
                }

                loadedEpisodes = (firstPage.result + remainingPages).map { episode ->
                    Episode(
                        number = episode.episodeString,
                        link = "$animeLink/episode/ep-${episode.episodeString}-${episode.slug}",
                        title = episode.title?.takeIf(String::isNotBlank)
                            ?: "Episode ${episode.episodeString}",
                        extra = mapOf("language" to language)
                    )
                }
                break
            }

            loadedEpisodes ?: emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            setUserText("KickAssAnime episode loading failed: ${error.message ?: "unknown error"}")
            emptyList()
        }
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?
    ): List<VideoServer> = runCatching {
        if (episodeLink.isBlank()) return emptyList()
        ParserNetwork.requireInitialized()
            .get("$apiUrl/$episodeLink")
            .parsed<ServersResponse>()
            .servers
            .map { VideoServer(name = it.name, embed = FileUrl(it.src)) }
    }.onFailure { if (it is CancellationException) throw it; setUserText("KickAssAnime server loading failed: ${it.message ?: "unknown error"}") }
        .getOrDefault(emptyList())

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor =
        KickAssAnimeExtractor(server)

    @Serializable
    private data class Poster(val url: String = "")

    @Serializable
    private data class ShowItem(
        val title: String = "",
        val title_en: String? = null,
        val slug: String,
        val poster: Poster = Poster()
    ) {
        val titleEn: String? get() = title_en
    }

    @Serializable
    private data class SearchResponse(val result: List<ShowItem> = emptyList())

    @Serializable
    private data class LanguagesResponse(val result: List<String> = emptyList())

    @Serializable
    private data class EpisodeItem(
        val episode_string: String,
        val title: String? = null,
        val slug: String
    ) {
        val episodeString: String get() = episode_string
    }

    @Serializable
    private data class EpisodesResponse(
        val pages: List<JsonElement> = emptyList(),
        val result: List<EpisodeItem> = emptyList()
    )

    @Serializable
    private data class ServerItem(val name: String, val src: String)

    @Serializable
    private data class ServersResponse(val servers: List<ServerItem> = emptyList())

    private companion object {
        const val PREFERRED_LANG = "ja-JP"
        const val SECONDARY_LANG = "en-US"
    }
}
