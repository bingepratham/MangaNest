package com.example.manhwanest.ui.episodes

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.example.manhwanest.download.anime.AnimeDownloadStatus
import com.example.manhwanest.ui.theme.AppColors

/** "82 / ~310 MB" under an episode card. Draws nothing if the episode was never downloaded. */
@Composable
internal fun EpisodeDownloadLine(mediaId: Int, episode: String) {
    val downloads by AnimeDownloadStatus.state.collectAsState()
    val item = downloads[AnimeDownloadStatus.key(mediaId, episode)] ?: return

    val done = mb(item.bytes)
    val size = if (item.totalBytes > 0) "$done / ~${mb(item.totalBytes)} MB" else "$done MB"
    val text = when (item.state) {
        Download.STATE_COMPLETED -> stringResource(R.string.downloaded_mb, done)
        Download.STATE_DOWNLOADING -> stringResource(R.string.downloading, size)
        Download.STATE_QUEUED -> stringResource(R.string.queued, size)
        Download.STATE_STOPPED -> stringResource(R.string.paused, size)
        Download.STATE_FAILED -> stringResource(R.string.download_failed_2)
        Download.STATE_REMOVING -> stringResource(R.string.removing)
        else -> stringResource(R.string.restarting)
    }

    Column(Modifier.fillMaxWidth().padding(top = 9.dp)) {
        Text(
            text,
            color = if (item.state == Download.STATE_COMPLETED) AppColors.Success else AppColors.Orange,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
        if (item.state == Download.STATE_DOWNLOADING && item.totalBytes > 0) {
            val fraction = (item.bytes.toFloat() / item.totalBytes).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp),
                color = AppColors.Orange
            )
        }
    }
}

private fun mb(bytes: Long): Long = bytes / 1_048_576L
