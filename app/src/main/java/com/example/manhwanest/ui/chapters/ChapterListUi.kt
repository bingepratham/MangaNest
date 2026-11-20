@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.example.manhwanest.ui.chapters

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.manhwanest.download.DownloadTracker
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.delay

private sealed interface Dl {
    data object None : Dl
    data object Queued : Dl
    data class Progress(val fraction: Float) : Dl
    data object Done : Dl
}

@Composable
internal fun ChapterListContent(host: ChapterListHost) {
    val loading by host.loading
    val model by host.model
    val desc by host.descending
    val selected by host.selected
    val tracker by DownloadTracker.state.collectAsState()
    val jump by host.jumpTarget
    var flashIndex by remember { mutableStateOf<Int?>(null) }

    // jump-to-chapter: wait for the row to be laid out, scroll the page to it, flash it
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

    val m = model
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        when {
            loading -> ChapterSkeleton()
            m == null -> Unit
            m.items.isEmpty() -> EmptyChapters()
            else -> Loaded(host, m, desc, selected, tracker, flashIndex)
        }
    }
}

// ============================================================================ loaded state

@Composable
private fun Loaded(
    host: ChapterListHost,
    m: ChapterModel,
    desc: Boolean,
    selected: Set<Int>,
    tracker: Map<String, Float>,
    flashIndex: Int?
) {
    val selecting = selected.isNotEmpty()

    AnimatedContent(
        targetState = selecting,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "toolbar"
    ) { sel ->
        if (sel) SelectionToolbar(host, selected.size, m.canDownload) else NormalToolbar(host, desc)
    }

    Spacer(Modifier.height(12.dp))
    RangeChips(host, m, desc)
    Spacer(Modifier.height(12.dp))

    Crossfade(
        targetState = Triple(m.currentStart, desc, m.grid),
        animationSpec = tween(180),
        label = "chapters"
    ) { (start, descending, grid) ->
        val from = (start - 1).coerceIn(0, m.items.size)
        val to = minOf(from + m.rangeSize, m.items.size)
        val range = m.items.subList(from, to)
        val shown = if (descending) range.asReversed() else range
        if (grid) ChapterGrid(host, m, shown, selected, tracker, flashIndex)
        else ChapterRows(host, m, shown, selected, tracker, flashIndex)
    }
}

private fun downloadState(m: ChapterModel, item: ChapterItem, tracker: Map<String, Float>): Dl {
    if (item.downloaded) return Dl.Done
    val t = tracker[com.example.manhwanest.download.DownloadTracker.key(m.trackerTitle, item.number)] ?: return Dl.None
    return if (t < 0f) Dl.Queued else Dl.Progress(t)
}

// ============================================================================ toolbars

@Composable
private fun NormalToolbar(host: ChapterListHost, desc: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ToolChip(if (desc) "Newest first" else "Oldest first", onClick = { host.toggleSort() }) {
            SortArrow(desc, AppColors.Orange)
        }
        ToolChip("Jump to\u2026", onClick = { host.requestJump() })
        Spacer(Modifier.weight(1f))
        ToolChip("Select", onClick = { host.selectRange() })
    }
}

@Composable
private fun SelectionToolbar(host: ChapterListHost, count: Int, canDownload: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "$count selected",
            modifier = Modifier.weight(1f),
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold
        )
        if (canDownload) ToolChip("Download", filled = true, onClick = { host.downloadSelected() })
        ToolChip("Mark read", onClick = { host.markReadSelected() })
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable { host.clearSelection() }
                .semantics { contentDescription = "Cancel selection" },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(14.dp)) {
                val w = size.width
                drawLine(AppColors.TextSecondary, Offset(0f, 0f), Offset(w, w), 2.dp.toPx(), StrokeCap.Round)
                drawLine(AppColors.TextSecondary, Offset(w, 0f), Offset(0f, w), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun ToolChip(
    label: String,
    filled: Boolean = false,
    onClick: () -> Unit,
    icon: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .height(34.dp)
            .clip(shape)
            .background(if (filled) AppColors.Orange else AppColors.SurfaceAlt)
            .border(1.dp, if (filled) AppColors.Orange else AppColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SortArrow(down: Boolean, color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val sw = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.5f, w * 0.12f), Offset(w * 0.5f, w * 0.88f), sw, StrokeCap.Round)
        if (down) {
            drawLine(color, Offset(w * 0.22f, w * 0.60f), Offset(w * 0.5f, w * 0.88f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.78f, w * 0.60f), Offset(w * 0.5f, w * 0.88f), sw, StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.22f, w * 0.40f), Offset(w * 0.5f, w * 0.12f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.78f, w * 0.40f), Offset(w * 0.5f, w * 0.12f), sw, StrokeCap.Round)
        }
    }
}

// ============================================================================ range chips

@Composable
private fun RangeChips(host: ChapterListHost, m: ChapterModel, desc: Boolean) {
    val starts = (0 until m.items.size step m.rangeSize).toList()
    val ordered = if (desc) starts.asReversed() else starts
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ordered.forEach { start ->
            val end = minOf(start + m.rangeSize, m.items.size) - 1
            val selected = start + 1 == m.currentStart
            val shape = RoundedCornerShape(20.dp)
            val bg by animateColorAsState(if (selected) AppColors.Orange else AppColors.SurfaceAlt, tween(160), label = "chip")
            Box(
                Modifier
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, shape)
                    .clickable { host.selectRangeAt(start + 1) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    "Ch. ${m.items[start].number} - ${m.items[end].number}",
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

// ============================================================================ list rows

@Composable
private fun ChapterRows(
    host: ChapterListHost,
    m: ChapterModel,
    shown: List<ChapterItem>,
    selected: Set<Int>,
    tracker: Map<String, Float>,
    flashIndex: Int?
) {
    val haptic = LocalHapticFeedback.current
    val selecting = selected.isNotEmpty()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { item ->
            val isSelected = item.index in selected
            val flash by animateFloatAsState(
                if (flashIndex == item.index) 0.30f else 0f, tween(500), label = "flash"
            )
            val shape = RoundedCornerShape(16.dp)
            val dl = downloadState(m, item, tracker)
            Row(
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { host.rowCoords[item.index] = it }
                    .clip(shape)
                    .background(AppColors.Surface)
                    .background(AppColors.Orange.copy(alpha = if (isSelected) 0.14f else flash))
                    .border(
                        1.dp,
                        when {
                            isSelected -> AppColors.Orange
                            item.isContinue -> AppColors.Orange.copy(alpha = 0.55f)
                            else -> AppColors.Stroke
                        },
                        shape
                    )
                    .combinedClickable(
                        onClick = { host.onItemClick(item.index) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            host.onItemLongClick(item.index)
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LeadingMark(item, selecting, isSelected)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Chapter ${item.number}",
                        color = if (item.read) AppColors.TextSecondary else AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        when {
                            item.isContinue -> "Continue here"
                            item.read -> "Read"
                            else -> "Unread"
                        },
                        color = if (item.isContinue) AppColors.Orange else AppColors.TextMuted,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (item.isContinue) FontWeight.Bold else FontWeight.Medium
                    )
                }
                if (m.canDownload && !selecting) {
                    DownloadButton(dl) { host.downloadOne(item.index) }
                }
            }
        }
    }
}

@Composable
private fun LeadingMark(item: ChapterItem, selecting: Boolean, isSelected: Boolean) {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val c = Offset(w / 2, w / 2)
        when {
            selecting -> {
                if (isSelected) {
                    drawCircle(AppColors.Orange)
                    drawCheck(Color.White, w)
                } else {
                    drawCircle(Color(0xFF555555), radius = w / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()))
                }
            }
            item.isContinue -> {
                drawCircle(AppColors.Orange)
                val p = Path().apply {
                    moveTo(w * 0.42f, w * 0.30f); lineTo(w * 0.72f, w * 0.50f)
                    lineTo(w * 0.42f, w * 0.70f); close()
                }
                drawPath(p, Color.White)
            }
            item.read -> {
                drawCircle(AppColors.Orange.copy(alpha = 0.18f), center = c)
                drawCheck(AppColors.Orange, w)
            }
            else -> drawCircle(AppColors.TextMuted.copy(alpha = 0.7f), radius = w / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
    }
}

private fun DrawScope.drawCheck(color: Color, w: Float) {
    val sw = w * 0.09f
    drawLine(color, Offset(w * 0.28f, w * 0.52f), Offset(w * 0.44f, w * 0.68f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.44f, w * 0.68f), Offset(w * 0.74f, w * 0.34f), sw, StrokeCap.Round)
}

// ============================================================================ download button

@Composable
private fun DownloadButton(state: Dl, onClick: () -> Unit) {
    val desc = when (state) {
        Dl.None -> "Download chapter"
        Dl.Queued -> "Queued for download"
        is Dl.Progress -> "Downloading, ${(state.fraction * 100).toInt()} percent"
        Dl.Done -> "Downloaded"
    }
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc; role = Role.Button },
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            Dl.None -> Canvas(Modifier.size(22.dp)) {
                val w = size.width
                val sw = 2.2.dp.toPx()
                drawLine(AppColors.Orange, Offset(w * 0.5f, w * 0.14f), Offset(w * 0.5f, w * 0.68f), sw, StrokeCap.Round)
                drawLine(AppColors.Orange, Offset(w * 0.26f, w * 0.46f), Offset(w * 0.5f, w * 0.70f), sw, StrokeCap.Round)
                drawLine(AppColors.Orange, Offset(w * 0.74f, w * 0.46f), Offset(w * 0.5f, w * 0.70f), sw, StrokeCap.Round)
                drawLine(AppColors.Orange, Offset(w * 0.22f, w * 0.86f), Offset(w * 0.78f, w * 0.86f), sw, StrokeCap.Round)
            }
            Dl.Queued -> QueuedSpinner()
            is Dl.Progress -> ProgressRing(state.fraction)
            Dl.Done -> Canvas(Modifier.size(24.dp)) {
                drawCircle(AppColors.Success.copy(alpha = 0.18f))
                drawCheck(AppColors.Success, size.width)
            }
        }
    }
}

@Composable
private fun QueuedSpinner() {
    val transition = rememberInfiniteTransition(label = "queued")
    val angle by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "angle"
    )
    Canvas(Modifier.size(24.dp)) {
        val sw = 2.4.dp.toPx()
        val inset = sw / 2
        drawArc(
            AppColors.Orange, startAngle = angle, sweepAngle = 110f, useCenter = false,
            topLeft = Offset(inset, inset), size = Size(size.width - sw, size.height - sw),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun ProgressRing(fraction: Float) {
    val animated by animateFloatAsState(fraction, tween(250), label = "progress")
    Canvas(Modifier.size(24.dp)) {
        val sw = 2.6.dp.toPx()
        val inset = sw / 2
        val arcSize = Size(size.width - sw, size.height - sw)
        drawArc(
            AppColors.Stroke, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw)
        )
        drawArc(
            AppColors.Orange, -90f, 360f * animated.coerceAtLeast(0.03f), false,
            Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round)
        )
    }
}

// ============================================================================ grid

@Composable
private fun ChapterGrid(
    host: ChapterListHost,
    m: ChapterModel,
    shown: List<ChapterItem>,
    selected: Set<Int>,
    tracker: Map<String, Float>,
    flashIndex: Int?
) {
    val columns = 4
    // Fixed slots per row, each taking an equal share of the width: always 4 columns on any
    // screen, and the last row keeps its cells the same size (empty slots just stay empty).
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.chunked(columns).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { item ->
                    GridCell(Modifier.weight(1f), host, m, item, selected, tracker, flashIndex)
                }
                repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun GridCell(
    modifier: Modifier,
    host: ChapterListHost,
    m: ChapterModel,
    item: ChapterItem,
    selected: Set<Int>,
    tracker: Map<String, Float>,
    flashIndex: Int?
) {
    val haptic = LocalHapticFeedback.current
    val selecting = selected.isNotEmpty()
    val isSelected = item.index in selected
    val flash by animateFloatAsState(
        if (flashIndex == item.index) 0.35f else 0f, tween(500), label = "flash"
    )
    val dl = downloadState(m, item, tracker)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .height(48.dp)
            .onGloballyPositioned { host.rowCoords[item.index] = it }
            .clip(shape)
            .background(if (isSelected) AppColors.Orange else AppColors.SurfaceAlt)
            .background(AppColors.Orange.copy(alpha = flash))
            .border(
                1.dp,
                when {
                    isSelected -> AppColors.Orange
                    item.isContinue -> AppColors.Orange
                    else -> AppColors.Stroke
                },
                shape
            )
            .combinedClickable(
                onClick = { host.onItemClick(item.index) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    host.onItemLongClick(item.index)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            item.number,
            color = when {
                isSelected -> Color.White
                item.read -> AppColors.Orange
                else -> AppColors.TextPrimary
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (item.isContinue) FontWeight.Black else FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        if (dl == Dl.Done && !selecting) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(6.dp)
                    .clip(CircleShape).background(AppColors.Success)
            )
        }
        when (dl) {
            is Dl.Progress -> Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(dl.fraction.coerceAtLeast(0.04f))
                    .height(3.dp).background(AppColors.Orange)
            )
            Dl.Queued -> Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                    .background(AppColors.Orange.copy(alpha = 0.35f))
            )
            else -> Unit
        }
    }
}

// ============================================================================ loading / empty

@Composable
private fun ChapterSkeleton() {
    ShimmerProvider {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { ShimmerBox(Modifier.width(112.dp).height(34.dp), RoundedCornerShape(18.dp)) }
            }
            Spacer(Modifier.height(4.dp))
            repeat(7) {
                ShimmerBox(Modifier.fillMaxWidth().height(62.dp), RoundedCornerShape(16.dp), AppColors.Surface)
            }
        }
    }
}

@Composable
private fun EmptyChapters() {
    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(
            "No chapters found for this source.\nTry another source, or use \u201CWrong title?\u201D to search again.",
            color = AppColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}
