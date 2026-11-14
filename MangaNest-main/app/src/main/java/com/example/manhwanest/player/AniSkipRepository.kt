package com.example.manhwanest.player

import com.example.manhwanest.scrapers.ParserNetwork
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** AniSkip timestamp lookup, following Saikou's AniSkip v2 endpoint and interval model. */
object AniSkipRepository {
    data class SkipInterval(
        val startTimeMs: Long,
        val endTimeMs: Long,
        val type: String,
        val skipId: String
    )

    /** Blocking call: invoke from a worker thread, never from the main thread. */
    fun fetchSkipIntervals(malId: Int, episodeNumber: Int, durationSeconds: Long): List<SkipInterval> {
        require(malId > 0) { "A valid MyAnimeList ID is required." }
        require(episodeNumber > 0) { "A valid episode number is required." }
        require(durationSeconds > 0L) { "A valid episode duration is required." }

        // AniSkip v2 supports recap timestamps; keep recap in this request alongside OP/ED types.
        // This matches the skip-type list used by Saikou's AniSkip implementation.
        val url = "https://api.aniskip.com/v2/skip-times/$malId/$episodeNumber" +
            "?types%5B%5D=ed&types%5B%5D=mixed-ed&types%5B%5D=mixed-op" +
            "&types%5B%5D=op&types%5B%5D=recap&episodeLength=$durationSeconds"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "MangaNest/2.0")
            .build()

        ParserNetwork.requireInitialized()
        ParserNetwork.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("AniSkip returned HTTP ${response.code}")
            }
            val body = response.body?.string()
                ?: throw IllegalStateException("AniSkip returned an empty response")
            val root = ParserNetwork.json.parseToJsonElement(body).jsonObject
            val found = root["found"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
            if (!found) return emptyList()

            val results = root["results"]?.jsonArray ?: return emptyList()
            return results.mapNotNull { item ->
                runCatching {
                    val obj = item.jsonObject
                    val interval = obj["interval"]!!.jsonObject
                    val start = interval["startTime"]!!.jsonPrimitive.doubleOrNull!!
                    val end = interval["endTime"]!!.jsonPrimitive.doubleOrNull!!
                    val type = obj["skipType"]!!.jsonPrimitive.content
                    val id = obj["skipId"]?.jsonPrimitive?.content.orEmpty()
                    val startMs = (start * 1000.0).toLong()
                    val endMs = (end * 1000.0).toLong()
                    if (startMs < 0L || endMs <= startMs) null
                    else SkipInterval(startMs, endMs, type.toDisplayType(), id)
                }.getOrNull()
            }.sortedBy { it.startTimeMs }
        }
    }

    private fun String.toDisplayType(): String = when (this) {
        "op" -> "Opening"
        "ed" -> "Ending"
        "recap" -> "Recap"
        "mixed-ed" -> "Mixed Ending"
        "mixed-op" -> "Mixed Opening"
        else -> this.replace('-', ' ').replaceFirstChar { it.uppercase() }
    }
}
