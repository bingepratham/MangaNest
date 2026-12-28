package com.example.manhwanest.scrapers

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

/** Common contract shared by migrated manga and anime providers. */
abstract class BaseParser {
    abstract val name: String
    abstract val saveName: String
    abstract val hostUrl: String
    open val isNSFW: Boolean = false
    open val language: String = "English"

    @Volatile var showUserText: String = ""
        private set
    @Volatile var showUserTextListener: ((String) -> Unit)? = null

    abstract suspend fun search(query: String): List<ShowResponse>

    fun setUserText(message: String) {
        showUserText = message
        showUserTextListener?.invoke(message)
    }

    fun encode(input: String): String = URLEncoder.encode(input, "UTF-8").replace("+", "%20")
    fun decode(input: String): String = URLDecoder.decode(input, "UTF-8")

    fun checkIfVariablesAreEmpty() {
        require(hostUrl.isNotBlank()) { "Please provide hostUrl for $name" }
        require(name.isNotBlank()) { "Please provide a name for the parser" }
        require(saveName.isNotBlank()) { "Please provide saveName for $name" }
    }

    /**
     * Finds the best matching ShowResponse using fuzzy title comparison
     * against AniList media metadata. Reads saved entries first.
     *
     * Searches with season-stripped titles first (so every season of a franchise
     * shows up), then falls back to the original titles. Scoring is always done
     * against the ORIGINAL titles so the correct season is still picked.
     *
     * Copied from Saikou's BaseParser.autoSearch.
     **/
    open suspend fun autoSearch(context: Context, mediaObj: AutoSearchMedia): ShowResponse? {
        var response = loadSavedShowResponse(context, mediaObj.id)

        if (response != null) {
            setUserText("Selected : ${response.name}")
            return response
        }

        response = findMatch(mediaObj)

        if (response != null) {
            setUserText("Selected : ${response.name}")
            saveShowResponse(context, mediaObj.id, response)
        } else {
            setUserText("No results found")
        }

        return response
    }

    /** The search behind [autoSearch], without saving anything. The source picker uses it too. */
    suspend fun findMatch(mediaObj: AutoSearchMedia): ShowResponse? {
        val rawTitles = listOfNotNull(
            mediaObj.userPreferredName,
            mediaObj.nameRomaji
        ).filter { it.isNotBlank() }.distinct()

        if (rawTitles.isEmpty()) return null

        val targetTitles = AnilistTitles(
            (rawTitles + mediaObj.synonyms).filter { it.isNotBlank() }.distinct()
        )

        val searchTitles = (rawTitles.map { cleanTitle(it) } + rawTitles)
            .filter { it.isNotBlank() }
            .distinct()

        var searchResults: List<ShowResponse> = emptyList()
        for (title in searchTitles) {
            setUserText("Searching : $title")
            searchResults = search(title)
            if (searchResults.isNotEmpty()) break
        }

        if (searchResults.isNotEmpty()) {
            return findBestMatch(target = targetTitles, candidates = searchResults)
                ?: searchResults.firstOrNull()
        }
        return null
    }

    /**
     * Strips season / cour / part markers and trailing roman numerals so the
     * title is the bare franchise name. Falls back to the original title if
     * stripping would leave nothing.
     **/
    private fun cleanTitle(title: String): String {
        val cleaned = title
            // "2nd Season", "Final Season", "Third Cour", "Second Part"
            .replace(ordinalMarker, " ")
            // "Season 2", "Cour 2", "Part 4", "Season II"
            .replace(numberedMarker, " ")
            // "S2", "S02"
            .replace(shortSeason, " ")
            // Trailing roman numeral: "Overlord IV", "Overlord IV: ..." (uppercase only)
            .replace(trailingRoman, "")
            // Dangling punctuation left behind
            .replace(danglingPunct, "")
            .replace(multiSpace, " ")
            .trim()
        return cleaned.ifEmpty { title.trim() }
    }

    @JvmOverloads
    fun saveShowResponse(
        context: Context,
        mediaId: Int,
        response: ShowResponse,
        selected: Boolean = false
    ) {
        checkIfVariablesAreEmpty()
        val prefix = if (selected) "Selected" else "Found"
        setUserText("$prefix : ${response.name}")
        // Saikou wraps the file write in tryWith, so a failed write never loses the result.
        runCatching {
            val json = JSONObject().apply {
                put("name", response.name)
                put("link", response.link)
                put("coverUrl", response.coverUrl.url)
                put("coverHeaders", JSONObject(response.coverUrl.headers))
                put("otherNames", JSONArray(response.otherNames))
                response.total?.let { put("total", it) }
                response.extra?.let { put("extra", JSONObject(it)) }
            }
            context.applicationContext.openFileOutput(fileName(mediaId), Context.MODE_PRIVATE).use {
                it.write(json.toString().toByteArray(Charsets.UTF_8))
            }
        }
    }

    /** Forgets the saved match so the next load runs autoSearch again. */
    fun deleteSavedShowResponse(context: Context, mediaId: Int) {
        runCatching { context.applicationContext.deleteFile(fileName(mediaId)) }
    }

    fun loadSavedShowResponse(context: Context, mediaId: Int): ShowResponse? {
        checkIfVariablesAreEmpty()
        val file = fileName(mediaId)
        return runCatching {
            val raw = context.applicationContext.openFileInput(file).bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            val headersJson = json.optJSONObject("coverHeaders") ?: JSONObject()
            val headers = buildMap {
                headersJson.keys().forEach { key -> put(key, headersJson.getString(key)) }
            }
            val namesJson = json.optJSONArray("otherNames") ?: JSONArray()
            val names = (0 until namesJson.length()).map { namesJson.getString(it) }
            val extraJson = json.optJSONObject("extra")
            val extra = extraJson?.let {
                buildMap { it.keys().forEach { key -> put(key, it.getString(key)) } }
            }
            ShowResponse(
                name = json.getString("name"),
                link = json.getString("link"),
                coverUrl = FileUrl(json.getString("coverUrl"), headers),
                otherNames = names,
                total = if (json.has("total")) json.getInt("total") else null,
                extra = extra
            )
        }.getOrElse {
            runCatching { context.applicationContext.deleteFile(file) }
            null
        }
    }

    private fun fileName(mediaId: Int) = "${saveName}_$mediaId.showresponse.json"

    private companion object {
        const val ORDINAL = "(?:\\d+(?:st|nd|rd|th)|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|final)"
        const val ROMAN = "(?:II|III|IV|V|VI|VII|VIII|IX|X)"

        val ordinalMarker = Regex("\\b$ORDINAL\\s+(?:season|cour|part)\\b", RegexOption.IGNORE_CASE)
        val numberedMarker = Regex("\\b(?:season|cour|part)\\s*(?:\\d+|$ROMAN)\\b", RegexOption.IGNORE_CASE)
        val shortSeason = Regex("\\bS\\d{1,2}\\b")                      // case-sensitive
        val trailingRoman = Regex("\\s+$ROMAN(?=\\s*(?:[:\\-–]|$))")    // uppercase only
        val danglingPunct = Regex("\\s*[:\\-–,]+\\s*$")
        val multiSpace = Regex("\\s{2,}")
    }
}
