package com.example.manhwanest.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors

private val StillShimmer: State<Float> = mutableStateOf(0f)
private val LocalShimmerProgress = compositionLocalOf { StillShimmer }

/**
 * Runs ONE animation clock for every placeholder inside [content], so all boxes sweep in sync
 * and only one infinite animation exists per skeleton. Remove the skeleton from the tree
 * (do not just hide it) and the animation stops with it.
 */
@Composable
fun ShimmerProvider(durationMillis: Int = 1300, content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )
    CompositionLocalProvider(LocalShimmerProgress provides progress, content = content)
}

/**
 * Paints [base] with a soft highlight band sweeping left to right.
 * The animated value is only read while drawing, so it never triggers recomposition.
 */
fun Modifier.shimmer(base: Color = AppColors.SkeletonBase): Modifier = composed {
    val progress = LocalShimmerProgress.current
    val highlight = remember(base) { lerp(base, Color.White, 0.10f) }
    drawWithCache {
        val band = size.width * 0.6f
        val clear = highlight.copy(alpha = 0f)
        onDrawBehind {
            drawRect(base)
            val x = -band + (size.width + band) * progress.value
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(clear, highlight, clear),
                    startX = x,
                    endX = x + band
                )
            )
        }
    }
}

/** A rounded placeholder block. */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    base: Color = AppColors.SkeletonBase
) {
    Box(modifier = modifier.clip(shape).shimmer(base))
}
