@file:OptIn(ExperimentalFoundationApi::class)

package com.example.manhwanest.ui.episodes

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.lists.BarAction
import com.example.manhwanest.ui.lists.EmptyState
import com.example.manhwanest.ui.lists.RangeChipsRow
import com.example.manhwanest.ui.lists.SelectionBar
import com.example.manhwanest.ui.lists.SortArrow
import com.example.manhwanest.ui.lists.ToolChip
import com.example.manhwanest.ui.lists.drawCheck
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.delay

@Composable
internal fun EpisodeListContent(host: EpisodeListHost) {
    val loading by host.loading
    val msg by host.message
    val rows by host.rows
    val desc by host.descending
    val selected by host.selected
    val start by host.rangeStart
    val size by host.rangeSize
    val jump by host.jumpTarget
    var flashIndex by remember { mutableStateOf<Int?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { com.example.manhwanest.download.anime.AnimeDownloadStatus.start(context) }

    // jump-to-episode: wait for the card to be laid out, scroll the page to it, flash it
    LaunchedEffect(jump?.ticket) {
        val req = jump ?: return@LaunchedEffect
        flashIndex = req.index
        var tries = 0
        while (tries < 24) {
            withFrameNanos { }
            if (host.rowCoords[req.index]?.isAttached == true) break
            tries++
        }
        host.scrollToRow(req.index)
        delay(1500)
        if (flashIndex == req.index) flashIndex = null
    }

    val message = msg
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        when {
            loading -> EpisodeSkeleton()
            message != null -> EmptyState(message.text, message.retryLabel, message.onRetry)
            rows.isEmpty() -> Unit
            else -> Loaded(host, rows, start, size, desc, selected, flashIndex)
        }
    }
}

@Composable
private fun Loaded(
    host: EpisodeListHost,
    rows: List<EpisodeRow>,
    start: Int,
    size: Int,
    desc: Boolean,
    selected: Set<Int>,
    flashIndex: Int?
) {
    val selecting = selected.isNotEmpty()

    BatchBanner()

    AnimatedContent(
        targetState = selecting,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "toolbar"
    ) { sel ->
        if (sel) {
            SelectionBar(
                count = selected.size,
                actions = listOfNotNull(
                    if (host.downloadsMode.value) null else
                    BarAction(stringResource(R.string.download), false, com.example.manhwanest.R.drawable.ic_download) { host.downloadSelected() },
                    BarAction(stringResource(R.string.mark_watched), false, com.example.manhwanest.R.drawable.ic_eye) { host.setSelectedWatched(true) },
                    BarAction(stringResource(R.string.mark_unwatched), false, com.example.manhwanest.R.drawable.ic_eye_off) { host.setSelectedWatched(false) },
                    if (!host.downloadsMode.value) null else
                    BarAction(stringResource(R.string.delete_downloads), false, com.example.manhwanest.R.drawable.ic_bin, true) { host.deleteSelected() }
                ),
                onClose = { host.clearSelection() }
            )
        } else {
            Row(
                Modifier.fillMaxWidth().height(36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToolChip(if (desc) stringResource(R.string.newest_first) else stringResource(R.string.oldest_first), onClick = { host.toggleSort() }) {
                    SortArrow(desc, AppColors.Orange)
                }
                ToolChip(stringResource(R.string.jump_to), onClick = { host.requestJump() })
                Spacer(Modifier.weight(1f))
                SelectButton { host.selectRange() }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    val starts = (0 until rows.size step size).toList()
    RangeChipsRow(
        starts = if (desc) starts.asReversed() else starts,
        label = { s ->
            val end = minOf(s + size, rows.size) - 1
            "${rows[s].number} - ${rows[end].number}"
        },
        selectedStart = start,
        onSelect = { host.selectRangeAt(it) }
    )
    Spacer(Modifier.height(12.dp))

    Crossfade(targetState = Pair(start, desc), animationSpec = tween(180), label = "episodes") { (s, d) ->
        val from = s.coerceIn(0, rows.size)
        val range = rows.subList(from, minOf(from + size, rows.size))
        val shown = if (d) range.asReversed() else range
        Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            shown.forEach { row ->
                EpisodeCard(host, row, selecting, row.index in selected, flashIndex == row.index)
            }
        }
    }
}

// ============================================================================ episode card

@Composable
private fun EpisodeCard(
    host: EpisodeListHost,
    row: EpisodeRow,
    selecting: Boolean,
    isSelected: Boolean,
    flashing: Boolean
) {
    val haptic = LocalHapticFeedback.current
    val flash by animateFloatAsState(if (flashing) 0.30f else 0f, tween(500), label = "flash")
    var expanded by remember(row.index) { mutableStateOf(false) }
    val synopsisLabel = stringResource(R.string.episode_synopsis_tap_to_expand_or_collap)
    val shape = RoundedCornerShape(16.dp)
    val title = row.title.trim().ifEmpty { stringResource(R.string.episode, row.number) }
    val description = row.description?.trim()?.takeIf { it.isNotEmpty() }

    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { host.rowCoords[row.index] = it }
            .clip(shape)
            .background(AppColors.Surface)
            .background(AppColors.Orange.copy(alpha = if (isSelected) 0.14f else flash))
            .border(
                1.dp,
                when {
                    isSelected -> AppColors.Orange
                    row.isContinue -> AppColors.Orange.copy(alpha = 0.55f)
                    else -> AppColors.Stroke
                },
                shape
            )
            .combinedClickable(
                onClick = { host.onItemClick(row.index) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    host.onItemLongClick(row.index)
                }
            )
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Thumbnail(row, selecting, isSelected)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        title,
                        modifier = Modifier.weight(1f).padding(top = 2.dp),
                        color = if (row.watched) AppColors.TextSecondary else AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Black,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!selecting) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        WatchToggle(row.watched) { host.toggleWatched(row) }
                        if (host.downloadsMode.value) {
                            DeleteButton { host.delete(row.index) }
                        } else {
                            EpisodeDownloadButton(host.mediaId.value, row.number) { host.download(row.index) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                MetaLine(row)
            }
        }
        EpisodeDownloadLine(host.mediaId.value, row.number)
        if (description != null) {
            Text(
                description,
                modifier = Modifier
                    .padding(top = 9.dp)
                    .animateContentSize()
                    .clickable { expanded = !expanded }
                    .semantics { contentDescription = synopsisLabel },
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium,
                maxLines = if (expanded) 14 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Thumbnail(row: EpisodeRow, selecting: Boolean, isSelected: Boolean) {
    Box(
        Modifier
            .width(148.dp)
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceAlt)
    ) {
        GlideImage(row.thumbnailUrl, Modifier.fillMaxSize())

        if (row.watched) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)))

        // episode number badge
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(AppColors.Orange.copy(alpha = 0.88f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                row.number,
                color = AppColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }

        // play glyph on the episode Continue will open
        if (row.isContinue && !selecting) {
            Canvas(Modifier.align(Alignment.Center).size(34.dp)) {
                val w = size.width
                drawCircle(Color.Black.copy(alpha = 0.55f))
                val p = Path().apply {
                    moveTo(w * 0.41f, w * 0.30f); lineTo(w * 0.72f, w * 0.50f)
                    lineTo(w * 0.41f, w * 0.70f); close()
                }
                drawPath(p, AppColors.TextPrimary)
            }
        }

        // selection checkbox
        if (selecting) {
            Canvas(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)) {
                val w = size.width
                if (isSelected) {
                    drawCircle(AppColors.Orange)
                    drawCheck(AppColors.TextPrimary, w)
                } else {
                    drawCircle(Color.Black.copy(alpha = 0.45f))
                    drawCircle(AppColors.TextSoft, radius = w / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()))
                }
            }
        } else if (row.watched) {
            Canvas(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(20.dp)) {
                drawCircle(AppColors.Success.copy(alpha = 0.9f))
                drawCheck(AppColors.TextPrimary, size.width)
            }
        }

        // watch-progress bar on EVERY episode: empty track when unwatched, partial fill while
        // watching, full when watched
        val fill = if (row.watched) 1f else row.fraction.coerceIn(0f, 1f)
        Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp)
                .background(Color.Black.copy(alpha = 0.55f))
        )
        if (fill > 0.005f) {
            Box(
                Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth(fill.coerceAtLeast(0.02f)).height(4.dp)
                    .background(AppColors.Orange)
            )
        }
    }
}

@Composable
private fun MetaLine(row: EpisodeRow) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val pct = (row.fraction * 100).toInt()
        when {
            row.isContinue -> Text(
                if (row.fraction > 0.01f) stringResource(R.string.continue_percent, pct) else stringResource(R.string.continue_here),
                color = AppColors.Orange,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            row.watched -> Text(
                stringResource(R.string.watched), color = AppColors.TextMuted, style = MaterialTheme.typography.labelMedium
            )
            row.fraction > 0.01f -> Text(
                stringResource(R.string.watched_2, pct), color = AppColors.Orange, style = MaterialTheme.typography.labelMedium
            )
        }
        if (row.filler) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AppColors.Orange.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    stringResource(R.string.filler), color = AppColors.OrangeLight,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Eye button: orange when watched, grey otherwise. */
@Composable
private fun WatchToggle(watched: Boolean, onClick: () -> Unit) {
    val color = if (watched) AppColors.Orange else AppColors.TextMuted
    val toggleLabel = if (watched) stringResource(R.string.mark_episode_unwatched) else stringResource(R.string.mark_episode_watched)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = toggleLabel
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val sw = 1.8.dp.toPx()
            drawOval(
                color, topLeft = Offset(w * 0.06f, w * 0.27f),
                size = androidx.compose.ui.geometry.Size(w * 0.88f, w * 0.46f),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            drawCircle(color, radius = w * 0.13f, center = Offset(w / 2f, w / 2f))
        }
    }
}

// ============================================================================ loading

@Composable
private fun EpisodeSkeleton() {
    ShimmerProvider {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { ShimmerBox(Modifier.width(96.dp).height(34.dp), RoundedCornerShape(18.dp)) }
            }
            repeat(4) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.Surface)
                        .padding(10.dp)
                ) {
                    ShimmerBox(Modifier.width(148.dp).height(84.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShimmerBox(Modifier.fillMaxWidth().height(14.dp), RoundedCornerShape(6.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.7f).height(14.dp), RoundedCornerShape(6.dp))
                        ShimmerBox(Modifier.width(70.dp).height(10.dp), RoundedCornerShape(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteButton(onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(com.example.manhwanest.R.drawable.ic_bin),
            contentDescription = stringResource(R.string.delete_download_2),
            modifier = Modifier.size(22.dp),
            tint = AppColors.Danger
        )
    }
}

/** Round "select episodes" button: same size and colors as the selection bar icons. */
@Composable
private fun SelectButton(onClick: () -> Unit) {
    val circle = androidx.compose.foundation.shape.CircleShape
    Box(
        Modifier
            .size(36.dp)
            .clip(circle)
            .background(AppColors.Surface)
            .border(1.dp, AppColors.Stroke, circle)
            .clickable(onClickLabel = stringResource(R.string.select_episodes), onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(com.example.manhwanest.R.drawable.ic_select),
            contentDescription = stringResource(R.string.select_episodes),
            modifier = Modifier.size(20.dp),
            tint = AppColors.TextSecondary
        )
    }
}
