package com.example.manhwanest.ui.downloads

import android.app.Activity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.ComposeView
import com.example.manhwanest.ui.theme.MangaNestTheme

/** Hosts the Downloads screen. The Activity keeps the broadcast receiver and calls [refresh]. */
class DownloadsHost(private val activity: Activity) {
    private val tick = mutableIntStateOf(0)

    val view = ComposeView(activity)

    init {
        view.setContent {
            MangaNestTheme {
                DownloadsScreen(activity, tick.intValue) { activity.finish() }
            }
        }
    }

    /** Re-scan storage (a download finished, or the screen came back). */
    fun refresh() {
        tick.intValue++
    }
}
