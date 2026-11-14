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

    fun saveShowResponse(context: Context, mediaId: Int, response: ShowResponse) {
        checkIfVariablesAreEmpty()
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
}
