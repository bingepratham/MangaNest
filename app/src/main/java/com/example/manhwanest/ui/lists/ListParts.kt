package com.example.manhwanest.ui.lists

import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.widget.NestedScrollView
import com.example.manhwanest.ui.theme.AppColors

/*
 * Pieces shared by the manga chapter list and the anime episode list, so both Read/Watch tabs
 * look and behave the same: toolbar chips, sort arrow, range chips, selection bar, download
 * button (idle / queued / progress / done), empty state.
 */

internal sealed interface Dl {
    data object None : Dl
    data object Queued : Dl
    data class Progress(val fraction: Float) : Dl
    data object Done : Dl
}

@Composable
internal fun ToolChip(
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
internal fun SortArrow(down: Boolean, color: Color) {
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

internal fun DrawScope.drawCheck(color: Color, w: Float) {
    val sw = w * 0.09f
    drawLine(color, Offset(w * 0.28f, w * 0.52f), Offset(w * 0.44f, w * 0.68f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.44f, w * 0.68f), Offset(w * 0.74f, w * 0.34f), sw, StrokeCap.Round)
}

@Composable
internal fun DownloadButton(state: Dl, onClick: () -> Unit) {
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
internal fun QueuedSpinner() {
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
internal fun ProgressRing(fraction: Float) {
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

/** One horizontal row of range chips. [starts] are 0-based indexes, in display order. */
@Composable
internal fun RangeChipsRow(
    starts: List<Int>,
    label: (Int) -> String,
    selectedStart: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        starts.forEach { start ->
            val selected = start == selectedStart
            val shape = RoundedCornerShape(20.dp)
            val bg by animateColorAsState(
                if (selected) AppColors.Orange else AppColors.SurfaceAlt, tween(160), label = "chip"
            )
            Box(
                Modifier
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, shape)
                    .clickable { onSelect(start) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    label(start),
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

internal class BarAction(
    val label: String,
    val filled: Boolean,
    val icon: Int? = null,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

/** "N selected" with action buttons and a close X, shown while multi-selecting. */
@Composable
internal fun SelectionBar(count: Int, actions: List<BarAction>, onClose: () -> Unit) {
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
        actions.forEach {
            if (it.icon != null) BarIcon(it, it.icon)
            else ToolChip(it.label, filled = it.filled, onClick = it.onClick)
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose)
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

/** Round icon button: solid orange when filled, outlined otherwise. The label is read aloud. */
@Composable
private fun BarIcon(action: BarAction, icon: Int) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (action.filled) AppColors.Orange else AppColors.Surface)
            .border(
                1.dp,
                when {
                    action.danger -> Color(0xFFE5484D)
                    action.filled -> AppColors.Orange
                    else -> AppColors.Stroke
                },
                CircleShape
            )
            .clickable(onClick = action.onClick)
            .semantics { contentDescription = action.label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = when {
                action.danger -> Color(0xFFE5484D)
                action.filled -> AppColors.TextPrimary
                else -> AppColors.TextSecondary
            }
        )
    }
}

/** Centered message with an optional Retry pill (no chapters / no episodes / load failed). */
@Composable
internal fun EmptyState(message: String, retryLabel: String? = null, onRetry: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            message,
            color = AppColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        if (retryLabel != null && onRetry != null) {
            val pill = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .clip(pill)
                    .border(1.dp, AppColors.Orange, pill)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 22.dp, vertical = 9.dp)
            ) {
                Text(
                    retryLabel,
                    color = AppColors.Orange,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Scrolls the page's NestedScrollView so the row at [coords] sits near the top. */
internal fun scrollPageToRow(host: View, coords: LayoutCoordinates) {
    var p = host.parent
    while (p != null && p !is NestedScrollView) p = p.parent
    val scroll = p as? NestedScrollView ?: return
    val loc = IntArray(2)
    scroll.getLocationInWindow(loc)
    val margin = 96 * host.resources.displayMetrics.density
    val target = scroll.scrollY + (coords.positionInWindow().y - loc[1] - margin)
    scroll.smoothScrollTo(0, target.toInt().coerceAtLeast(0))
}
