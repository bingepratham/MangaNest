package com.example.manhwanest.notify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One entry of the in-app notification inbox. */
class InboxItem(
    val key: String,        // unique: "<type>-<mediaId>-<number>"
    val mediaId: Int,
    val type: String,       // MANGA | ANIME
    val title: String,
    val cover: String?,
    val message: String,
    val time: Long,         // epoch millis
    val read: Boolean
)

/** The inbox lives in SharedPreferences (newest first, at most [MAX] entries). */
object InboxStore {
    private const val PREFS = "inbox"
    private const val KEY = "items"
    private const val MAX = 100

    @JvmStatic
    @Synchronized
    fun all(context: Context): List<InboxItem> {
        val text = prefs(context).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                InboxItem(
                    key = o.optString("key"),
                    mediaId = o.optInt("mediaId"),
                    type = o.optString("type"),
                    title = o.optString("title"),
                    cover = if (o.isNull("cover")) null else o.optString("cover"),
                    message = o.optString("message"),
                    time = o.optLong("time"),
                    read = o.optBoolean("read", false)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @JvmStatic
    fun unreadCount(context: Context): Int = all(context).count { !it.read }

    /** Adds an item (newest first). The same key is never added twice. */
    @JvmStatic
    @Synchronized
    fun add(context: Context, item: InboxItem): Boolean {
        val current = all(context)
        if (current.any { it.key == item.key }) return false
        save(context, (listOf(item) + current).take(MAX))
        return true
    }

    @JvmStatic
    @Synchronized
    fun markRead(context: Context, key: String) {
        save(context, all(context).map { if (it.key == key && !it.read) copy(it, read = true) else it })
    }

    @JvmStatic
    @Synchronized
    fun markAllRead(context: Context) {
        save(context, all(context).map { if (it.read) it else copy(it, read = true) })
    }

    @JvmStatic
    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun copy(i: InboxItem, read: Boolean) =
        InboxItem(i.key, i.mediaId, i.type, i.title, i.cover, i.message, i.time, read)

    private fun save(context: Context, items: List<InboxItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("key", it.key).put("mediaId", it.mediaId).put("type", it.type)
                    .put("title", it.title).put("cover", it.cover ?: JSONObject.NULL)
                    .put("message", it.message).put("time", it.time).put("read", it.read)
            )
        }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
