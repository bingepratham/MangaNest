package com.example.manhwanest.ui.episodes

import androidx.compose.ui.res.stringResource
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.example.manhwanest.DownloadLibraryActivity
import com.example.manhwanest.R
import com.example.manhwanest.download.anime.AnimeBatchDownloader
import com.example.manhwanest.download.anime.AnimeDownloadStatus
import com.example.manhwanest.download.anime.AnimeOfflineStore
import com.example.manhwanest.ui.theme.AppColors

/** Arrow = download, ring = in progress (opens Downloads), tick = play offline. */
@Composable
internal fun EpisodeDownloadButton(mediaId: Int, episode: String, onDownload: () -> Unit) {
    val context = LocalContext.current
    val downloads by AnimeDownloadStatus.state.collectAsState()
    val item = downloads[AnimeDownloadStatus.key(mediaId, episode)]
    val state = item?.state

    val label = when (state) {
        null -> stringResource(R.string.download_episode)
        Download.STATE_COMPLETED -> stringResource(R.string.play_downloaded_episode)
        Download.STATE_FAILED -> stringResource(R.string.retry_download)
        else -> stringResource(R.string.open_downloads)
    }

    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable {
                when {
                    item == null -> onDownload()
                    item.state == Download.STATE_COMPLETED -> AnimeOfflineStore.play(context, item.id)
                    item.state == Download.STATE_FAILED -> AnimeOfflineStore.retry(context, item.id)
                    else -> context.startActivity(Intent(context, DownloadLibraryActivity::class.java))
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.animation.Crossfade(targetState = state, label = "download") { shown ->
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        when (shown) {
            Download.STATE_COMPLETED -> Canvas(Modifier.size(20.dp)) {
                val w = size.width
                val stroke = 2.4.dp.toPx()
                drawLine(AppColors.Success, Offset(w * 0.15f, w * 0.52f), Offset(w * 0.40f, w * 0.76f),
                    stroke, StrokeCap.Round)
                drawLine(AppColors.Success, Offset(w * 0.40f, w * 0.76f), Offset(w * 0.86f, w * 0.26f),
                    stroke, StrokeCap.Round)
            }
            Download.STATE_DOWNLOADING, Download.STATE_QUEUED -> {
                val total = item?.totalBytes ?: 0L
                if (shown == Download.STATE_DOWNLOADING && total > 0) {
                    val fraction = ((item?.bytes ?: 0L).toFloat() / total).coerceIn(0f, 1f)
                    CircularProgressIndicator(
                        progress = { fraction }, modifier = Modifier.size(22.dp),
                        color = AppColors.Orange, strokeWidth = 2.5.dp
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp), color = AppColors.Orange, strokeWidth = 2.5.dp
                    )
                }
            }
            else -> Icon(
                painterResource(R.drawable.ic_download),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (shown == null) AppColors.TextMuted else AppColors.Orange
            )
        }
        }
        }
    }
}

/** Shown while a multi-episode download is still being added. */
@Composable
internal fun BatchBanner() {
    val running by AnimeBatchDownloader.running.collectAsState()
    if (!running) return
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.adding_episodes_to_downloads), color = AppColors.TextSecondary)
        TextButton(onClick = { AnimeBatchDownloader.stop() }) {
            Text(stringResource(R.string.stop), color = AppColors.Orange)
        }
    }
}
