package com.example.manhwanest.notify

import android.content.Context
import org.json.JSONObject

/** Switches and "what did we already know" memory for the update checks. */
object NotifyPrefs {
    private const val PREFS = "settings"

    @JvmStatic fun animeAlerts(c: Context): Boolean = p(c).getBoolean("notify_anime", true)
    @JvmStatic fun mangaAlerts(c: Context): Boolean = p(c).getBoolean("notify_manga", true)
    @JvmStatic fun setAnimeAlerts(c: Context, on: Boolean) = p(c).edit().putBoolean("notify_anime", on).apply()
    @JvmStatic fun setMangaAlerts(c: Context, on: Boolean) = p(c).edit().putBoolean("notify_manga", on).apply()

    @JvmStatic fun lastChecked(c: Context): Long = p(c).getLong("notify_last_check", 0L)
    @JvmStatic fun markChecked(c: Context) = p(c).edit().putLong("notify_last_check", System.currentTimeMillis()).apply()

    @JvmStatic fun lastMangaCheck(c: Context): Long = p(c).getLong("notify_last_manga", 0L)
    @JvmStatic fun markMangaChecked(c: Context) = p(c).edit().putLong("notify_last_manga", System.currentTimeMillis()).apply()

    /** mediaId -> number of aired episodes we have already seen. */
    fun airedState(c: Context): Map<Int, Int> = readMap(c, "notify_aired").mapValues { it.value.toInt() }
    fun saveAiredState(c: Context, m: Map<Int, Int>) = writeMap(c, "notify_aired", m.mapValues { it.value.toDouble() })

    /** mediaId -> highest chapter number we have already seen. */
    fun chapterState(c: Context): Map<Int, Double> = readMap(c, "notify_chapters")
    fun saveChapterState(c: Context, m: Map<Int, Double>) = writeMap(c, "notify_chapters", m)

    private fun readMap(c: Context, key: String): Map<Int, Double> {
        val text = p(c).getString(key, null) ?: return emptyMap()
        return try {
            val o = JSONObject(text)
            o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to o.optDouble(k) } }.toMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun writeMap(c: Context, key: String, m: Map<Int, Double>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k.toString(), v) }
        p(c).edit().putString(key, o.toString()).apply()
    }

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
