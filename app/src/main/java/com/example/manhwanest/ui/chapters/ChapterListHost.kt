package com.example.manhwanest.ui.chapters

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.core.widget.NestedScrollView
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.sheets.SheetText
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.MangaNestTheme

/** What the chapter list asks the screen to do. DetailActivity implements this. */
interface ChapterListCallbacks {
    fun onOpen(index: Int)
    fun onDownload(indices: List<Int>)
    fun onMarkRead(chapterNumber: Int)
    /** [start] is the 1-based index of the first chapter of the chosen range. */
    fun onRangeSelected(start: Int)
    fun onSelectionChanged(active: Boolean)
}

internal data class ChapterItem(
    val index: Int,
    val number: String,
    val numberInt: Int,
    val read: Boolean,
    val isContinue: Boolean,
    val downloaded: Boolean
)

internal data class ChapterModel(
    val items: List<ChapterItem>,
    val rangeSize: Int,
    val currentStart: Int,
    val grid: Boolean,
    val canDownload: Boolean,
    val trackerTitle: String
)

internal data class JumpRequest(val index: Int, val ticket: Long)

/**
 * The Read tab's chapter section (sort / jump / select toolbar, range chips, list or grid) drawn
 * with Compose and inserted into the existing layout. Java drives it through [update].
 */
class ChapterListHost(
    private val activity: Activity,
    parent: ViewGroup,
    insertAt: Int,
    private val callbacks: ChapterListCallbacks
) {
    internal val model = mutableStateOf<ChapterModel?>(null)
    internal val loading = mutableStateOf(false)
    internal val descending = mutableStateOf(prefs(activity).getBoolean(KEY_DESC, false))
    internal val selected = mutableStateOf<Set<Int>>(emptySet())
    internal val jumpTarget = mutableStateOf<JumpRequest?>(null)
    internal val rowCoords = HashMap<Int, LayoutCoordinates>()
    private var ticket = 0L

    val view = ComposeView(activity)

    init {
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        parent.addView(view, insertAt)
        view.setContent { MangaNestTheme { ChapterListContent(this@ChapterListHost) } }
    }

    // ---------------------------------------------------------------- called from Java

    fun setLoading(value: Boolean) {
        loading.value = value
        if (value) setSelected(emptySet())
    }

    @Suppress("LongParameterList")
    fun update(
        chapters: List<Chapter>,
        savedProgress: Int,
        continueIndex: Int,
        currentStart: Int,
        rangeSize: Int,
        grid: Boolean,
        downloaded: Set<String>,
        canDownload: Boolean,
        trackerTitle: String
    ) {
        val items = chapters.mapIndexed { i, c ->
            val n = chapterInt(c.number, i + 1)
            ChapterItem(
                index = i,
                number = c.number,
                numberInt = n,
                read = savedProgress > 0 && n <= savedProgress,
                isContinue = i == continueIndex,
                downloaded = c.number in downloaded
            )
        }
        model.value = ChapterModel(
            items, rangeSize.coerceAtLeast(1), currentStart.coerceAtLeast(1),
            grid, canDownload, trackerTitle
        )
        loading.value = false
        setSelected(selected.value.filter { it < items.size }.toSet())
    }

    fun clearSelection() = setSelected(emptySet())

    // ---------------------------------------------------------------- called from the UI

    internal fun toggleSort() {
        descending.value = !descending.value
        prefs(activity).edit().putBoolean(KEY_DESC, descending.value).apply()
    }

    internal fun onItemClick(index: Int) {
        if (selected.value.isNotEmpty()) toggle(index) else callbacks.onOpen(index)
    }

    internal fun onItemLongClick(index: Int) = toggle(index)

    private fun toggle(index: Int) {
        val s = selected.value
        setSelected(if (index in s) s - index else s + index)
    }

    /** Selects every chapter in the visible range. */
    internal fun selectRange() {
        val m = model.value ?: return
        val from = (m.currentStart - 1).coerceAtLeast(0)
        val to = minOf(from + m.rangeSize, m.items.size)
        setSelected((from until to).toSet())
    }

    internal fun downloadSelected() {
        val m = model.value ?: return
        val indices = selected.value.sorted().filter { i -> m.items.getOrNull(i)?.downloaded == false }
        clearSelection()
        if (indices.isEmpty()) Feedback.info(activity, "Nothing new to download") else callbacks.onDownload(indices)
    }

    internal fun downloadOne(index: Int) = callbacks.onDownload(listOf(index))

    internal fun markReadSelected() {
        val m = model.value ?: return
        val highest = selected.value.mapNotNull { m.items.getOrNull(it)?.numberInt }.maxOrNull()
        clearSelection()
        if (highest != null) callbacks.onMarkRead(highest)
    }

    internal fun requestJump() {
        Sheets.input(
            activity, "Jump to chapter", "", "Chapter number", "Go", null, null,
            SheetText { jumpTo(it) }
        )
    }

    private fun jumpTo(query: String) {
        val m = model.value ?: return
        val q = query.trim()
        if (q.isEmpty()) return
        var idx = m.items.indexOfFirst { it.number.equals(q, ignoreCase = true) }
        if (idx < 0) {
            val wanted = q.toFloatOrNull()
            if (wanted != null) {
                idx = m.items.indexOfFirst {
                    com.example.manhwanest.ChapterNumber.clean(it.number).toFloatOrNull() == wanted
                }
            }
        }
        if (idx < 0) {
            Feedback.info(activity, "Chapter $q not found")
            return
        }
        val start = (idx / m.rangeSize) * m.rangeSize + 1
        if (start != m.currentStart) callbacks.onRangeSelected(start)
        jumpTarget.value = JumpRequest(idx, ++ticket)
    }

    internal fun selectRangeAt(start: Int) = callbacks.onRangeSelected(start)

    /** Scrolls the page's NestedScrollView so the chapter row sits near the top. */
    internal fun scrollToRow(index: Int) {
        val coords = rowCoords[index]?.takeIf { it.isAttached } ?: return
        var p = view.parent
        while (p != null && p !is NestedScrollView) p = p.parent
        val scroll = p as? NestedScrollView ?: return
        val loc = IntArray(2)
        scroll.getLocationInWindow(loc)
        val margin = 96 * activity.resources.displayMetrics.density
        val target = scroll.scrollY + (coords.positionInWindow().y - loc[1] - margin)
        scroll.smoothScrollTo(0, target.toInt().coerceAtLeast(0))
    }

    private fun setSelected(value: Set<Int>) {
        val wasActive = selected.value.isNotEmpty()
        selected.value = value
        val isActive = value.isNotEmpty()
        if (wasActive != isActive) callbacks.onSelectionChanged(isActive)
    }

    companion object {
        private const val KEY_DESC = "chapter_desc"
        private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

        /** Same rule as DetailActivity.safeParseInt: "10.5" -> 10, unparseable -> fallback. */
        internal fun chapterInt(number: String, fallback: Int): Int {
            val cleaned = com.example.manhwanest.ChapterNumber.clean(number)
            if (cleaned.isEmpty()) return fallback
            return cleaned.toFloatOrNull()?.toInt() ?: fallback
        }
    }
}

internal fun chapterInt(number: String, fallback: Int) = ChapterListHost.chapterInt(number, fallback)
