package com.example.manhwanest.scrapers.anime.extractors

import android.util.Base64
import com.example.manhwanest.scrapers.FileUrl
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.Subtitle
import com.example.manhwanest.scrapers.SubtitleType
import com.example.manhwanest.scrapers.Video
import com.example.manhwanest.scrapers.VideoContainer
import com.example.manhwanest.scrapers.VideoExtractor
import com.example.manhwanest.scrapers.VideoServer
import com.example.manhwanest.scrapers.VideoType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URI
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** MegaPlay extractor ported from Saikou's actual implementation. */
class AnikotoExtractor(override val server: VideoServer) : VideoExtractor() {
    override suspend fun extract(): VideoContainer {
        try {
            val embedUrl = server.embed.url
            val siteReferer = server.embed.headers["Referer"] ?: "https://anikototv.to/"
            val userAgent = USER_AGENT

            val document = ParserNetwork.requireInitialized().get(
                embedUrl,
                headers = mapOf(
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                    "User-Agent" to userAgent,
                    "Referer" to siteReferer
                )
            ).document

            // This selector and title fallback are taken from Saikou's MegaPlay extractor.
            val mediaId = document.selectFirst("body div.mg3-player > div.fix-area")
                ?.attr("data-id")?.trim()?.takeIf(String::isNotEmpty)
                ?: TITLE_ID_REGEX.find(document.title())?.groupValues?.get(1)
                ?: throw IllegalStateException("MegaPlay media ID was not present in the embed page.")

            val embedHttpUrl = embedUrl.toHttpUrl()
            val params = linkedMapOf("id" to mediaId)
            embedHttpUrl.queryParameter("s")?.takeIf(String::isNotEmpty)?.let { params["s"] = it }
            val sourceUrl = STREAM_URL.toHttpUrl().newBuilder().apply {
                params.forEach { (key, value) -> addQueryParameter(key, value) }
            }.build().toString()

            val sourceText = ParserNetwork.requireInitialized().get(
                sourceUrl,
                headers = mapOf(
                    "Accept" to "application/json,*/*",
                    "User-Agent" to userAgent,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to embedUrl
                ) + noCacheHeaders()
            ).text
            val result = ParserNetwork.json.parseToJsonElement(sourceText) as? JsonObject
                ?: throw IllegalStateException("MegaPlay returned an invalid source response.")

            val sources = result["sources"]
            var streamUrl = (sources as? JsonObject)?.get("file").stringValue()
                ?: sources.stringValue()

            // Saikou's AES-256-CBC fallback for MegaPlay's encrypted `enc` payload.
            val encryptedValue = result["enc"].stringValue()?.takeIf(String::isNotEmpty)
            if (encryptedValue != null) {
                val encrypted = Base64.decode(encryptedValue, Base64.URL_SAFE)
                if (encrypted.isEmpty() || encrypted.size % 16 != 0) {
                    throw IllegalStateException("MegaPlay returned malformed encrypted source data.")
                }
                val key = ByteArray(32).also {
                    AES_KEY.toByteArray(Charsets.UTF_8).copyInto(it)
                }
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        SecretKeySpec(key, "AES"),
                        IvParameterSpec(AES_IV.toByteArray(Charsets.UTF_8))
                    )
                }
                val decrypted = ParserNetwork.json.parseToJsonElement(
                    String(cipher.doFinal(encrypted), Charsets.UTF_8)
                ) as? JsonObject
                decrypted?.get("file").stringValue()?.let { streamUrl = it }
            }

            val resolvedStreamUrl = streamUrl?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("MegaPlay did not return a playable stream URL.")
            var finalStreamUrl = URI(embedUrl).resolve(resolvedStreamUrl).toString()

            // Saikou's time-limited HMAC token generation for protected MegaPlay playlists.
            if (!TOKEN_PARAM_REGEX.containsMatchIn(finalStreamUrl)) {
                PATH_KEY_REGEX.find(finalStreamUrl)?.let { match ->
                    val pathKey = "${match.groupValues[1].lowercase()}/${match.groupValues[2].lowercase()}"
                    val payload = "${System.currentTimeMillis() / 1000 + 90}|$pathKey"
                    val mac = Mac.getInstance("HmacSHA256").apply {
                        init(SecretKeySpec(TOKEN_SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
                    }
                    val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
                    val signature = Base64.encodeToString(
                        mac.doFinal(payload.toByteArray(Charsets.UTF_8)), flags
                    )
                    val token = "${Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), flags)}.$signature"
                    finalStreamUrl = finalStreamUrl.toHttpUrl().newBuilder()
                        .addQueryParameter("token", token).build().toString()
                }
            }

            val embedUri = URI(embedUrl)
            val origin = "${embedUri.scheme}://${embedUri.authority}"
            val mediaHeaders = mapOf(
                "User-Agent" to userAgent,
                "Origin" to origin,
                "Referer" to "$origin/"
            )
            val video = Video(
                quality = null,
                format = if (M3U8_REGEX.containsMatchIn(finalStreamUrl)) VideoType.M3U8 else VideoType.CONTAINER,
                file = FileUrl(finalStreamUrl, mediaHeaders),
                extraNote = "MegaPlay"
            )

            // Keep all subtitle languages available to MangaNest's subtitle selector.
            val subtitles = (result["tracks"] as? JsonArray).orEmpty()
                .filterIsInstance<JsonObject>()
                .mapNotNull { track ->
                    val file = track["file"].stringValue()?.takeIf(String::isNotBlank)
                        ?: return@mapNotNull null
                    if (track["kind"].stringValue().equals("thumbnails", true)) return@mapNotNull null
                    val label = track["label"].stringValue() ?: track["name"].stringValue() ?: "Unknown"
                    val lowerPath = file.substringBefore('?').lowercase()
                    val type = when {
                        lowerPath.endsWith(".ass") -> SubtitleType.ASS
                        lowerPath.endsWith(".ssa") -> SubtitleType.ASS
                        lowerPath.endsWith(".srt") -> SubtitleType.SRT
                        else -> SubtitleType.VTT
                    }
                    Subtitle(
                        language = label,
                        file = FileUrl(URI(embedUrl).resolve(file).toString(), mediaHeaders),
                        type = type,
                        headers = mediaHeaders,
                        isDefault = track["default"].booleanValue()
                    )
                }.distinctBy { it.file.url }

            return VideoContainer(listOf(video), subtitles)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw IllegalStateException("Anikoto/MegaPlay extraction failed (${server.name}): ${error.message}", error)
        }
    }

    private fun noCacheHeaders() = mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache")

    private fun JsonElement?.stringValue(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement?.booleanValue(): Boolean =
        (this as? JsonPrimitive)?.booleanOrNull ?: false

    private companion object {
        const val STREAM_URL = "https://megaplay.buzz/stream/getSources"
        const val AES_KEY = "i?LMTAx0Q6,:}50U"
        const val AES_IV = "W0;27ToaUpl_P%'c"
        const val TOKEN_SECRET = "MpCdnT0k3n!9f2K#xQ7vL5mR8wN1pY4s"
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:144.0) Gecko/20100101 Firefox/144.0"
        val TITLE_ID_REGEX = Regex("""File\s+(\d+)""", RegexOption.IGNORE_CASE)
        val TOKEN_PARAM_REGEX = Regex("""[?&]token=""", RegexOption.IGNORE_CASE)
        val PATH_KEY_REGEX = Regex("""/([a-f0-9]{32})/([a-f0-9]{32})/""", RegexOption.IGNORE_CASE)
        val M3U8_REGEX = Regex("""\.m3u8(?:$|[?#])""", RegexOption.IGNORE_CASE)
    }
}
