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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Adapted KickAssAnime player extractor. No Saikou application globals are used. */
class KickAssAnimeExtractor(override val server: VideoServer) : VideoExtractor() {
    override suspend fun extract(): VideoContainer = runCatching {
        val finalUrl = if (server.embed.url.contains("/vast")) {
            server.embed.url.toHttpUrl().newBuilder()
                .encodedPath("/cat-player/player")
                .build()
                .toString()
        } else server.embed.url

        val finalHttpUrl = finalUrl.toHttpUrlOrNull()
            ?: return VideoContainer(emptyList())
        val host = finalHttpUrl.host
        val html = ParserNetwork.requireInitialized()
            .get(finalUrl, headers = mapOf("User-Agent" to USER_AGENT)).text
        val cleanHtml = html.replace("&quot;", "\"")
        // The embed host often checks both Referer and Origin on playlist and segment requests.
        val videoHeaders = mapOf(
            "User-Agent" to USER_AGENT,
            "Referer" to finalUrl,
            "Origin" to "${finalHttpUrl.scheme}://$host"
        )

        fun fixUrl(raw: String): String {
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("https://") || trimmed.startsWith("http://") ->
                    trimmed.replace(HTTP_PREFIX_REGEX, "$1//")
                trimmed.startsWith("//") -> "https:${trimmed}"
                else -> finalHttpUrl.resolve(trimmed)?.toString() ?: trimmed
            }
        }

        fun decodeHex(hex: String): ByteArray {
            require(hex.length % 2 == 0) { "Invalid hex data" }
            return ByteArray(hex.length / 2) {
                hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
            }
        }

        val playlistUrl: String
        val isHls: Boolean
        val subtitleData = mutableListOf<Triple<String, String, String>>()

        if (cleanHtml.contains("manifest\":[0,\"")) {
            val manifest = MANIFEST_REGEX.find(cleanHtml)?.groupValues?.get(1)
                ?: return VideoContainer(emptyList())
            playlistUrl = fixUrl(manifest)
            isHls = playlistUrl.contains(".m3u8", ignoreCase = true)

            TRACK_REGEX.findAll(cleanHtml).forEach { match ->
                val subtitleUrl = fixUrl(match.groupValues[3].replace("\\/", "/"))
                if (subtitleUrl.toHttpUrlOrNull() != null) {
                    subtitleData += Triple(subtitleUrl, match.groupValues[2], match.groupValues[1])
                }
            }
        } else {
            if (!html.contains("cid: '")) return VideoContainer(emptyList())

            val serverName = server.name
            val isBird = serverName == "BirdStream"
            val mid = if (serverName == "DuckStream") "mid" else "id"
            val query = finalHttpUrl.queryParameter(mid)
                ?: return VideoContainer(emptyList())

            val keyText = when (serverName) {
                "VidStreaming" -> "e13d38099bf562e8b9851a652d2043d3"
                "DuckStream" -> "4504447b74641ad972980a6b8ffd7631"
                "BirdStream" -> "4b14d0ff625163e3c9a7c47926484bf2"
                else -> return VideoContainer(emptyList())
            }
            val key = keyText.toByteArray()
            val cidParts = String(decodeHex(html.substringAfter("cid: '").substringBefore("'"))).split("|")
            if (cidParts.size < 2) return VideoContainer(emptyList())

            val timestamp = (System.currentTimeMillis() / 1000 + 60).toString()
            val route = cidParts[1].replace("player.php", "source.php")
            val signatureInput = cidParts[0] + USER_AGENT + route + query +
                (if (isBird) "" else timestamp) + keyText
            val signature = MessageDigest.getInstance("SHA-1")
                .digest(signatureInput.toByteArray())
                .joinToString("") { "%02x".format(it) }

            // Resolve the decoded route against the embed URL and encode query values
            // rather than concatenating them. This avoids malformed signed URLs when
            // the provider's id contains reserved URL characters.
            val sourceBase = finalHttpUrl.resolve(route)
                ?: return VideoContainer(emptyList())
            val sourceUrlBuilder = sourceBase.newBuilder()
                .query(null)
                .addQueryParameter(mid, query)
            if (!isBird) sourceUrlBuilder.addQueryParameter("e", timestamp)
            val sourceUrl = sourceUrlBuilder
                .addQueryParameter("s", signature)
                .build()
                .toString()
            val response = ParserNetwork.requireInitialized().get(
                sourceUrl,
                headers = mapOf(
                    "User-Agent" to USER_AGENT,
                    "Referer" to finalUrl,
                    "Origin" to "https://$host"
                )
            ).text

            val encryptedParts = response.substringAfter(":\"", "")
                .substringBefore('"')
                .replace("\\", "")
                .split(":")
            if (encryptedParts.size != 2) return VideoContainer(emptyList())

            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
                init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(key, "AES"),
                    IvParameterSpec(decodeHex(encryptedParts[1]))
                )
            }
            val decrypted = String(
                cipher.doFinal(Base64.getDecoder().decode(encryptedParts[0])),
                Charsets.UTF_8
            )
            val videoData = json.parseToJsonElement(decrypted) as? JsonObject
                ?: return VideoContainer(emptyList())

            val hls = videoData["hls"].string().orEmpty()
            val dash = videoData["dash"].string().orEmpty()
            playlistUrl = fixUrl(hls.ifEmpty { dash })
            isHls = hls.isNotBlank()

            (videoData["subtitles"] as? JsonArray).orEmpty()
                .filterIsInstance<JsonObject>()
                .forEach { subtitle ->
                    val src = subtitle["src"].string() ?: return@forEach
                    subtitleData += Triple(
                        fixUrl(src),
                        subtitle["name"].string().orEmpty(),
                        subtitle["language"].string().orEmpty()
                    )
                }
        }

        if (playlistUrl.isBlank()) return VideoContainer(emptyList())

        val videos = listOf(
            Video(
                quality = null,
                format = if (isHls) VideoType.M3U8 else VideoType.DASH,
                file = FileUrl(playlistUrl, videoHeaders),
                extraNote = server.name
            )
        )

        val subtitles = mutableListOf<Subtitle>()
        for ((url, name, language) in subtitleData.filter { (_, name, language) ->
            language.startsWith("en", ignoreCase = true) ||
                name.contains("english", ignoreCase = true)
        }) {
            val subtitleType = SubtitleFormatDetector.detect(
                url = url,
                headers = videoHeaders,
                fallback = when {
                    url.substringBefore('?').endsWith(".ass", ignoreCase = true) ||
                        url.substringBefore('?').endsWith(".ssa", ignoreCase = true) -> SubtitleType.ASS
                    url.substringBefore('?').endsWith(".srt", ignoreCase = true) -> SubtitleType.SRT
                    else -> SubtitleType.VTT
                }
            )
            subtitles += Subtitle(
                language = "$name ($language)".trim(),
                file = FileUrl(url, videoHeaders),
                type = subtitleType,
                headers = videoHeaders,
                isDefault = false
            )
        }

        VideoContainer(videos, subtitles)
    }.getOrElse {
        if (it is CancellationException) throw it
        if (server.name.equals("BirdStream", ignoreCase = true)) {
            throw IllegalStateException(
                "BirdStream extraction failed: ${it.message ?: it.javaClass.simpleName}",
                it
            )
        }
        VideoContainer(emptyList())
    }

    private fun JsonElement?.string(): String? =
        (this as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:144.0) Gecko/20100101 Firefox/144.0"
        val HTTP_PREFIX_REGEX = Regex("""^(https?:)//+""")
        val MANIFEST_REGEX = Regex("""manifest":\[0,"(?:https?:)?(//[^"]+)"]""")
        val TRACK_REGEX = Regex(
            """"language":\[\d+,"([^"]+)"][^}]+?"name":\[\d+,"([^"]+)"][^}]+?"src":\[\d+,"([^"]+)"]"""
        )
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
    }
}
