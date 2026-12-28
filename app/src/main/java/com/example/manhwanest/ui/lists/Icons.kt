package com.example.manhwanest.ui.lists

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors

/* Small icons and the round icon button shared by the Library and Search headers. */

@Composable
internal fun CircleIconButton(description: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(start = 6.dp)
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .background(AppColors.SurfaceAlt)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { icon() }
}

@Composable
internal fun SortIcon(color: Color = AppColors.TextPrimary) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val sw = 2.dp.toPx()
        listOf(0.26f to 0.8f, 0.5f to 0.56f, 0.74f to 0.32f).forEach { (y, x) ->
            drawLine(color, Offset(w * 0.12f, w * y), Offset(w * x, w * y), sw, StrokeCap.Round)
        }
    }
}

@Composable
internal fun GridViewIcon(color: Color = AppColors.TextPrimary) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.32f
        listOf(0.1f, 0.58f).forEach { x ->
            listOf(0.1f, 0.58f).forEach { y ->
                drawRoundRect(color, topLeft = Offset(w * x, w * y), size = Size(s, s), cornerRadius = CornerRadius(w * 0.07f))
            }
        }
    }
}

@Composable
internal fun ListViewIcon(color: Color = AppColors.TextPrimary) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val sw = 2.2.dp.toPx()
        listOf(0.24f, 0.5f, 0.76f).forEach { y ->
            drawCircle(color, radius = sw * 0.7f, center = Offset(w * 0.14f, w * y))
            drawLine(color, Offset(w * 0.3f, w * y), Offset(w * 0.9f, w * y), sw, StrokeCap.Round)
        }
    }
}

@Composable
internal fun MagnifierIcon(color: Color = AppColors.TextSecondary) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val sw = 2.dp.toPx()
        drawCircle(color, radius = w * 0.3f, center = Offset(w * 0.44f, w * 0.44f), style = Stroke(sw))
        drawLine(color, Offset(w * 0.66f, w * 0.66f), Offset(w * 0.9f, w * 0.9f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun DotsIcon() {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        listOf(0.2f, 0.5f, 0.8f).forEach { y ->
            drawCircle(AppColors.TextSecondary, radius = w * 0.09f, center = Offset(w * 0.5f, w * y))
        }
    }
}

/** Two sliders: the "Filters" icon. */
@Composable
internal fun FiltersIcon(color: Color = AppColors.TextPrimary) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val sw = 2.dp.toPx()
        drawLine(color, Offset(w * 0.08f, w * 0.3f), Offset(w * 0.92f, w * 0.3f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.08f, w * 0.7f), Offset(w * 0.92f, w * 0.7f), sw, StrokeCap.Round)
        drawCircle(color, radius = w * 0.12f, center = Offset(w * 0.34f, w * 0.3f))
        drawCircle(color, radius = w * 0.12f, center = Offset(w * 0.66f, w * 0.7f))
    }
}

/** The orange on/off switch used in the headers. */
@Composable
internal fun AppSwitch(checked: Boolean, description: String, onChange: (Boolean) -> Unit) {
    val track by androidx.compose.animation.animateColorAsState(
        if (checked) AppColors.Orange else AppColors.Stroke,
        androidx.compose.animation.core.tween(160), label = "switchTrack"
    )
    val knob by androidx.compose.animation.core.animateFloatAsState(
        if (checked) 1f else 0f, androidx.compose.animation.core.tween(160), label = "switchKnob"
    )
    val noRipple = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(interactionSource = noRipple, indication = null) { onChange(!checked) }
            .semantics { contentDescription = "$description ${if (checked) "on" else "off"}" }
            .padding(3.dp)
    ) {
        Box(
            Modifier
                .offset(x = 18.dp * knob)
                .size(20.dp)
                .clip(CircleShape)
                .background(AppColors.TextPrimary)
        )
    }
}
