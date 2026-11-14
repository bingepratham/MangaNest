package com.example.manhwanest.scrapers.anime.extractors

import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.SubtitleType
import java.net.URI

/**
 * Detects the actual subtitle payload format.
 *
 * Some providers expose ASS/SSA payloads through extensionless URLs (or URLs
 * whose suffix does not match the payload). Trusting the URL suffix alone can
 * make Media3 feed ASS text to its WebVTT parser.
 */
internal object SubtitleFormatDetector {

    suspend fun detect(
        url: String,
        headers: Map<String, String>,
        fallback: SubtitleType = typeFromUrl(url) ?: SubtitleType.VTT
    ): SubtitleType {
        val contentType = runCatching {
            ParserNetwork.requireInitialized().get(url, headers = headers).text
        }.getOrNull()

        return contentType?.let(::typeFromContent)
            ?: typeFromUrl(url)
            ?: fallback
    }

    internal fun typeFromContent(content: String): SubtitleType? {
        val sample = content
            .removePrefix("\uFEFF")
            .trimStart()

        if (sample.isEmpty()) return null

        return when {
            sample.startsWith("[Script Info]", ignoreCase = true) ||
                sample.startsWith("[V4 Styles]", ignoreCase = true) ||
                sample.startsWith("[V4+ Styles]", ignoreCase = true) ||
                sample.contains("\n[Events]", ignoreCase = true) ||
                sample.contains("\r\n[Events]", ignoreCase = true) ||
                sample.contains("\nDialogue:", ignoreCase = true) ||
                sample.startsWith("Dialogue:", ignoreCase = true) ->
                SubtitleType.ASS

            sample.startsWith("WEBVTT", ignoreCase = true) ->
                SubtitleType.VTT

            Regex("""(?m)^\s*\d{2}:\d{2}:\d{2}[,.]\d{3}\s*-->""")
                .containsMatchIn(sample) ->
                SubtitleType.SRT

            else -> null
        }
    }

    private fun typeFromUrl(url: String): SubtitleType? {
        val path = runCatching { URI(url).path.orEmpty().lowercase() }.getOrDefault("")
        return when {
            path.endsWith(".ass") || path.endsWith(".ssa") -> SubtitleType.ASS
            path.endsWith(".srt") -> SubtitleType.SRT
            path.endsWith(".vtt") -> SubtitleType.VTT
            else -> null
        }
    }
}
