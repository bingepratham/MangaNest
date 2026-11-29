package com.example.manhwanest.ui.editor

import android.app.Activity
import android.content.Context
import com.example.manhwanest.AniListApi
import com.example.manhwanest.data.ListEntry
import com.example.manhwanest.ui.feedback.Feedback
import org.json.JSONObject

/**
 * The whole "edit my list entry" flow, shared by the Detail screen and the Library:
 * load the entry from AniList, show the editor sheet, then save or remove it on AniList.
 */
object ListEntryEditor {

    fun interface Callback {
        /** The saved entry, or null when it was removed from the list. */
        fun onChanged(entry: ListEntry?)
    }

    // The entry is loaded quietly: Detail asks for it in advance (prefetch), so the sheet usually
    // opens instantly; otherwise it appears as soon as the entry arrives, with no extra popup.
    private class Cached(val entry: ListEntry?, val time: Long)

    private const val CACHE_MS = 45_000L
    private val cache = HashMap<Int, Cached>()
    private val waiters = HashMap<Int, MutableList<(ListEntry?, Boolean) -> Unit>>()

    private fun fresh(mediaId: Int): Cached? =
        cache[mediaId]?.takeIf { System.currentTimeMillis() - it.time < CACHE_MS }

    /** Warm the entry for [mediaId] in the background (safe to call as often as you like). */
    @JvmStatic
    fun prefetch(activity: Activity, mediaId: Int) {
        val token = token(activity) ?: return
        if (mediaId <= 0 || fresh(mediaId) != null) return
        load(activity, token, mediaId, null)
    }

    private fun load(activity: Activity, token: String, mediaId: Int, done: ((ListEntry?, Boolean) -> Unit)?) {
        val running = waiters[mediaId]
        if (running != null) {                       // already on its way: just wait for it
            if (done != null) running.add(done)
            return
        }
        val list = mutableListOf<(ListEntry?, Boolean) -> Unit>()
        if (done != null) list.add(done)
        waiters[mediaId] = list
        AniListApi.fetchListEntryRaw(activity, token, mediaId, object : AniListApi.ApiCallback {
            override fun onSuccess(response: JSONObject) {
                val entry = ListEntry.fromMediaResponse(response)
                cache[mediaId] = Cached(entry, System.currentTimeMillis())
                waiters.remove(mediaId)?.forEach { it(entry, true) }
            }

            override fun onError(error: String?) {
                waiters.remove(mediaId)?.forEach { it(null, false) }
            }
        })
    }

    @JvmStatic
    fun open(activity: Activity, mediaId: Int, anime: Boolean, title: String?, total: Int, callback: Callback) {
        val token = token(activity)
        if (token == null || mediaId <= 0) {
            Feedback.info(activity, "Log in with AniList to edit your list")
            return
        }
        val cached = fresh(mediaId)
        if (cached != null) {
            present(activity, token, mediaId, anime, title, total, cached.entry, callback)
            return
        }
        load(activity, token, mediaId) { entry, ok ->
            if (ok) {
                present(activity, token, mediaId, anime, title, total, entry, callback)
            } else {
                Feedback.error(
                    activity, "Couldn't open the editor", "Retry",
                    Runnable { open(activity, mediaId, anime, title, total, callback) }
                )
            }
        }
    }

    private fun present(
        activity: Activity, token: String, mediaId: Int, anime: Boolean, title: String?, total: Int,
        existing: ListEntry?, callback: Callback
    ) {
        val initial = existing ?: ListEntry(
            id = null, status = "PLANNING", progress = 0, scoreRaw = 0,
            startedAt = null, completedAt = null, repeat = 0, notes = "", isPrivate = false
        )
        val shown = ListEditorHost.show(
            activity,
            EditorRequest(
                anime = anime, mediaTitle = title, total = total, initial = initial,
                exists = existing?.id != null,
                onSave = { draft -> save(activity, token, mediaId, draft, existing?.id, callback) },
                onRemove = { existing?.id?.let { remove(activity, token, mediaId, it, callback) } }
            )
        )
        if (!shown) Feedback.error(activity, "The editor isn't available on this screen")
    }

    private fun save(activity: Activity, token: String, mediaId: Int, draft: ListEntry, entryId: Int?, callback: Callback) {
        AniListApi.saveEntryRaw(activity, token, draft.toVariables(mediaId), object : AniListApi.ApiCallback {
            override fun onSuccess(response: JSONObject) {
                val saved = ListEntry.fromSaveResponse(response)
                // keep what the user typed for fields the response does not echo back
                val result = (saved ?: draft).copy(
                    id = saved?.id ?: entryId,
                    notes = draft.notes,
                    isPrivate = draft.isPrivate,
                    repeat = draft.repeat,
                    startedAt = draft.startedAt,
                    completedAt = draft.completedAt
                )
                cache.remove(mediaId)            // the next open reads the saved state
                Feedback.success(activity, "Saved to your list")
                callback.onChanged(result)
            }

            override fun onError(error: String?) {
                Feedback.error(
                    activity, "Couldn't save your changes", "Retry",
                    Runnable { save(activity, token, mediaId, draft, entryId, callback) }
                )
            }
        })
    }

    private fun remove(activity: Activity, token: String, mediaId: Int, entryId: Int, callback: Callback) {
        AniListApi.deleteEntryRaw(activity, token, entryId, object : AniListApi.ApiCallback {
            override fun onSuccess(response: JSONObject) {
                cache.remove(mediaId)
                Feedback.success(activity, "Removed from your list")
                callback.onChanged(null)
            }

            override fun onError(error: String?) {
                Feedback.error(
                    activity, "Couldn't remove it", "Retry",
                    Runnable { remove(activity, token, mediaId, entryId, callback) }
                )
            }
        })
    }

    private fun token(context: Context): String? =
        context.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
            ?.takeIf { it.isNotBlank() }
}
