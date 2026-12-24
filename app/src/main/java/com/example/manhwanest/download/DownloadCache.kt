@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download

import android.content.Context
import android.util.Log
import com.example.manhwanest.download.anime.AnimeDownloads
import com.example.manhwanest.download.anime.AnimeOfflineStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** One episode or chapter. ref is the anime download id, or the manga chapter folder. */
data class CachedItem(val ref: String, val number: String, val name: String, val bytes: Long)

/** One card on the Downloads page. */
data class CachedTitle(
    val type: String,
    val key: String,
    val title: String,
    val cover: String,
    val items: List<CachedItem>
) {
    val bytes: Long get() = items.sumOf { it.bytes }
}

/** Saved covers plus a small index, so the Downloads page opens at once and works offline. */
object DownloadCache {
    const val ANIME = "anime"
    const val MANGA = "manga"
    private const val TAG = "DownloadCache"
    private val worker = Executors.newSingleThreadExecutor()
    /** Goes up each time a new index has been written, so screens can reload it. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun coverFile(context: Context, type: String, key: String): File {
        val hash = MessageDigest.getInstance("MD5").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "download_covers/${type}_$hash")
    }

    @JvmStatic
    @JvmOverloads
    fun saveCover(
        context: Context, type: String, key: String, url: String?,
        headers: Map<String, String> = emptyMap()
    ) {
        if (url.isNullOrBlank()) return
        val app = context.applicationContext
        worker.execute { fetch(coverFile(app, type, key), url, headers) }
    }

    private fun fetch(target: File, url: String, headers: Map<String, String>) {
        if (target.length() > 0) return
        val part = File(target.path + ".part")
        try {
            target.parentFile?.mkdirs()
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.renameTo(target)) { "Could not store cover" }
        } catch (e: Exception) {
            part.delete()
            Log.w(TAG, "Cover not saved: ${e.message}")
        }
    }

    /** The last saved index. Instant, no scanning. */
    fun cached(context: Context): List<CachedTitle> = runCatching {
        val array = JSONArray(File(context.filesDir, "download_index.json").readText())
        List(array.length()) { i ->
            val title = array.getJSONObject(i)
            val items = title.getJSONArray("items")
            CachedTitle(
                title.getString("type"), title.getString("key"), title.getString("title"),
                title.getString("cover"),
                List(items.length()) { j ->
                    val item = items.getJSONObject(j)
                    CachedItem(item.getString("ref"), item.getString("number"),
                        item.getString("name"), item.getLong("bytes"))
                }
            )
        }
    }.getOrDefault(emptyList())

    /** Rescans what is really on the device and rewrites the index. Call from the main thread. */
    @JvmStatic
    fun refresh(context: Context) {
        val app = context.applicationContext
        val manager = AnimeDownloads.manager(app)
        worker.execute {
            try {
                val titles = ArrayList<CachedTitle>()
                val anime = HashMap<String, MutableList<CachedItem>>()
                val records = HashMap<String, JSONObject>()
                manager.downloadIndex.getDownloads(
                    androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        val record = AnimeOfflineStore.info(app, download.request.id) ?: continue
                        val key = record.optInt("aniListId").toString()
                        records[key] = record
                        anime.getOrPut(key) { ArrayList() }.add(
                            CachedItem(download.request.id, record.optString("episodeNumber"),
                                record.optString("episodeTitle"), download.bytesDownloaded)
                        )
                    }
                }
                anime.forEach { (key, items) ->
                    val record = records.getValue(key)
                    val cover = coverFile(app, ANIME, key)
                    val url = record.optString("poster")
                    if (url.isNotBlank()) fetch(cover, url, emptyMap())
                    titles.add(CachedTitle(ANIME, key, record.optString("showTitle"),
                        if (cover.exists()) cover.path else "", items.sortedBy { order(it.number) }))
                }

                DownloadStorage.list(app, DownloadStorage.TYPE_MANGA)
                    .groupBy { it.title }
                    .forEach { (name, chapters) ->
                        val items = chapters.map { chapter ->
                            CachedItem(chapter.directory.path, chapter.chapter, "",
                                chapter.directory.listFiles()?.sumOf { it.length() } ?: 0L)
                        }.sortedBy { order(it.number) }
                        val cover = coverFile(app, MANGA, name)
                        // No saved cover (older download): use the first page instead.
                        val path = if (cover.exists()) cover.path
                        else File(items.first().ref, "page_0000.jpg").takeIf { it.exists() }?.path
                            ?: File(items.first().ref, "page_0001.jpg").path
                        titles.add(CachedTitle(MANGA, name, name, path, items))
                    }

                write(app, titles)
                version.value++
                titles.forEach {
                    Log.i(TAG, "${it.type}: ${it.title} | ${it.items.size} saved | " +
                        "${it.bytes / 1_048_576} MB | cover=${File(it.cover).exists()}")
                }
                Log.i(TAG, "Index saved: ${titles.size} titles")
            } catch (e: Exception) {
                Log.e(TAG, "Refresh failed", e)
            }
        }
    }

    private fun order(number: String): Double =
        Regex("\\d+(\\.\\d+)?").find(number)?.value?.toDoubleOrNull() ?: Double.MAX_VALUE

    private fun write(context: Context, titles: List<CachedTitle>) {
        val array = JSONArray()
        titles.sortedBy { it.title.lowercase() }.forEach { title ->
            val items = JSONArray()
            title.items.forEach {
                items.put(JSONObject().put("ref", it.ref).put("number", it.number)
                    .put("name", it.name).put("bytes", it.bytes))
            }
            array.put(JSONObject().put("type", title.type).put("key", title.key)
                .put("title", title.title).put("cover", title.cover).put("items", items))
        }
        File(context.filesDir, "download_index.json").writeText(array.toString())
    }
}
