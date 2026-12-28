package com.example.manhwanest.ui.sources

import com.example.manhwanest.scrapers.AutoSearchMedia
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.manhwanest.download.DownloadStorage
import com.example.manhwanest.scrapers.BaseParser
import com.example.manhwanest.scrapers.ScraperBridge
import com.example.manhwanest.scrapers.ScraperCallback
import com.example.manhwanest.scrapers.ShowResponse
import com.example.manhwanest.scrapers.anime.AnimeSources
import com.example.manhwanest.scrapers.manga.MangaSources
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.sources.MangaKatanaSource
import com.example.manhwanest.sources.MangaPillSource
import com.example.manhwanest.sources.Source
import com.example.manhwanest.ui.sheets.SheetIndicator
import com.example.manhwanest.ui.sheets.SheetOption
import com.example.manhwanest.ui.sheets.SheetOptionState
import com.example.manhwanest.ui.sheets.SheetPick
import com.example.manhwanest.ui.sheets.Sheets

/**
 * The source picker with live results: every source is asked (in parallel) whether it has the
 * title, and each row updates when its answer arrives (green = found, amber = no match,
 * red = failed). Answers are remembered for ten minutes, so reopening the picker is instant.
 */
object SourceHealth {

    private enum class State { OK, NONE, ERROR }

    private class Result(val state: State, val detail: String)

    private class Stamped(val result: Result, val time: Long)

    private const val CACHE_MS = 10 * 60 * 1000L
    private const val TIMEOUT_MS = 20_000L   // matching may try several titles
    private val cache = HashMap<String, Stamped>()         // main thread only
    private val main = Handler(Looper.getMainLooper())

    /**
     * @param query the title the sources are searched with (blank = plain picker, no checks)
     */
    @JvmStatic
    @JvmOverloads
    fun pick(
        activity: Activity, title: String, names: Array<String>, selected: String?,
        anime: Boolean, query: String?, onPick: SheetPick, media: AutoSearchMedia? = null
    ) {
        val q = query?.trim().orEmpty()
        val selectedIndex = names.indexOf(selected)
        if (q.isEmpty()) {
            Sheets.pick(activity, title, Sheets.labels(names), selectedIndex, onPick)
            return
        }
        val options = names.map { optionFor(it, cached(anime, it, q)) }
        val live = Sheets.pickLive(activity, title, options, selectedIndex, onPick)
        names.forEachIndexed { i, name ->
            if (cached(anime, name, q) != null) return@forEachIndexed
            check(activity, anime, name, q, media) { result -> live.set(i, optionFor(name, result)) }
        }
    }

    // ---------------------------------------------------------------- rows

    private fun optionFor(name: String, result: Result?): SheetOption = when {
        result == null ->
            SheetOption(name, "Checking\u2026", SheetOptionState.NORMAL, null, SheetIndicator.CHECKING)
        result.state == State.OK ->
            SheetOption(name, result.detail, SheetOptionState.NORMAL, null, SheetIndicator.OK)
        result.state == State.NONE ->
            SheetOption(name, result.detail, SheetOptionState.DIM, null, SheetIndicator.WARN)
        else ->
            SheetOption(name, result.detail, SheetOptionState.DIM, null, SheetIndicator.ERROR)
    }

    private fun key(anime: Boolean, name: String, query: String) = "$anime|$name|${query.lowercase()}"

    private fun cached(anime: Boolean, name: String, query: String): Result? {
        val hit = cache[key(anime, name, query)] ?: return null
        return if (System.currentTimeMillis() - hit.time < CACHE_MS) hit.result else null
    }

    // ---------------------------------------------------------------- the checks

    private fun check(
        context: Context, anime: Boolean, name: String, query: String,
        media: AutoSearchMedia?, done: (Result) -> Unit
    ) {
        var finished = false
        val finish: (Result) -> Unit = { r ->
            if (!finished) {
                finished = true
                // a failure may be temporary: only real answers are remembered
                if (r.state != State.ERROR) cache[key(anime, name, query)] = Stamped(r, System.currentTimeMillis())
                done(r)
            }
        }
        main.postDelayed({ finish(Result(State.ERROR, "Timed out")) }, TIMEOUT_MS)

        try {
            when {
                anime && name == "Downloads" -> finish(Result(State.OK, "On this device"))
                !anime && name == "Downloads" -> {
                    val n = DownloadStorage.chaptersForTitle(context, query).size
                    finish(if (n > 0) Result(State.OK, "$n downloaded") else Result(State.NONE, "Nothing downloaded"))
                }
                !anime && name == "MangaPill" -> legacy(MangaPillSource(), finish, query)
                !anime && name == "MangaKatana" -> legacy(MangaKatanaSource(), finish, query)
                else -> {
                    val parser: BaseParser? = if (anime) {
                        AnimeSources().sources.firstOrNull { it.displayName == name }?.parser
                    } else {
                        MangaSources().sources.firstOrNull { it.displayName == name }?.parser
                    }
                    if (parser == null) {
                        finish(Result(State.ERROR, "Unavailable"))
                    } else if (anime && media != null) {
                        // Ask exactly what loading the source would ask.
                        ScraperBridge.findMatch(context, parser, media, object : ScraperCallback<ShowResponse?> {
                            override fun onSuccess(value: ShowResponse?) {
                                val problem = parser.showUserText
                                finish(
                                    when {
                                        value != null -> Result(State.OK, "Found \u00B7 ${value.name.take(34)}")
                                        // Parsers report a blocked or broken site as text, not an exception.
                                        problem.contains("failed", ignoreCase = true) -> failure(problem)
                                        else -> Result(State.NONE, "No match")
                                    }
                                )
                            }

                            override fun onError(error: Throwable) {
                                finish(failure(error.message))
                            }
                        })
                    } else {
                        ScraperBridge.search(parser, query, object : ScraperCallback<List<ShowResponse>> {
                            override fun onSuccess(value: List<ShowResponse>) {
                                if (value.isEmpty()) {
                                    finish(Result(State.NONE, "No match"))
                                } else {
                                    finish(Result(State.OK, "Found \u00B7 ${bestMatch(value, query).take(34)}"))
                                }
                            }

                            override fun onError(error: Throwable) {
                                finish(failure(error.message))
                            }
                        })
                    }
                }
            }
        } catch (e: Exception) {
            finish(failure(e.message))
        }
    }

    /** The older Java sources: asking for the chapter list is their way of searching. */
    private fun legacy(source: Source, finish: (Result) -> Unit, query: String) {
        source.getChapters(query, object : Source.ChapterCallback {
            override fun onSuccess(chapters: MutableList<Chapter>) {
                finish(
                    if (chapters.isEmpty()) Result(State.NONE, "No chapters")
                    else Result(State.OK, "${chapters.size} chapters")
                )
            }

            override fun onError(error: String?) {
                finish(failure(error))
            }
        })
    }

    // ---------------------------------------------------------------- helpers

    private fun bestMatch(results: List<ShowResponse>, query: String): String {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val q = norm(query)
        val exact = results.firstOrNull { norm(it.name) == q }
        val near = results.firstOrNull { norm(it.name).contains(q) || q.contains(norm(it.name)) }
        return (exact ?: near ?: results.first()).name
    }

    /** "nothing found" style errors are an honest NONE; everything else is a failure. */
    private fun failure(message: String?): Result {
        val m = message.orEmpty().lowercase()
        return when {
            m.contains("no manga") || m.contains("no chapters") || m.contains("not found") ||
                m.contains("no results") || m.startsWith("no ") -> Result(State.NONE, "No match")
            m.contains("timeout") || m.contains("timed out") -> Result(State.ERROR, "Timed out")
            m.contains("unable to resolve") || m.contains("unknownhost") || m.contains("noconnection") ||
                m.contains("failed to connect") -> Result(State.ERROR, "Can't connect")
            m.isBlank() -> Result(State.ERROR, "Failed")
            else -> Result(State.ERROR, message.orEmpty().take(38))
        }
    }
}
