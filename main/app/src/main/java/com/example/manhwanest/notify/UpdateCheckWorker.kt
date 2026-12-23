package com.example.manhwanest.notify

import android.content.Context
import android.util.Log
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

/**
 * Looks for new episodes (anime you are watching) and new chapters (manga you are reading).
 *
 * The first time it sees a title it only remembers where it was ("baseline"), so turning the
 * feature on never floods you with old news.
 */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext
        Log.i(TAG, "Worker started")
        // Open the isolated DB immediately so Database Inspector can confirm the feature is installed,
        // even when the user is logged out or the AniList request subsequently fails.
        try { AiringScheduleStore.all(app) } catch (e: Exception) { Log.e(TAG, "Airing DB open failed", e) }
        val token = app.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
        if (token.isNullOrBlank()) {
            Log.w(TAG, "Skipped: AniList OAuth token is missing")
            return@withContext Result.success()
        }
        val anime = NotifyPrefs.animeAlerts(app)
        val manga = NotifyPrefs.mangaAlerts(app)
        Log.i(TAG, "Preferences: animeAlerts=$anime mangaAlerts=$manga")
        if (!anime && !manga) {
            Log.w(TAG, "Skipped: both notification categories are disabled")
            return@withContext Result.success()
        }

        UpdateNotifier.ensureChannel(app)
        try {
            if (anime) checkAnime(app)
            if (manga && System.currentTimeMillis() - NotifyPrefs.lastMangaCheck(app) > MANGA_EVERY_MS) {
                Log.i(TAG, "Starting manga chapter check")
                ParserNetwork.initialize(app)
                checkManga(app)
                NotifyPrefs.markMangaChecked(app)
            }
            NotifyPrefs.markChecked(app)
            Log.i(TAG, "Worker completed successfully")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Worker failed during notification check", e)
            // Preserve the existing retry policy; diagnostic details are now visible in Logcat.
        }
        Result.success()
    }

    // ------------------------------------------------------------------ anime: AniList airing data

    private suspend fun checkAnime(app: Context) {
        Log.i(TAG, "Starting AniList airing schedule check")
        val now = System.currentTimeMillis()
        val last = app.getSharedPreferences("settings", Context.MODE_PRIVATE).getLong("airing_schedule_last_refreshed", 0L)
        if (now - last < AIRING_REFRESH_MS) {
            Log.i(TAG, "Using cached schedule; last refresh age=${(now-last)/1000}s")
            AiringNotificationDelivery.deliverDue(app)
            AiringAlarms.scheduleNext(app)
            return
        }
        val response = withTimeoutOrNull(30_000) { airingSchedule(app) }
        if (response == null) {
            Log.e(TAG, "AniList airing request returned no response (API error or 30s timeout)")
            return
        }
        val incoming = mutableListOf<AiringScheduleStore.Entry>()
        val data = response.optJSONObject("data") ?: run { Log.e(TAG, "AniList response has no data object: $response"); return }
        val collection = data.optJSONObject("MediaListCollection") ?: run { Log.e(TAG, "AniList response has no MediaListCollection: $response"); return }
        val lists = collection.optJSONArray("lists") ?: run { Log.e(TAG, "AniList response has no lists array: $response"); return }
        for (i in 0 until lists.length()) {
            val entries = lists.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until entries.length()) {
                val media = entries.optJSONObject(j)?.optJSONObject("media") ?: continue
                val next = media.optJSONObject("nextAiringEpisode") ?: continue
                val id = media.optInt("id", 0)
                val episode = next.optInt("episode", 0)
                val airingAt = next.optLong("airingAt", 0L)
                if (id <= 0 || episode <= 0 || airingAt <= 0L) continue
                val status = media.optString("status")
                if ((status == "FINISHED" || status == "CANCELLED") && airingAt <= now / 1000) continue
                val titleObj = media.optJSONObject("title")
                val title = titleObj?.optString("userPreferred")?.takeIf { !it.isNullOrBlank() }
                    ?: titleObj?.optString("english")?.takeIf { !it.isNullOrBlank() }
                    ?: titleObj?.optString("romaji")?.takeIf { !it.isNullOrBlank() }
                    ?: "Unknown"
                incoming += AiringScheduleStore.Entry(id, title, episode, airingAt)
            }
        }
        AiringScheduleStore.reconcile(app, incoming.distinctBy { it.mediaId })
        Log.i(TAG, "AniList schedule parsed: ${incoming.size} airing entries; DB rows=${AiringScheduleStore.all(app).size}")
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putLong("airing_schedule_last_refreshed", now).apply()
        AiringNotificationDelivery.deliverDue(app)
        AiringAlarms.scheduleNext(app)
        Log.i(TAG, "Airing schedule refresh and alarm scheduling finished")
    }

    private suspend fun airingSchedule(app: Context): JSONObject? =
        suspendCancellableCoroutine { cont ->
            AniListApi.fetchAiringSchedule(app, object : AniListApi.ApiCallback {
                override fun onSuccess(response: JSONObject) {
                    Log.i(TAG, "AniList airing GraphQL request succeeded")
                    if (cont.isActive) cont.resume(response)
                }
                override fun onError(error: String?) {
                    Log.e(TAG, "AniList airing GraphQL request failed: ${error ?: "unknown error"}")
                    if (cont.isActive) cont.resume(null)
                }
            })
        }

    // ------------------------------------------------------------------ manga: the default source

    private suspend fun checkManga(app: Context) {
        val entries = withTimeoutOrNull(30_000) { library(app, MediaParser.MANGA) } ?: return
        val sourceName = Settings.getDefaultSource(app)
        val seen = NotifyPrefs.chapterState(app)
        val next = HashMap<Int, Double>(seen)

        val targets = entries.filter { it.bucket == "CURRENT" }.sortedByDescending { it.updatedAt }.take(MAX_MANGA)
        for (e in targets) {
            val top = highestChapter(app, sourceName, e.manga.title) ?: continue
            val before = seen[e.id]
            if (before == null) {
                next[e.id] = top
            } else {
                if (top > before && top > e.manga.progress) {
                    UpdateNotifier.publish(
                        app,
                        InboxItem(
                            key = "MANGA-${e.id}-$top", mediaId = e.id, type = MediaParser.MANGA,
                            title = e.manga.title, cover = e.manga.imageUrl,
                            message = "Chapter ${show(top)} is out on $sourceName",
                            time = System.currentTimeMillis(), read = false
                        )
                    )
                }
                next[e.id] = maxOf(before, top)
            }
            delay(1500)                                   // be gentle with the sites
        }
        NotifyPrefs.saveChapterState(app, next)
    }

    // ------------------------------------------------------------------ plumbing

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

    private suspend fun highestChapter(app: Context, sourceName: String, title: String): Double? =
        withTimeoutOrNull(25_000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Double?> { cont ->
                    val source: Source = when (sourceName) {
                        "MangaPill" -> MangaPillSource()
                        "MangaKatana" -> MangaKatanaSource()
                        else -> KotlinMangaSourceAdapter(app, sourceName)
                    }
                    source.getChapters(title, object : Source.ChapterCallback {
                        override fun onSuccess(chapters: MutableList<Chapter>) {
                            val best = chapters.mapNotNull { numberOf(it.number) }.maxOrNull()
                            if (cont.isActive) cont.resume(best)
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

    private companion object {
        const val TAG = "MN-AiringDebug"
        const val MANGA_EVERY_MS = 6L * 60 * 60 * 1000
        const val AIRING_REFRESH_MS = 6L * 60 * 60 * 1000
        const val MAX_MANGA = 10
    }
}
