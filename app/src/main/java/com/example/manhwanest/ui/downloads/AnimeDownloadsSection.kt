@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.ui.downloads

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.download.anime.AnimeDownloadStatus
import com.example.manhwanest.download.anime.AnimeOfflineStore
import com.example.manhwanest.download.anime.EpisodeDownload
import com.example.manhwanest.ui.theme.AppColors

private class Entry(val item: EpisodeDownload, val show: String, val episode: String, val quality: Int)

/** Anime tab of the Downloads screen: grouped by show, sorted by episode. */
@Composable
internal fun ColumnScope.AnimeDownloadsSection(activity: Activity) {
    val downloads by AnimeDownloadStatus.items.collectAsState()

    val entries = downloads.values.map { item ->
        val info = AnimeOfflineStore.info(activity, item.id)
        Entry(
            item,
            info?.optString("showTitle") ?: "Unknown show",
            info?.optString("episodeNumber") ?: item.id.split("-").getOrElse(1) { "?" },
            info?.optInt("quality") ?: 0
        )
    }
    val groups = entries.groupBy { it.show }.toSortedMap(String.CASE_INSENSITIVE_ORDER)

    if (entries.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.p6_no_downloaded_episodes_yet), color = AppColors.TextSecondary)
        }
        return
    }

    LazyColumn(
        Modifier.weight(1f),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        groups.forEach { (show, list) ->
            item(key = "show:$show") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        show,
                        Modifier.weight(1f),
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Black
                    )
                    Action("Delete all") {
                        confirm(activity, "All downloaded episodes of $show") {
                            list.forEach { AnimeOfflineStore.delete(activity, it.item.id) }
                        }
                    }
                }
            }
            items(
                list.sortedBy { it.episode.toDoubleOrNull() ?: Double.MAX_VALUE },
                key = { it.item.id }
            ) { entry -> EpisodeRow(activity, entry) }
        }
    }
}

@Composable
private fun EpisodeRow(activity: Activity, entry: Entry) {
    val item = entry.item
    val done = item.bytes / 1_048_576L
    val total = item.totalBytes / 1_048_576L
    val size = if (total > 0) "$done / ~$total MB" else "$done MB"
    val status = when (item.state) {
        Download.STATE_COMPLETED -> "$done MB"
        Download.STATE_DOWNLOADING -> "Downloading \u00B7 $size"
        Download.STATE_QUEUED -> "Queued \u00B7 $size"
        Download.STATE_STOPPED -> "Paused \u00B7 $size"
        Download.STATE_FAILED -> "Failed"
        Download.STATE_REMOVING -> "Removing\u2026"
        else -> "Restarting\u2026"
    }
    val quality = if (entry.quality > 0) " \u00B7 ${entry.quality}p" else ""

    Surface(shape = RoundedCornerShape(14.dp), color = AppColors.Surface) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp)) {
            Text("Episode ${entry.episode}$quality", color = AppColors.TextPrimary)
            Text(status, color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
            if (item.state != Download.STATE_COMPLETED && item.totalBytes > 0) {
                val fraction = (item.bytes.toFloat() / item.totalBytes).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp).height(4.dp),
                    color = AppColors.Orange
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                when (item.state) {
                    Download.STATE_COMPLETED -> Action("Play") { AnimeOfflineStore.play(activity, item.id) }
                    Download.STATE_DOWNLOADING, Download.STATE_QUEUED ->
                        Action("Pause") { AnimeOfflineStore.pause(activity, item.id) }
                    Download.STATE_STOPPED -> Action("Resume") { AnimeOfflineStore.resume(activity, item.id) }
                    Download.STATE_FAILED -> Action("Retry") { AnimeOfflineStore.retry(activity, item.id) }
                }
                val unfinished = item.state != Download.STATE_COMPLETED
                Action(if (unfinished) "Cancel" else "Delete") {
                    confirm(activity, "Episode ${entry.episode} of ${entry.show}") {
                        AnimeOfflineStore.delete(activity, item.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, color = AppColors.Orange, fontWeight = FontWeight.Bold)
    }
}

private fun confirm(activity: Activity, what: String, onYes: () -> Unit) {
    Sheets.confirm(
        activity, activity.getString(R.string.p6_delete_download), "$what will be removed from this device.",
        activity.getString(R.string.p6_delete), true, Runnable { onYes() }
    )
}
