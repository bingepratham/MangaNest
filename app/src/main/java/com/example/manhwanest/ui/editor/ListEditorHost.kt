package com.example.manhwanest.ui.editor

import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.manhwanest.data.ListEntry
import com.example.manhwanest.ui.theme.MangaNestTheme
import java.util.concurrent.atomic.AtomicLong

/** What the editor sheet needs to open. */
internal class EditorRequest(
    val anime: Boolean,
    val mediaTitle: String?,
    val total: Int,                    // 0 = unknown
    val initial: ListEntry,
    val exists: Boolean,               // already on the user's AniList
    val onSave: (ListEntry) -> Unit,
    val onRemove: () -> Unit
) {
    val id: Long = counter.incrementAndGet()

    private companion object { val counter = AtomicLong(0) }
}

/** Puts the list-editor bottom sheet on screen. One overlay view per Activity. */
internal object ListEditorHost {

    private class Host(activity: Activity) {
        val current = mutableStateOf<EditorRequest?>(null)
        val view = ComposeView(activity)

        init {
            view.tag = this
            view.setContent {
                MangaNestTheme {
                    current.value?.let { req ->
                        key(req.id) {
                            ListEditorSheet(req) { if (current.value?.id == req.id) current.value = null }
                        }
                    }
                }
            }
        }
    }

    /** @return false when this screen cannot host Compose (nothing is shown) */
    fun show(activity: Activity, request: EditorRequest): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (activity !is LifecycleOwner || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return false
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        var host: Host? = null
        for (i in 0 until content.childCount) {
            val tag = content.getChildAt(i).tag
            if (tag is Host) host = tag
        }
        if (host == null) {
            host = Host(activity)
            // 0x0 view: the sheet draws in its own window
            content.addView(
                host.view,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        host.current.value = request
        return true
    }
}
