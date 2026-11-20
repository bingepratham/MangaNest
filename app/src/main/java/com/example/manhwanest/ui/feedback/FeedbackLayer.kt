package com.example.manhwanest.ui.feedback

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private class LastMessage { var last: FeedbackMessage? = null }

/**
 * Full-screen transparent layer that draws one feedback card at the bottom.
 * Latest message wins. Slides up with a spring, swipe left/right to dismiss.
 * Touches outside the card fall through to the screen underneath.
 */
@Composable
internal fun FeedbackLayer(
    message: FeedbackMessage?,
    bottomOffsetPx: Int,
    onDismiss: (Long) -> Unit
) {
    val density = LocalDensity.current
    // remember the last message so the card keeps its content while sliding out
    val holder = remember { LastMessage() }
    if (message != null) holder.last = message

    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = with(density) { bottomOffsetPx.toDp() } + 12.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                initialOffsetY = { it + 80 }
            ) + fadeIn(tween(140)),
            exit = slideOutVertically(tween(180), targetOffsetY = { it / 2 }) + fadeOut(tween(150))
        ) {
            holder.last?.let { m ->
                key(m.id) { FeedbackCard(m, onDismiss) }
            }
        }
    }
}

@Composable
private fun FeedbackCard(m: FeedbackMessage, onDismiss: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(m.id) {
        delay(m.durationMs)
        onDismiss(m.id)
    }

    val accent = when (m.kind) {
        FeedbackKind.SUCCESS -> AppColors.Success
        FeedbackKind.ERROR -> AppColors.Danger
        FeedbackKind.INFO -> AppColors.Orange
    }

    Surface(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .graphicsLayer { alpha = 1f - (abs(offsetX.value) / size.width).coerceIn(0f, 1f) * 0.85f }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    scope.launch { offsetX.snapTo(offsetX.value + delta) }
                },
                onDragStopped = { velocity ->
                    if (abs(offsetX.value) > 140f || abs(velocity) > 1400f) {
                        val dir = if (offsetX.value != 0f) Math.signum(offsetX.value)
                        else Math.signum(velocity)
                        offsetX.animateTo(dir * 900f, tween(140))
                        onDismiss(m.id)
                    } else {
                        offsetX.animateTo(0f, spring(dampingRatio = 0.7f))
                    }
                }
            )
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = AppColors.SurfaceAlt,
        border = BorderStroke(1.dp, AppColors.Stroke),
        shadowElevation = 10.dp
    ) {
        Row(
            Modifier.padding(
                start = 14.dp,
                end = if (m.actionLabel != null) 6.dp else 14.dp,
                top = if (m.actionLabel != null) 4.dp else 13.dp,
                bottom = if (m.actionLabel != null) 4.dp else 13.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusIcon(m.kind, accent)
            Text(
                text = m.text,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp),
                color = AppColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (m.actionLabel != null && m.action != null) {
                TextButton(
                    onClick = {
                        m.action.invoke()
                        onDismiss(m.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = AppColors.Orange)
                ) {
                    Text(m.actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Small round icon drawn with paths so no icon library is needed. */
@Composable
private fun StatusIcon(kind: FeedbackKind, accent: Color) {
    Canvas(Modifier.size(26.dp)) {
        val w = size.width
        drawCircle(accent.copy(alpha = 0.18f))
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(accent, Offset(w * x1, w * y1), Offset(w * x2, w * y2), stroke.width, StrokeCap.Round)
        when (kind) {
            FeedbackKind.SUCCESS -> {
                line(0.30f, 0.52f, 0.44f, 0.66f)
                line(0.44f, 0.66f, 0.72f, 0.36f)
            }
            FeedbackKind.ERROR -> {
                line(0.35f, 0.35f, 0.65f, 0.65f)
                line(0.65f, 0.35f, 0.35f, 0.65f)
            }
            FeedbackKind.INFO -> {
                drawCircle(accent, radius = w * 0.06f, center = Offset(w * 0.5f, w * 0.32f))
                line(0.5f, 0.46f, 0.5f, 0.70f)
            }
        }
    }
}
