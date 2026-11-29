package com.example.manhwanest.ui.search

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import com.example.manhwanest.AniListApi
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.GenreRepo
import com.example.manhwanest.Manga
import com.example.manhwanest.MediaParser
import com.example.manhwanest.ui.sheets.ComposeSheet
import com.example.manhwanest.ui.sheets.SheetPick
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.MangaNestTheme
import org.json.JSONObject
import java.util.Locale

/** Sort choices. "Automatic" = best match while typing, popularity while only browsing. */
internal val SortLabels = listOf("Automatic", "Popularity", "Trending", "Highest score", "Newest", "Title A-Z")
private val SortValues = listOf(null, "POPULARITY_DESC", "TRENDING_DESC", "SCORE_DESC", "START_DATE_DESC", "TITLE_ROMAJI")

internal val MangaFormats = listOf("MANGA" to "Manga", "NOVEL" to "Light novel", "ONE_SHOT" to "One shot")
internal val AnimeFormats = listOf(
    "TV" to "TV", "TV_SHORT" to "TV short", "MOVIE" to "Movie", "SPECIAL" to "Special",
    "OVA" to "OVA", "ONA" to "ONA", "MUSIC" to "Music"
)
internal val Statuses = listOf(
    "RELEASING" to "Releasing", "FINISHED" to "Finished", "NOT_YET_RELEASED" to "Not yet released",
    "HIATUS" to "Hiatus", "CANCELLED" to "Cancelled"
)

/** "2024%" -> "2024", "201%" -> "2010s": the label of a year filter. */
internal fun periodLabel(pattern: String): String {
    val digits = pattern.removeSuffix("%")
    return if (digits.length == 3) digits + "0s" else digits
}

/** State, searching and paging of the Search screen (the Compose UI is in SearchUi.kt). */
class SearchHost(private val activity: Activity, startType: String?) {

    internal val query = mutableStateOf("")
    internal val type = mutableStateOf<String?>(
        startType?.takeIf { it == MediaParser.MANGA || it == MediaParser.ANIME }
    )
    internal val sortIndex = mutableStateOf(0)
    internal val format = mutableStateOf<String?>(null)
    internal val period = mutableStateOf<String?>(null)
    internal val genre = mutableStateOf<String?>(null)
    internal val status = mutableStateOf<String?>(null)
    internal val genres = mutableStateOf<List<String>>(emptyList())

    internal val adultAvailable = mutableStateOf(false)
    internal val includeAdult = mutableStateOf(false)
    internal val grid = mutableStateOf(prefs().getBoolean("search_grid", true))

    internal val results = mutableStateOf<List<Manga>>(emptyList())
    internal val loading = mutableStateOf(false)
    internal val failed = mutableStateOf(false)
    internal val hasNext = mutableStateOf(false)
    internal val searched = mutableStateOf(false)
    internal val recents = mutableStateOf(loadRecents())

    internal val gridState = LazyGridState()
    internal val listState = LazyListState()
    val view = ComposeView(activity)

    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var generation = 0
    private var page = 0
    private var busy = false
    private var lastHadResults = false

    init {
        view.setContent { MangaNestTheme { SearchScreen(this@SearchHost) } }
        configureAdult()
        GenreRepo.get(activity, GenreRepo.Listener { list -> genres.value = list })
    }

    // ---------------------------------------------------------------- what is active

    internal fun activeFilterCount(): Int =
        listOf(format.value != null, status.value != null, period.value != null, genre.value != null).count { it }

    internal fun filtersActive(): Boolean = activeFilterCount() > 0

    private fun shouldSearch(): Boolean = query.value.trim().length >= 2 || filtersActive()

    // ---------------------------------------------------------------- input

    /** Typing: wait a moment, then search; clearing the box returns to the recent-searches page. */
    internal fun onQueryChanged(text: String) {
        query.value = text
        pending?.let { handler.removeCallbacks(it) }
        if (!shouldSearch()) {
            reset()
            return
        }
        if (text.trim().length < 2 && !filtersActive()) return
        val r = Runnable { start() }
        pending = r
        handler.postDelayed(r, 400)
    }

    internal fun submit() {
        pending?.let { handler.removeCallbacks(it) }
        val q = query.value.trim()
        if (q.isNotEmpty()) addRecent(q)
        if (shouldSearch()) start()
    }

    internal fun useRecent(text: String) {
        query.value = text
        pending?.let { handler.removeCallbacks(it) }
        start()
    }

    internal fun filtersChanged() {
        pending?.let { handler.removeCallbacks(it) }
        if (shouldSearch()) start() else reset()
    }

    internal fun applyFilters(f: String?, s: String?, p: String?, g: String?) {
        format.value = f
        status.value = s
        period.value = p
        genre.value = g
        filtersChanged()
    }

    internal fun clearFilters() = applyFilters(null, null, null, null)

    private fun reset() {
        generation++
        busy = false
        searched.value = false
        results.value = emptyList()
        loading.value = false
        failed.value = false
        hasNext.value = false
        recents.value = loadRecents()
    }

    // ---------------------------------------------------------------- searching

    private fun start() {
        generation++
        page = 0
        busy = false
        lastHadResults = false
        searched.value = true
        results.value = emptyList()
        failed.value = false
        hasNext.value = true
        loadMore()
    }

    internal fun retry() = start()

    internal fun loadMore() {
        if (busy || !hasNext.value || !shouldSearch()) return
        busy = true
        loading.value = true
        page++
        val gen = generation
        val q = query.value.trim()
        val currentType = type.value
        val mixed = currentType == null
        val sort = SortValues[sortIndex.value] ?: if (q.length >= 2) "SEARCH_MATCH" else "POPULARITY_DESC"

        AniListApi.fetchSearchFiltered(
            activity, currentType, if (q.length >= 2) q else null, page, PAGE_SIZE,
            adultAvailable.value && includeAdult.value, sort,
            format.value, period.value, genre.value, status.value,
            object : AniListApi.ApiCallback {
                override fun onSuccess(response: JSONObject) {
                    if (gen != generation) return          // a newer search started meanwhile
                    busy = false
                    loading.value = false
                    val parsed = MediaParser.parsePage(response, currentType ?: MediaParser.MANGA)
                    if (mixed) parsed.forEach { it.setSubtitle(labelWithScore(it)) }
                    results.value = results.value + parsed
                    hasNext.value = hasNextPage(response)
                    if (results.value.isNotEmpty()) lastHadResults = true
                }

                override fun onError(error: String?) {
                    if (gen != generation) return
                    busy = false
                    page--
                    loading.value = false
                    if (results.value.isEmpty()) failed.value = true
                }
            }
        )
    }

    private fun labelWithScore(m: Manga): String {
        var label = m.typeLabel
        if (m.score > 0) label += String.format(Locale.US, " \u00B7 \u2605 %.1f", m.score / 10f)
        return label
    }

    private fun hasNextPage(response: JSONObject): Boolean = try {
        response.getJSONObject("data").getJSONObject("Page").getJSONObject("pageInfo")
            .optBoolean("hasNextPage", false)
    } catch (e: Exception) {
        false
    }

    // ---------------------------------------------------------------- controls

    internal fun openFilters() {
        ComposeSheet.show(activity) { close -> FiltersContent(this, close) }
    }

    internal fun pickSort() = Sheets.pick(
        activity, "Sort by", Sheets.labels(SortLabels), sortIndex.value,
        SheetPick { which -> sortIndex.value = which; filtersChanged() }
    )

    internal fun setType(newType: String?) {
        if (type.value == newType) return
        type.value = newType
        format.value = null        // formats differ between manga and anime
        filtersChanged()
    }

    internal fun toggleAdult() {
        includeAdult.value = !includeAdult.value
        prefs().edit().putBoolean("include_adult_search", includeAdult.value).apply()
        filtersChanged()
    }

    internal fun toggleGrid() {
        grid.value = !grid.value
        prefs().edit().putBoolean("search_grid", grid.value).apply()
    }

    // ---------------------------------------------------------------- adult preference (AniList account)

    private fun configureAdult() {
        val token = activity.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
        if (token.isNullOrEmpty()) return
        AniListApi.fetchAdultContentPreference(activity, object : AniListApi.ApiCallback {
            override fun onSuccess(response: JSONObject) {
                val enabled = try {
                    response.getJSONObject("data").getJSONObject("Viewer").getJSONObject("options")
                        .optBoolean("displayAdultContent", false)
                } catch (e: Exception) {
                    false
                }
                adultAvailable.value = enabled
                if (enabled) includeAdult.value = prefs().getBoolean("include_adult_search", false)
            }

            override fun onError(error: String?) {
                adultAvailable.value = false
            }
        })
    }

    // ---------------------------------------------------------------- recents

    private fun prefs() = activity.getSharedPreferences("search_prefs", Context.MODE_PRIVATE)

    private fun loadRecents(): List<String> =
        prefs().getString("recents", "").orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    private fun addRecent(q: String) {
        val list = loadRecents().filterNot { it.equals(q, ignoreCase = true) }.toMutableList()
        list.add(0, q)
        while (list.size > MAX_RECENTS) list.removeAt(list.size - 1)
        prefs().edit().putString("recents", list.joinToString("\n")).apply()
        recents.value = list
    }

    internal fun removeRecent(q: String) {
        val list = loadRecents().filterNot { it == q }
        prefs().edit().putString("recents", list.joinToString("\n")).apply()
        recents.value = list
    }

    internal fun clearRecents() {
        prefs().edit().remove("recents").apply()
        recents.value = emptyList()
    }

    fun rememberQuery() {
        val q = query.value.trim()
        if (lastHadResults && q.length >= 3) addRecent(q)
    }

    // ---------------------------------------------------------------- navigation

    internal fun open(manga: Manga) {
        activity.startActivity(
            Intent(activity, DetailActivity::class.java)
                .putExtra("id", manga.id)
                .putExtra("type", manga.type)
        )
    }

    internal fun back() = activity.finish()

    private companion object {
        const val PAGE_SIZE = 21
        const val MAX_RECENTS = 8
    }
}
