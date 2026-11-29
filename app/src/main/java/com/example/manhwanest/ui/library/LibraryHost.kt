package com.example.manhwanest.ui.library

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import com.example.manhwanest.AniListApi
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.DownloadLibraryActivity
import com.example.manhwanest.LoginActivity
import com.example.manhwanest.MediaParser
import com.example.manhwanest.SearchActivity
import com.example.manhwanest.data.Freshness
import com.example.manhwanest.data.LibraryEntry
import com.example.manhwanest.data.LibraryParser
import com.example.manhwanest.ui.editor.ListEntryEditor
import com.example.manhwanest.ui.sheets.SheetPick
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.MangaNestTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/** State, loading and actions of the Library tab (the Compose UI lives in LibraryUi.kt). */
class LibraryHost(private val activity: Activity) {

    internal val loggedIn = mutableStateOf(false)
    internal val loading = mutableStateOf(true)
    internal val entries = mutableStateOf<List<LibraryEntry>>(emptyList())
    internal val failedTypes = mutableStateOf<Set<String>>(emptySet())

    internal val typeFilter = mutableIntStateOf(0)          // 0 all, 1 manga, 2 anime
    internal val status = mutableStateOf("CURRENT")         // CURRENT, PLANNING, COMPLETED, PAUSED, DROPPED, ALL
    internal val query = mutableStateOf("")
    internal val sort = mutableIntStateOf(0)
    internal val grid = mutableStateOf(prefs().getBoolean(KEY_GRID, false))

    internal val listState = LazyListState()
    internal val gridState = LazyGridState()

    val view = ComposeView(activity)

    private val scope = CoroutineScope(Dispatchers.Main)
    private var lastLoadAt = 0L
    private var seenVersion = -1

    init {
        view.setContent { MangaNestTheme { LibraryScreen(this@LibraryHost) } }
    }

    // ---------------------------------------------------------------- called by the fragment

    /** First show, a minute later, or after anything that changes lists happened. */
    fun refreshIfNeeded() {
        val stale = lastLoadAt == 0L ||
            Freshness.version() != seenVersion ||
            System.currentTimeMillis() - lastLoadAt > STALE_MS
        if (stale) load()
    }

    fun forceRefresh() = load()

    fun canScrollUp(): Boolean =
        if (grid.value) gridState.canScrollBackward else listState.canScrollBackward

    fun scrollToTop() {
        scope.launch {
            if (grid.value) gridState.animateScrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    // ---------------------------------------------------------------- loading

    private fun load() {
        lastLoadAt = System.currentTimeMillis()
        seenVersion = Freshness.version()
        val token = activity.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
        loggedIn.value = !token.isNullOrBlank()
        if (!loggedIn.value) {
            entries.value = emptyList()
            loading.value = false
            return
        }

        loading.value = true
        val previous = entries.value
        val merged = ArrayList<LibraryEntry>()
        val failed = HashSet<String>()
        var pending = 2

        fun finish() {
            pending--
            if (pending > 0) return
            // a type that failed keeps what we already had instead of vanishing
            entries.value = merged + previous.filter { it.manga.type in failed }
            failedTypes.value = failed
            loading.value = false
        }

        for (type in listOf(MediaParser.MANGA, MediaParser.ANIME)) {
            AniListApi.fetchFullLibrary(activity, type, object : AniListApi.ApiCallback {
                override fun onSuccess(response: JSONObject) {
                    merged.addAll(LibraryParser.parse(response, type))
                    finish()
                }

                override fun onError(error: String?) {
                    failed.add(type)
                    finish()
                }
            })
        }
    }

    // ---------------------------------------------------------------- UI actions

    internal fun setGrid(value: Boolean) {
        grid.value = value
        prefs().edit().putBoolean(KEY_GRID, value).apply()
    }

    internal fun open(entry: LibraryEntry) {
        activity.startActivity(
            Intent(activity, DetailActivity::class.java)
                .putExtra("id", entry.id)
                .putExtra("type", entry.manga.type)
        )
    }

    internal fun menu(entry: LibraryEntry) {
        Sheets.pick(
            activity, entry.manga.title,
            Sheets.labels(arrayOf("Edit entry", "View details")), -1,
            SheetPick { which -> if (which == 0) edit(entry) else open(entry) }
        )
    }

    internal fun edit(entry: LibraryEntry) {
        ListEntryEditor.open(
            activity, entry.id, entry.isAnime, entry.manga.title, entry.manga.total,
            ListEntryEditor.Callback {
                Freshness.bump()               // Home / Profile should reload too
                load()
            }
        )
    }

    internal fun pickSort() {
        Sheets.pick(
            activity, "Sort by", Sheets.labels(SORT_LABELS), sort.intValue,
            SheetPick { which -> sort.intValue = which }
        )
    }

    internal fun openDownloads() = activity.startActivity(Intent(activity, DownloadLibraryActivity::class.java))

    internal fun openSearch() = activity.startActivity(Intent(activity, SearchActivity::class.java))

    internal fun openLogin() = activity.startActivity(Intent(activity, LoginActivity::class.java))

    private fun prefs() = activity.getSharedPreferences("settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_GRID = "library_grid"
        private const val STALE_MS = 60_000L
        internal val SORT_LABELS = arrayOf("Recently updated", "Title A-Z", "Highest score")
    }
}
