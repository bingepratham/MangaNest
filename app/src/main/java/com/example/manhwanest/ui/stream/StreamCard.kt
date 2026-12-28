@file:OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)

package com.example.manhwanest.ui.stream

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors

private sealed class Stage {
    object Loading : Stage()
    class Options(val title: String, val labels: List<String>, val onPick: StreamCard.Pick) : Stage()
    class Failed(val message: String, val onRetry: Runnable) : Stage()
}

/**
 * One card at the bottom of the screen: a short bar with a loading "M" that stretches
 * upward to show servers, qualities or an error. [onCancel] runs if the user dismisses it.
 */
class StreamCard(private val activity: Activity, private val onCancel: Runnable) {

    fun interface Pick {
        fun pick(index: Int)
    }

    private var stage by mutableStateOf<Stage>(Stage.Loading)
    private var visible = MutableTransitionState(false)
    private var view: ComposeView? = null

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = cancel()
    }

    fun loading() = show(Stage.Loading)

    fun options(title: String, labels: Array<String>, onPick: Pick) =
        show(Stage.Options(title, labels.toList(), onPick))

    fun error(message: String, onRetry: Runnable) = show(Stage.Failed(message, onRetry))

    /** Slides the card away. */
    fun close() {
        back.isEnabled = false
        visible.targetState = false
    }

    private fun cancel() {
        onCancel.run()
        close()
    }

    private fun show(next: Stage) {
        stage = next
        if (view == null) {
            visible = MutableTransitionState(false)
            val compose = ComposeView(activity)
            compose.setContent { com.example.manhwanest.ui.theme.MangaNestTheme { Overlay() } }
            activity.findViewById<ViewGroup>(android.R.id.content).addView(
                compose,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            (activity as ComponentActivity).onBackPressedDispatcher.addCallback(back)
            view = compose
        }
        visible.targetState = true
        back.isEnabled = true
    }

    private fun remove() {
        val current = view ?: return
        view = null
        back.remove()
        (current.parent as? ViewGroup)?.removeView(current)
    }

    @Composable
    private fun Overlay() {
        LaunchedEffect(visible.isIdle, visible.currentState) {
            if (visible.isIdle && !visible.currentState && !visible.targetState) remove()
        }
        AnimatedVisibility(visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                    .clickable(remember { MutableInteractionSource() }, null) { cancel() },
                contentAlignment = Alignment.BottomCenter
            ) {
                val shape = RoundedCornerShape(22.dp)
                Box(
                    Modifier
                        .animateEnterExit(
                            enter = slideInVertically(spring(0.85f, Spring.StiffnessMediumLow)) { it },
                            exit = slideOutVertically(tween(200)) { it }
                        )
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(AppColors.Surface)
                        .border(1.dp, AppColors.Stroke, shape)
                        // Taps on the card must not fall through to the dimmed background.
                        .clickable(remember { MutableInteractionSource() }, null) {}
                ) {
                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            (fadeIn(tween(220, delayMillis = 120)) togetherWith fadeOut(tween(100)))
                                .using(SizeTransform(clip = true) { _, _ ->
                                    spring(0.82f, Spring.StiffnessMediumLow)
                                })
                        },
                        label = "stream-card"
                    ) { shown -> Body(shown) }
                }
            }
        }
    }

    @Composable
    private fun Body(shown: Stage) {
        when (shown) {
            is Stage.Loading -> Box(
                Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center
            ) { LoadingM() }

            is Stage.Options -> Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(
                    shown.title,
                    Modifier.padding(start = 4.dp, bottom = 10.dp),
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    shown.labels.forEachIndexed { index, label ->
                        val row = RoundedCornerShape(14.dp)
                        Text(
                            label,
                            Modifier.fillMaxWidth().clip(row)
                                .background(AppColors.SurfaceAlt)
                                .border(1.dp, AppColors.Stroke, row)
                                // Ignore taps on a list that is already fading out.
                                .clickable { if (stage === shown) shown.onPick.pick(index) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            is Stage.Failed -> Column(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(shown.message, color = AppColors.TextSecondary, textAlign = TextAlign.Center)
                TextButton(onClick = { shown.onRetry.run() }) {
                    Text("Retry", color = AppColors.Orange, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** An "M" outline that fills with orange from the bottom, over and over. */
@Composable
private fun LoadingM() {
    val fill by rememberInfiniteTransition(label = "m").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "m-fill"
    )
    Canvas(Modifier.size(36.dp).semantics { contentDescription = "Loading" }) {
        val w = size.width
        val h = size.height
        val m = Path().apply {
            moveTo(w * 0.14f, h * 0.84f)
            lineTo(w * 0.14f, h * 0.16f)
            lineTo(w * 0.50f, h * 0.55f)
            lineTo(w * 0.86f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.84f)
        }
        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(m, AppColors.Stroke, style = stroke)
        clipRect(top = h * (1f - fill)) { drawPath(m, AppColors.Orange, style = stroke) }
    }
}
