package com.example.manhwanest.notify

import android.content.Context
import android.util.Log
import com.example.manhwanest.MediaParser
import com.example.manhwanest.scrapers.AutoSearchMedia
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.scrapers.manga.MangaSources
import com.example.manhwanest.sources.Chapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** New-chapter alerts: every title keeps its own source and series link. */
object MangaAlerts {
    private const val TAG = "MangaAlerts"
    private const val HINTS = "manga_reading"
    private const val BUDGET_MS = 8L * 60 * 1000
    private const val MAX_FAILS = 3
    private val VERIFIED = listOf("MangaK", "WeebCentral", "MangaRead")

    private class Title(
        val id: Int, val name: String, val cover: String, val progress: Int,
        val titles: List<String>
    )

    private class Match(val source: String, val link: String, val chapters: List<Chapter>)

    /** Called by the detail screen when a source returned chapters. */
    @JvmStatic
    fun remember(context: Context, mediaId: Int, source: String, searchTitle: String) {
        if (mediaId <= 0 || source == "Downloads" || searchTitle.isBlank()) return
        context.getSharedPreferences(HINTS, Context.MODE_PRIVATE).edit()
            .putString(mediaId.toString(), "$source\n$searchTitle").apply()
    }

    private fun hint(context: Context, id: Int): Pair<String, String>? =
        context.getSharedPreferences(HINTS, Context.MODE_PRIVATE).getString(id.toString(), null)
            ?.split('\n', limit = 2)?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    suspend fun refresh(app: Context, token: String) {
        ParserNetwork.initialize(app)
        val list = fetchList(token)
        val store = AiringStore.get(app)
        if (list.isNotEmpty()) store.prune("manga", list.map { it.id })
        val subs = store.manga()

        fun bound(t: Title): Boolean {
            val sub = subs[t.id] ?: return false
            val wanted = hint(app, t.id)?.first?.takeIf { it in VERIFIED } ?: sub.source
            return sub.source == wanted && sub.link.isNotBlank() &&
                sub.known.isNotEmpty() && sub.fails < MAX_FAILS
        }

        // least recently checked first, so the end of a long list is never starved
        // finished series stay in: side stories can push past AniList's chapter count
        val due = list.sortedBy { subs[it.id]?.lastChecked ?: 0L }
        val (ready, unmatched) = due.partition { bound(it) }

        withTimeoutOrNull(BUDGET_MS) {
            coroutineScope {
                val jobs = ready.groupBy { subs.getValue(it.id).source }.map { (_, group) ->
                    async(Dispatchers.IO) {
                        for (t in group) {
                            check(app, t, subs[t.id])
                            delay((1200L..2500L).random())
                        }
                    }
                }.toMutableList()
                jobs += async(Dispatchers.IO) {
                    for (t in unmatched) {
                        check(app, t, subs[t.id])
                        delay((1500L..3000L).random())
                    }
                }
                jobs.awaitAll()
            }
        }
    }

    private suspend fun check(app: Context, t: Title, old: MangaSub?) {
        val store = AiringStore.get(app)
        val now = System.currentTimeMillis()
        val hint = hint(app, t.id)
        val reuse = old != null && old.fails < MAX_FAILS && old.known.isNotEmpty() &&
            (hint == null || hint.first !in VERIFIED || hint.first == old.source) &&
            old.link.isNotBlank()

        val match = if (reuse) {
            val chapters = load(app, old!!.source, old.link, old.searchTitle.ifBlank { t.name })
            if (chapters.isNullOrEmpty()) null else Match(old.source, old.link, chapters)
        } else {
            find(app, t, hint)
        }

        if (match == null) {
            Log.w(TAG, "${t.name}: no chapters (${old?.source?.ifBlank { "no source" } ?: "no source"})")
            val base = old ?: MangaSub(t.id)
            store.put(base.copy(lastChecked = now, fails = base.fails + 1, name = t.name, cover = t.cover))
            return
        }

        val numbers = match.chapters.mapNotNull { number(it.number) }
        val latest = numbers.maxOrNull() ?: return
        val seeded = old != null && (old.known.isNotEmpty() || old.highest > 0)
        val known = if (old?.source == match.source) old.known else emptySet()
        var pending = old?.pending ?: 0.0
        if (seeded) {
            val baseline = maxOf(t.progress.toDouble(), old!!.highest)
            val newest = match.chapters.filter { it.id !in known }
                .mapNotNull { number(it.number) }.filter { it > baseline }.maxOrNull()
            if (newest != null) pending = maxOf(pending, newest)
        }
        Log.i(TAG, "${t.name}: ${match.source}, latest $latest, pending $pending")
        store.put(MangaSub(
            mediaId = t.id, source = match.source,
            known = known + match.chapters.map { it.id },
            highest = maxOf(latest, old?.highest ?: 0.0, t.progress.toDouble()),
            link = match.link,
            searchTitle = hint?.second ?: old?.searchTitle?.ifBlank { t.name } ?: t.name,
            lastChecked = now, pending = pending, fails = 0, name = t.name, cover = t.cover
        ))
        // post at once, so a long run that gets cut off does not hold alerts back
        notifyPending(app)
    }

    /**
     * Only sources whose search results carry a name we can compare. A wrong series gives
     * wrong alerts, so there is no "closest result" guess: exact title or synonym, or nothing.
     */
    private suspend fun find(app: Context, t: Title, hint: Pair<String, String>?): Match? {
        val order = (listOfNotNull(hint?.first) + VERIFIED).distinct().filter { it in VERIFIED }
        val wanted = t.titles.map { plain(it) }.filter { it.isNotEmpty() }.toSet()
        for (name in order) {
            try {
                val link = withTimeoutOrNull(25_000) {
                    val parser = parser(name) ?: return@withTimeoutOrNull null
                    var found: String? = null
                    for (title in t.titles.take(3)) {
                        found = parser.search(title).firstOrNull { r ->
                            (r.otherNames + r.name).any { plain(it) in wanted }
                        }?.link
                        if (found != null) break
                    }
                    found
                } ?: continue
                val chapters = load(app, name, link, t.name)
                if (!chapters.isNullOrEmpty()) return Match(name, link, chapters)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${t.name}: $name failed: ${e.message}")
            }
        }
        return null
    }

    private fun parser(name: String) =
        MangaSources().sources.firstOrNull { it.displayName == name }?.parser

    private suspend fun load(app: Context, source: String, link: String, title: String): List<Chapter>? =
        try {
            withTimeoutOrNull(25_000) {
                parser(source)?.loadChapters(link, null)?.map { Chapter(it.link, it.number) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$title: $source failed: ${e.message}")
            null
        }

    /** Posts whatever is waiting; a title stays pending until Android accepts it. */
    @Synchronized
    fun notifyPending(app: Context) {
        val store = AiringStore.get(app)
        store.manga().values.filter { it.pending > 0 }.forEach {
            val shown = if (it.pending % 1.0 == 0.0) it.pending.toInt().toString() else it.pending.toString()
            val delivered = UpdateNotifier.publish(app, InboxItem(
                key = "MANGA-${it.mediaId}-${it.pending}", mediaId = it.mediaId,
                type = MediaParser.MANGA, title = it.name, cover = it.cover,
                message = "Chapter $shown has released!",
                time = System.currentTimeMillis(), read = false
            ))
            if (delivered) store.put(it.copy(pending = 0.0))
        }
    }

    private fun fetchList(token: String): List<Title> {
        val userId = Subscription.graphql(token, "query { Viewer { id } }", JSONObject())
            .getJSONObject("Viewer").getInt("id")
        val lists = Subscription.graphql(token,
            "query (\$userId: Int) { MediaListCollection(userId: \$userId, type: MANGA, " +
                "status_in: [CURRENT, REPEATING, PLANNING]) { lists { entries { progress media { " +
                "id synonyms title { userPreferred english romaji } " +
                "coverImage { large } } } } } }",
            JSONObject().put("userId", userId)
        ).getJSONObject("MediaListCollection").getJSONArray("lists")
        val out = LinkedHashMap<Int, Title>()
        for (i in 0 until lists.length()) {
            val entries = lists.getJSONObject(i).getJSONArray("entries")
            for (j in 0 until entries.length()) {
                val entry = entries.getJSONObject(j)
                val media = entry.getJSONObject("media")
                val names = media.getJSONObject("title")
                val titles = ArrayList<String>()
                for (key in listOf("userPreferred", "english", "romaji")) {
                    if (!names.isNull(key)) titles.add(names.getString(key))
                }
                media.optJSONArray("synonyms")?.let { s ->
                    for (k in 0 until s.length()) titles.add(s.getString(k))
                }
                if (titles.isEmpty()) continue
                val id = media.getInt("id")
                out[id] = Title(
                    id, titles.first(),
                    media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                    entry.optInt("progress"), titles.distinct()
                )
            }
        }
        return out.values.toList()
    }

    private val labelled = Regex("(?:chapter|ch\\.?|episode)\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
    private val digits = Regex("\\d+(?:\\.\\d+)?")

    /** "Season 2 Chapter 5" is 5, not 2. */
    private fun number(text: String?): Double? {
        val value = text.orEmpty()
        return (labelled.findAll(value).lastOrNull()?.groupValues?.get(1)
            ?: digits.findAll(value).lastOrNull()?.value)?.toDoubleOrNull()
    }

    private fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}
