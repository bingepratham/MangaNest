package com.example.manhwanest.history

import android.content.Context
import android.util.Base64
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.MediaParser
import com.example.manhwanest.scrapers.ShowResponse
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/** Where the user last was in one title. */
data class HistoryEntry(
    val type: String, val mediaId: Int, val title: String, val number: String,
    val source: String, val server: String, val show: String, val cover: String,
    val total: Int, val time: Long
) {
    val key: String get() = HistoryStore.key(type, mediaId, title)

    fun showResponse(): ShowResponse? = runCatching {
        ObjectInputStream(ByteArrayInputStream(Base64.decode(show, Base64.NO_WRAP))).use {
            it.readObject() as ShowResponse
        }
    }.getOrNull()
}

/** One entry per title, newest first. Stays on this device. */
object HistoryStore {
    private const val PREFS = "history"
    private const val COVERS = "history_covers"

    fun key(type: String, mediaId: Int, title: String) =
        "$type|" + if (mediaId > 0) "$mediaId" else title.lowercase()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun rememberCover(context: Context, mediaId: Int, url: String?) {
        if (mediaId <= 0 || url.isNullOrBlank()) return
        context.getSharedPreferences(COVERS, Context.MODE_PRIVATE).edit().putString("$mediaId", url).apply()
    }

    @JvmStatic
    fun recordManga(
        context: Context, mediaId: Int, title: String, source: String,
        chapters: List<Chapter>?, index: Int, total: Int, progress: Int
    ) {
        val chapter = chapters?.getOrNull(index) ?: return
        if (title.isBlank()) return
        val cover = context.getSharedPreferences(COVERS, Context.MODE_PRIVATE).getString("$mediaId", "")
        // For manga, "server" holds the AniList progress, so resuming never lowers it.
        put(context, HistoryEntry(MediaParser.MANGA, mediaId, title, chapter.number, source, "$progress", "",
            cover.orEmpty(), total, System.currentTimeMillis()))
    }

    @JvmStatic
    fun recordAnime(
        context: Context, mediaId: Int, title: String, cover: String, source: String,
        server: String, show: Any?, number: String, total: Int
    ) {
        if (number.isBlank() || title.isBlank()) return
        // Offline playback has no live show: keep what an online session saved.
        val old = get(context, key(MediaParser.ANIME, mediaId, title))
        val packed = (show as? ShowResponse)?.let {
            runCatching {
                val bytes = ByteArrayOutputStream()
                ObjectOutputStream(bytes).use { out -> out.writeObject(it) }
                Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
            }.getOrNull()
        }
        val online = packed != null
        put(context, HistoryEntry(MediaParser.ANIME, mediaId, title, number,
            if (online) source else old?.source ?: source,
            if (online) server else old?.server.orEmpty(),
            packed ?: old?.show.orEmpty(), cover, total, System.currentTimeMillis()))
    }

    private fun put(context: Context, e: HistoryEntry) {
        val json = JSONObject().put("type", e.type).put("mediaId", e.mediaId).put("title", e.title)
            .put("number", e.number).put("source", e.source).put("server", e.server)
            .put("show", e.show).put("cover", e.cover).put("total", e.total).put("time", e.time)
        prefs(context).edit().putString(e.key, json.toString()).apply()
    }

    private fun parse(text: String): HistoryEntry? = runCatching {
        val j = JSONObject(text)
        HistoryEntry(j.getString("type"), j.getInt("mediaId"), j.getString("title"), j.getString("number"),
            j.getString("source"), j.getString("server"), j.getString("show"), j.getString("cover"),
            j.getInt("total"), j.getLong("time"))
    }.getOrNull()

    fun get(context: Context, key: String): HistoryEntry? =
        prefs(context).getString(key, null)?.let { parse(it) }

    fun all(context: Context): List<HistoryEntry> =
        prefs(context).all.values.mapNotNull { (it as? String)?.let(::parse) }.sortedByDescending { it.time }

    fun remove(context: Context, key: String) = prefs(context).edit().remove(key).apply()

    fun clear(context: Context) = prefs(context).edit().clear().apply()
}
