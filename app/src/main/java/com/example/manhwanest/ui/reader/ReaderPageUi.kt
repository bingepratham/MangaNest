package com.example.manhwanest.ui.reader

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.MangaNestTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * The "this page failed" tile of the reader. It is added on top of a page's FrameLayout only when
 * an image fails, so pages that load fine never pay for a ComposeView.
 */
object ReaderPageUi {
    private const val TAG = "page_retry_tile"

    /** @param heightPx fixed tile height for webtoon rows, or 0 to fill the page (paged mode). */
    @JvmStatic
    fun showRetry(host: FrameLayout, pageNumber: Int, heightPx: Int, onRetry: Runnable) {
        var tile = host.findViewWithTag<ComposeView>(TAG)
        if (tile == null) {
            tile = ComposeView(host.context)
            tile.tag = TAG
            host.addView(
                tile,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    if (heightPx > 0) heightPx else ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        tile.visibility = View.VISIBLE
        tile.setContent { MangaNestTheme { PageErrorTile(pageNumber) { onRetry.run() } } }
    }

    @JvmStatic
    fun hideRetry(host: FrameLayout) {
        host.findViewWithTag<View>(TAG)?.visibility = View.GONE
    }
}

@Composable
internal fun PageErrorTile(pageNumber: Int, onRetry: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(AppColors.Bg)
            .clickable(onClick = onRetry)
            .semantics { contentDescription = "Page $pageNumber failed to load. Double tap to retry." },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RetryIcon()
            Text(
                "Couldn't load page $pageNumber",
                color = AppColors.TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold
            )
            val pill = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .clip(pill)
                    .border(1.dp, AppColors.Orange, pill)
                    .padding(horizontal = 22.dp, vertical = 9.dp)
            ) {
                Text(
                    "Tap to retry",
                    color = AppColors.Orange,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** A circular "refresh" arrow drawn with paths. */
@Composable
private fun RetryIcon() {
    Canvas(Modifier.size(48.dp)) {
        val w = size.width
        val stroke = 3.dp.toPx()
        val inset = stroke * 2
        val diameter = w - inset * 2
        val startAngle = -60f
        val sweep = 270f
        drawArc(
            AppColors.Orange, startAngle, sweep, false,
            topLeft = Offset(inset, inset), size = Size(diameter, diameter),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        // arrow head at the end of the arc, pointing along the (clockwise) direction of travel
        val end = Math.toRadians((startAngle + sweep).toDouble())
        val r = diameter / 2f
        val c = Offset(w / 2f, w / 2f)
        val p = Offset(c.x + r * cos(end).toFloat(), c.y + r * sin(end).toFloat())
        val normal = Offset(cos(end).toFloat(), sin(end).toFloat())
        val tangent = Offset(-sin(end).toFloat(), cos(end).toFloat())
        val head = 7.dp.toPx()
        val path = Path().apply {
            moveTo(p.x + tangent.x * head, p.y + tangent.y * head)
            lineTo(p.x + normal.x * head * 0.9f, p.y + normal.y * head * 0.9f)
            lineTo(p.x - normal.x * head * 0.9f, p.y - normal.y * head * 0.9f)
            close()
        }
        drawPath(path, AppColors.Orange)
    }
}
