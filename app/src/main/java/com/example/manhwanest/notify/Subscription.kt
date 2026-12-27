package com.example.manhwanest.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.manhwanest.AniListApi
import com.example.manhwanest.KotlinMangaSourceAdapter
import com.example.manhwanest.MediaParser
import com.example.manhwanest.Settings
import com.example.manhwanest.data.LibraryEntry
import com.example.manhwanest.data.LibraryParser
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.sources.MangaKatanaSource
import com.example.manhwanest.sources.MangaPillSource
import com.example.manhwanest.sources.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Refresh, notify what is due, then arm the next alarms. */
object Subscription {
    private const val FLOOR_MS = 3L * 60 * 60 * 1000
    private val performing = Mutex()
    private val notifying = Mutex()

    suspend fun perform(app: Context, force: Boolean) = performing.withLock {
        val token = app.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
        if (token.isNullOrBlank()) return@withLock
        UpdateNotifier.ensureChannel(app)
        // Before refreshing, so an episode that just aired is not overwritten by the next one.
        notifyDue(app)
        val prefs = app.getSharedPreferences("airing", Context.MODE_PRIVATE)
        fun stale(key: String) = force || System.currentTimeMillis() - prefs.getLong(key, 0) >= FLOOR_MS - 5 * 60_000
        fun mark(key: String) = prefs.edit().putLong(key, System.currentTimeMillis()).apply()

        if (NotifyPrefs.animeAlerts(app) && stale("anime")) {
            attempt { refreshAiring(app, token); mark("anime") }
        }
        if (NotifyPrefs.mangaAlerts(app) && stale("manga")) {
            attempt { ParserNetwork.initialize(app); refreshManga(app); mark("manga") }
        }
        notifyDue(app)
        armUpcoming(app)
        NotifyPrefs.markChecked(app)
    }

    private inline fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("Airing", "Refresh failed, will retry next cycle", e)
        }
    }

    suspend fun notifyDue(app: Context) = notifying.withLock {
        if (!NotifyPrefs.animeAlerts(app)) return@withLock
        val store = AiringStore.get(app)
        val now = System.currentTimeMillis() / 1000
        store.airing()
            .filter { it.airingAt <= now && it.scheduledAt > 0 && it.notifiedAt < it.airingAt }
            .sortedBy { it.airingAt }
            .forEach {
                UpdateNotifier.publish(app, InboxItem(
                    key = "ANIME-${it.mediaId}-${it.episode}", mediaId = it.mediaId,
                    type = MediaParser.ANIME, title = it.title, cover = it.cover,
                    message = "Episode ${it.episode} has released!",
                    time = System.currentTimeMillis(), read = false
                ))
                store.put(it.copy(notifiedAt = it.airingAt))
            }
    }

    /** Alarm for the earliest upcoming episode, delayed work for the rest. */
    fun armUpcoming(app: Context) {
        val store = AiringStore.get(app)
        val now = System.currentTimeMillis() / 1000
        store.airing().filter { it.airingAt > now }.sortedBy { it.airingAt }.forEachIndexed { i, show ->
            if (i == 0) AiringAlarms.schedule(app, show.mediaId, show.airingAt)
            UpdateScheduler.enqueueAt(app, show.mediaId, show.airingAt)
            store.put(show.copy(scheduledAt = show.airingAt))
        }
    }

    // ------------------------------------------------------------------ anime

    private fun graphql(token: String, query: String, variables: JSONObject): JSONObject {
        val connection = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")
            val body = JSONObject().put("query", query).put("variables", variables).toString()
            connection.outputStream.use { it.write(body.toByteArray()) }
            check(connection.responseCode == 200) { "AniList HTTP ${connection.responseCode}" }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .getJSONObject("data")
        } finally {
            connection.disconnect()
        }
    }

    private fun refreshAiring(app: Context, token: String) {
        val userId = graphql(token, "query { Viewer { id } }", JSONObject())
            .getJSONObject("Viewer").getInt("id")
        val lists = graphql(token,
            "query (\$userId: Int) { MediaListCollection(userId: \$userId, type: ANIME, " +
                "status_in: [CURRENT, REPEATING, PLANNING]) { lists { entries { media { id " +
                "title { userPreferred } coverImage { large } " +
                "nextAiringEpisode { episode airingAt } } } } } }",
            JSONObject().put("userId", userId)
        ).getJSONObject("MediaListCollection").getJSONArray("lists")

        val store = AiringStore.get(app)
        val before = store.airing().associateBy { it.mediaId }
        val keep = HashSet<Int>()
        for (i in 0 until lists.length()) {
            val entries = lists.getJSONObject(i).getJSONArray("entries")
            for (j in 0 until entries.length()) {
                val media = entries.getJSONObject(j).getJSONObject("media")
                val next = media.optJSONObject("nextAiringEpisode") ?: continue
                val id = media.getInt("id")
                val at = next.getLong("airingAt")
                keep.add(id)
                val old = before[id]
                if (old != null && old.airingAt == at) continue
                store.put(Airing(
                    id, media.getJSONObject("title").optString("userPreferred"),
                    media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                    next.getInt("episode"), at
                ))
            }
        }
        store.prune("airing", keep)
    }

    // ------------------------------------------------------------------ manga

    private suspend fun refreshManga(app: Context) {
        val entries = withTimeoutOrNull(30_000) { library(app, MediaParser.MANGA) } ?: error("No list")
        val tracked = entries.filter { it.bucket == "CURRENT" || it.bucket == "PLANNING" }
            .sortedByDescending { it.updatedAt }
        val sourceName = Settings.getDefaultSource(app)
        val store = AiringStore.get(app)
        val subs = store.manga()
        if (tracked.isNotEmpty()) store.prune("manga", tracked.map { it.id })
        val started = System.currentTimeMillis()

        for (e in tracked) {
            // A background job gets about ten minutes; the rest is picked up next cycle.
            if (System.currentTimeMillis() - started > 8 * 60_000) break
            val chapters = chapters(app, sourceName, e.manga.title) ?: continue
            val numbers = chapters.mapNotNull { numberOf(it.number) }
            val latest = numbers.maxOrNull() ?: continue
            val sub = subs[e.id]?.takeIf { it.source == sourceName }
            val links = chapters.map { it.id }.toSet()

            if (sub != null) {
                val baseline = maxOf(e.manga.progress.toDouble(), sub.highest)
                val newest = chapters.filter { it.id !in sub.known }
                    .mapNotNull { numberOf(it.number) }.filter { it > baseline }.maxOrNull()
                if (newest != null) {
                    UpdateNotifier.publish(app, InboxItem(
                        key = "MANGA-${e.id}-$newest", mediaId = e.id, type = MediaParser.MANGA,
                        title = e.manga.title, cover = e.manga.imageUrl,
                        message = "Chapter ${show(newest)} has released!",
                        time = System.currentTimeMillis(), read = false
                    ))
                }
            }
            store.put(MangaSub(e.id, sourceName, sub?.known.orEmpty() + links,
                maxOf(latest, sub?.highest ?: 0.0)))
            delay((1200L..2500L).random())
        }
    }

    private suspend fun library(app: Context, type: String): List<LibraryEntry>? =
        suspendCancellableCoroutine { cont ->
            AniListApi.fetchFullLibrary(app, type, object : AniListApi.ApiCallback {
                override fun onSuccess(response: JSONObject) {
                    if (cont.isActive) cont.resume(LibraryParser.parse(response, type))
                }

                override fun onError(error: String?) {
                    if (cont.isActive) cont.resume(null)
                }
            })
        }

    private suspend fun chapters(app: Context, sourceName: String, title: String): List<Chapter>? =
        withTimeoutOrNull(25_000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<List<Chapter>?> { cont ->
                    val source: Source = when (sourceName) {
                        "MangaPill" -> MangaPillSource()
                        "MangaKatana" -> MangaKatanaSource()
                        else -> KotlinMangaSourceAdapter(app, sourceName)
                    }
                    source.getChapters(title, object : Source.ChapterCallback {
                        override fun onSuccess(chapters: MutableList<Chapter>) {
                            if (cont.isActive) cont.resume(chapters)
                        }

                        override fun onError(error: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }
            }
        }

    private fun numberOf(text: String?): Double? =
        Regex("[0-9]+(\\.[0-9]+)?").find(text.orEmpty())?.value?.toDoubleOrNull()

    private fun show(n: Double): String = if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()
}
