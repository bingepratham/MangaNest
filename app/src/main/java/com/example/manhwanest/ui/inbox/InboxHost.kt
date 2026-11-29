package com.example.manhwanest.ui.inbox

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.notify.InboxItem
import com.example.manhwanest.notify.InboxStore
import com.example.manhwanest.notify.NotifyPrefs
import com.example.manhwanest.notify.UpdateScheduler
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.theme.MangaNestTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** State and actions of the notification inbox (the Compose UI is in InboxUi.kt). */
class InboxHost(private val activity: Activity) {

    internal val items = mutableStateOf<List<InboxItem>>(emptyList())
    internal val animeOn = mutableStateOf(true)
    internal val mangaOn = mutableStateOf(true)
    internal val needsPermission = mutableStateOf(false)
    internal val checking = mutableStateOf(false)
    internal val lastChecked = mutableStateOf(0L)

    val view = ComposeView(activity)
    private val scope = CoroutineScope(Dispatchers.Main)

    init {
        view.setContent { MangaNestTheme { InboxScreen(this@InboxHost) } }
        refresh()
    }

    fun refresh() {
        items.value = InboxStore.all(activity)
        animeOn.value = NotifyPrefs.animeAlerts(activity)
        mangaOn.value = NotifyPrefs.mangaAlerts(activity)
        lastChecked.value = NotifyPrefs.lastChecked(activity)
        needsPermission.value = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    }

    internal fun setAnime(on: Boolean) {
        NotifyPrefs.setAnimeAlerts(activity, on)
        animeOn.value = on
        UpdateScheduler.schedule(activity)
    }

    internal fun setManga(on: Boolean) {
        NotifyPrefs.setMangaAlerts(activity, on)
        mangaOn.value = on
        UpdateScheduler.schedule(activity)
    }

    internal fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
        }
    }

    internal fun markAllRead() {
        InboxStore.markAllRead(activity)
        refresh()
    }

    internal fun clearAll() {
        InboxStore.clear(activity)
        refresh()
    }

    internal fun open(item: InboxItem) {
        InboxStore.markRead(activity, item.key)
        refresh()
        activity.startActivity(
            Intent(activity, DetailActivity::class.java)
                .putExtra("id", item.mediaId)
                .putExtra("type", item.type)
        )
    }

    internal fun back() = activity.finish()

    /** Runs one check now and waits for it, then tells you what it found. */
    internal fun checkNow() {
        if (checking.value) return
        checking.value = true
        val before = items.value.size
        val id = UpdateScheduler.runNow(activity)
        scope.launch {
            WorkManager.getInstance(activity).getWorkInfoByIdFlow(id).first { it?.state?.isFinished == true }
            checking.value = false
            refresh()
            val found = items.value.size - before
            Feedback.info(
                activity,
                if (found > 0) "$found new update${if (found == 1) "" else "s"}" else "You're all caught up"
            )
        }
    }

    internal companion object {
        /** "Just now", "12m ago", "3h ago", "2d ago". */
        fun timeAgo(time: Long): String {
            if (time <= 0) return "Never"
            val diff = System.currentTimeMillis() - time
            val minutes = diff / 60_000
            return when {
                minutes < 1 -> "Just now"
                minutes < 60 -> "${minutes}m ago"
                minutes < 60 * 24 -> "${minutes / 60}h ago"
                minutes < 60 * 24 * 14 -> "${minutes / (60 * 24)}d ago"
                else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(time))
            }
        }
    }
}
