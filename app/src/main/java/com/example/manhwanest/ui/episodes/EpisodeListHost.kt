package com.example.manhwanest.ui.episodes

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.ComposeView
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.lists.scrollPageToRow
import com.example.manhwanest.ui.sheets.SheetText
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.MangaNestTheme

/** What the episode list asks the controller to do. */
interface EpisodeListCallbacks {
    fun onOpen(index: Int)
    fun onSetWatched(indices: List<Int>, watched: Boolean)
    fun onDownload(indices: List<Int>)
    fun onDelete(indices: List<Int>)
    /** [start] is the 0-based index of the first episode of the chosen range. */
    fun onRangeSelected(start: Int)
    fun onSelectionChanged(active: Boolean)
}

/** One episode, already resolved by the controller (progress, watched flag, thumbnail...). */
class EpisodeRow(
    val index: Int,
    val number: String,
    val title: String,
    val description: String?,
    val thumbnailUrl: String?,
    val filler: Boolean,
    val watched: Boolean,
    val fraction: Float,
    val isContinue: Boolean
)

internal class MessageState(val text: String, val retryLabel: String?, val onRetry: (() -> Unit)?)

internal data class EpisodeJump(val index: Int, val ticket: Long)

/**
 * The Watch tab's episode section (toolbar, range chips, episode cards) drawn with Compose and
 * inserted into the existing Read/Watch layout, mirroring ChapterListHost on the manga side.
 */
class EpisodeListHost(
    private val activity: Activity,
    parent: ViewGroup,
    insertAt: Int,
    private val callbacks: EpisodeListCallbacks
) {
    internal val rows = mutableStateOf<List<EpisodeRow>>(emptyList())
    internal val rangeStart = mutableStateOf(0)
    internal val rangeSize = mutableStateOf(25)
    internal val loading = mutableStateOf(false)
    internal val message = mutableStateOf<MessageState?>(null)
    internal val descending = mutableStateOf(prefs(activity).getBoolean(KEY_DESC, false))
    internal val selected = mutableStateOf<Set<Int>>(emptySet())
    internal val jumpTarget = mutableStateOf<EpisodeJump?>(null)
    internal val rowCoords = HashMap<Int, LayoutCoordinates>()
    private var ticket = 0L

    val view = ComposeView(activity)
    internal val mediaId = mutableStateOf(0)
    internal val downloadsMode = mutableStateOf(false)

    init {
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        parent.addView(view, insertAt)
        view.setContent { MangaNestTheme { EpisodeListContent(this@EpisodeListHost) } }
    }

    // ---------------------------------------------------------------- called from Java

    fun setDownloadsMode(value: Boolean) {
        downloadsMode.value = value
    }

    fun setMediaId(value: Int) {
        mediaId.value = value
    }

    fun setLoading(value: Boolean) {
        loading.value = value
        if (value) {
            message.value = null
            setSelected(emptySet())
        }
    }

    fun update(items: List<EpisodeRow>, currentStart: Int, size: Int) {
        rows.value = items
        rangeStart.value = currentStart.coerceAtLeast(0)
        rangeSize.value = size.coerceAtLeast(1)
        loading.value = false
        message.value = null
        setSelected(selected.value.filter { it < items.size }.toSet())
    }

    fun showMessage(text: String, retryLabel: String?, onRetry: Runnable?) {
        rows.value = emptyList()
        loading.value = false
        message.value = MessageState(text, retryLabel, onRetry?.let { r -> { r.run() } })
        setSelected(emptySet())
    }

    /** Back to the blank state (new source / new match). */
    fun clear() {
        rows.value = emptyList()
        message.value = null
        setSelected(emptySet())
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

    internal fun selectRange() {
        val from = rangeStart.value.coerceAtLeast(0)
        val to = minOf(from + rangeSize.value, rows.value.size)
        setSelected((from until to).toSet())
    }

    internal fun toggleWatched(row: EpisodeRow) =
        callbacks.onSetWatched(listOf(row.index), !row.watched)

    internal fun setSelectedWatched(watched: Boolean) {
        val indices = selected.value.sorted()
        clearSelection()
        if (indices.isNotEmpty()) callbacks.onSetWatched(indices, watched)
    }

    internal fun download(index: Int) = callbacks.onDownload(listOf(index))

    internal fun delete(index: Int) = callbacks.onDelete(listOf(index))

    internal fun deleteSelected() {
        val indices = selected.value.sorted()
        clearSelection()
        if (indices.isNotEmpty()) callbacks.onDelete(indices)
    }

    internal fun downloadSelected() {
        val indices = selected.value.sorted()
        clearSelection()
        if (indices.isNotEmpty()) callbacks.onDownload(indices)
    }

    internal fun selectRangeAt(start: Int) = callbacks.onRangeSelected(start)

    internal fun requestJump() {
        Sheets.input(
            activity, activity.getString(R.string.jump_to_episode), "", activity.getString(R.string.episode_number), activity.getString(R.string.go), null, null,
            SheetText { jumpTo(it) }
        )
    }

    private fun jumpTo(query: String) {
        val list = rows.value
        val q = query.trim()
        if (q.isEmpty()) return
        var idx = list.indexOfFirst { it.number.equals(q, ignoreCase = true) }
        if (idx < 0) {
            val wanted = q.toFloatOrNull()
            if (wanted != null) {
                idx = list.indexOfFirst {
                    it.number.replace(Regex("[^0-9.]"), "").toFloatOrNull() == wanted
                }
            }
        }
        if (idx < 0) {
            Feedback.info(activity, activity.getString(R.string.episode_not_found, q))
            return
        }
        val start = (idx / rangeSize.value) * rangeSize.value
        if (start != rangeStart.value) callbacks.onRangeSelected(start)
        jumpTarget.value = EpisodeJump(idx, ++ticket)
    }

    internal fun scrollToRow(index: Int) {
        val coords = rowCoords[index]?.takeIf { it.isAttached } ?: return
        scrollPageToRow(view, coords)
    }

    private fun setSelected(value: Set<Int>) {
        val wasActive = selected.value.isNotEmpty()
        selected.value = value
        val isActive = value.isNotEmpty()
        if (wasActive != isActive) callbacks.onSelectionChanged(isActive)
    }

    companion object {
        private const val KEY_DESC = "episode_desc"
        private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }
}
