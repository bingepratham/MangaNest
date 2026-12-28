@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.manhwanest.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.Radii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shows one spec as a centered popup card (not a bottom sheet, not a system AlertDialog):
 * dimmed backdrop fades in, the card springs up from 88% size, and both reverse on close.
 * Tap outside or press back to dismiss (unless the spec is not cancelable).
 */
@Composable
internal fun SheetRoot(spec: SheetSpec, dismissRequested: Boolean, onClosed: () -> Unit) {
    val cancelable = when (spec) {
        is AlertSpec -> spec.cancelable
        is LoadingSpec -> spec.onCancel != null
        else -> true
    }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    // play the exit animation first, then clear the card and run the follow-up (navigation, saving...)
    val close: (() -> Unit) -> Unit = { after ->
        if (!closing) {
            closing = true
            visible.targetState = false
            scope.launch {
                withTimeoutOrNull(600) { snapshotFlow { visible.isIdle && !visible.currentState }.first { it } }
                onClosed()
                after()
            }
        }
    }

    // programmatic close (e.g. the work behind a loading card finished)
    LaunchedEffect(dismissRequested) { if (dismissRequested) close { } }

    // user-initiated close: back press or tap outside
    val userDismiss: () -> Unit = {
        if (cancelable) close { if (spec is LoadingSpec) spec.onCancel?.invoke() }
    }

    val scrim by animateFloatAsState(
        targetValue = if (visible.targetState) 0.66f else 0f,
        animationSpec = tween(180),
        label = "scrim"
    )
    val noRipple = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = userDismiss,
        properties = DialogProperties(
            dismissOnBackPress = cancelable,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        // we draw our own scrim so it fades together with the card
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrim))
                .clickable(interactionSource = noRipple, indication = null) { userDismiss() }
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxCardHeight = maxHeight * 0.82f
            AnimatedVisibility(
                visibleState = visible,
                enter = scaleIn(
                    initialScale = 0.88f,
                    animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f)
                ) + fadeIn(tween(150)),
                exit = scaleOut(targetScale = 0.94f, animationSpec = tween(140)) + fadeOut(tween(120))
            ) {
                Surface(
                    modifier = Modifier
                        .then(
                            if (spec is LoadingSpec) Modifier.width(236.dp)
                            else Modifier.widthIn(max = 400.dp).fillMaxWidth()
                        )
                        .heightIn(max = maxCardHeight)
                        // swallow taps on the card so they don't reach the dismiss-scrim behind it
                        .clickable(interactionSource = noRipple, indication = null) { },
                    shape = RoundedCornerShape(24.dp),
                    color = AppColors.Surface,
                    contentColor = AppColors.TextPrimary,
                    border = BorderStroke(1.dp, AppColors.Stroke),
                    shadowElevation = 16.dp
                ) {
                    Column(Modifier.padding(top = 20.dp)) {
                        when (spec) {
                            is PickSpec -> PickContent(spec, close)
                            is AlertSpec -> AlertContent(spec, close)
                            is InputSpec -> InputContent(spec, close)
                            is LoadingSpec -> LoadingContent(spec)
                            is EditorSpec -> ListEditorContent(spec, close)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        color = AppColors.TextPrimary,
        style = MaterialTheme.typography.titleMedium
    )
}

// =============================== picker ===============================

@Composable
private fun PickContent(spec: PickSpec, close: (() -> Unit) -> Unit) {
    var query by remember { mutableStateOf(TextFieldValue("")) }
    val searchable = !spec.chips && spec.options.size > 25

    Column(Modifier.fillMaxWidth()) {
        SheetTitle(spec.title)
        if (searchable) {
            SheetTextField(
                value = query,
                onValueChange = { query = it },
                hint = "Jump to\u2026",
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            )
        }
        if (spec.chips) ChipsBody(spec, close) else ListBody(spec, query.text, close)
    }
}

@Composable
private fun ColumnScope.ListBody(spec: PickSpec, query: String, close: (() -> Unit) -> Unit) {
    val indices = remember(query, spec) {
        val q = query.trim()
        spec.options.indices.filter { q.isEmpty() || spec.options[it].label.contains(q, ignoreCase = true) }
    }
    // open scrolled so the current item is visible (e.g. the chapter being read)
    val start = remember(spec) {
        val at = indices.indexOf(spec.selectedIndex)
        if (at < 0) 0 else (at - 2).coerceAtLeast(0)
    }
    key(query) {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (query.isBlank()) start else 0)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            itemsIndexed(indices) { _, originalIndex ->
                OptionRow(
                    option = spec.options[originalIndex],
                    selected = originalIndex == spec.selectedIndex,
                    onClick = { close { spec.onPick.onPick(originalIndex) } }
                )
            }
        }
    }
}

@Composable
private fun OptionRow(option: SheetOption, selected: Boolean, onClick: () -> Unit) {
    val highlighted = selected || option.state == SheetOptionState.CURRENT
    val color = when {
        highlighted -> AppColors.Orange
        option.state == SheetOptionState.DIM -> AppColors.TextMuted
        else -> AppColors.TextPrimary
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (option.indicator != SheetIndicator.NONE) {
            IndicatorMark(option.indicator)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                option.label,
                color = color,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium
            )
            option.subtitle?.let {
                Text(it, color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
            }
        }
        option.badge?.let {
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.Orange.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(it, color = AppColors.Orange, style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold)
            }
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            CheckIcon(AppColors.Orange)
        }
    }
}

/** Live-status mark: spinning ring while checking, then a green / amber / red dot. */
@Composable
private fun IndicatorMark(indicator: SheetIndicator) {
    if (indicator == SheetIndicator.CHECKING) {
        val transition = rememberInfiniteTransition(label = "check")
        val angle by transition.animateFloat(
            0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "angle"
        )
        Canvas(Modifier.size(14.dp)) {
            val sw = 2.dp.toPx()
            drawArc(
                AppColors.Orange, startAngle = angle, sweepAngle = 110f, useCenter = false,
                topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        return
    }
    val color = when (indicator) {
        SheetIndicator.OK -> AppColors.Success
        SheetIndicator.WARN -> Color(0xFFFFB020)
        else -> AppColors.Danger
    }
    Canvas(Modifier.size(14.dp)) { drawCircle(color, radius = size.width * 0.36f) }
}

@Composable
private fun CheckIcon(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        drawLine(color, Offset(w * 0.18f, w * 0.52f), Offset(w * 0.40f, w * 0.74f), w * 0.10f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, w * 0.74f), Offset(w * 0.82f, w * 0.28f), w * 0.10f, StrokeCap.Round)
    }
}

@Composable
private fun ChipsBody(spec: PickSpec, close: (() -> Unit) -> Unit) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            spec.options.forEachIndexed { i, option ->
                val selected = i == spec.selectedIndex
                Box(
                    Modifier
                        .clip(Radii.chip)
                        .background(if (selected) AppColors.Orange else AppColors.SurfaceAlt)
                        .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, Radii.chip)
                        .clickable { close { spec.onPick.onPick(i) } }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        option.label,
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

// =============================== alert / confirm ===============================

@Composable
private fun AlertContent(spec: AlertSpec, close: (() -> Unit) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        Text(
            spec.title,
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium
        )
        spec.message?.let {
            Text(
                it,
                modifier = Modifier.padding(top = 8.dp),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (spec.secondaryLabel != null) {
                SheetOutlinedButton(spec.secondaryLabel, Modifier.weight(1f)) {
                    close { spec.onSecondary?.invoke() }
                }
            }
            SheetPrimaryButton(
                label = spec.primaryLabel,
                modifier = Modifier.weight(1f),
                color = if (spec.destructive) AppColors.Danger else AppColors.Orange
            ) { close { spec.onPrimary?.invoke() } }
        }
    }
}

// =============================== text input ===============================

@Composable
private fun InputContent(spec: InputSpec, close: (() -> Unit) -> Unit) {
    var value by remember {
        mutableStateOf(TextFieldValue(spec.initial, TextRange(spec.initial.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(250)
        focus.requestFocus()
        keyboard?.show()
    }
    val submit = { close { spec.onSubmit.onText(value.text) } }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
    ) {
        Text(spec.title, color = AppColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(14.dp))
        SheetTextField(
            value = value,
            onValueChange = { value = it },
            hint = spec.hint,
            modifier = Modifier.focusRequester(focus),
            imeAction = ImeAction.Done,
            onImeAction = { submit() }
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (spec.neutralLabel != null) {
                TextButton(onClick = { close { spec.onNeutral?.invoke() } }) {
                    Text(spec.neutralLabel, color = AppColors.Orange, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            SheetOutlinedButton("Cancel", Modifier.width(100.dp)) { close { } }
            Spacer(Modifier.width(10.dp))
            SheetPrimaryButton(spec.primaryLabel, Modifier.width(110.dp), AppColors.Orange) { submit() }
        }
    }
}

@Composable
private fun SheetTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Search,
    onImeAction: () -> Unit = {}
) {
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = AppColors.TextPrimary),
        cursorBrush = SolidColor(AppColors.Orange),
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onImeAction() }, onSearch = { onImeAction() }),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(AppColors.SurfaceAlt)
                    .border(1.dp, AppColors.Stroke, shape)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (value.text.isEmpty()) {
                    Text(hint, color = AppColors.TextMuted, style = MaterialTheme.typography.bodyLarge)
                }
                inner()
            }
        }
    )
}

@Composable
private fun SheetPrimaryButton(label: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = AppColors.TextPrimary)
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SheetOutlinedButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AppColors.Stroke),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary)
    ) { Text(label, fontWeight = FontWeight.Medium) }
}

// =============================== loading ===============================

@Composable
private fun LoadingContent(spec: LoadingSpec) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NestEggLoader()
        Spacer(Modifier.height(12.dp))
        Text(
            spec.message,
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * MangaNest's own loader: the splash screen's egg bouncing in its nest. The egg squashes when it
 * lands and its shadow breathes with the jump.
 */
@Composable
private fun NestEggLoader() {
    val transition = rememberInfiniteTransition(label = "egg")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "eggT"
    )
    Canvas(Modifier.size(width = 96.dp, height = 78.dp)) {
        val w = size.width
        val dp = 1.dp.toPx()
        val cx = w / 2f

        // 0 on the ground, 1 at the top of the jump
        val lift = 4f * t * (1f - t)
        val squash = if (lift < 0.14f) 0.80f + lift * 1.43f else 1f      // flatten near the ground
        val eggW = 24.dp.toPx() * (2f - squash).coerceAtMost(1.18f)
        val eggH = 30.dp.toPx() * squash
        val groundY = 58.dp.toPx()                                       // where the egg rests
        val bottom = groundY - lift * 24.dp.toPx()

        // nest: two shallow arcs, the front one tinted orange
        val nestW = 74.dp.toPx()
        val nestH = 30.dp.toPx()
        drawArc(
            AppColors.Stroke, 0f, 180f, false,
            topLeft = Offset(cx - nestW / 2f, groundY - nestH / 2f - 2 * dp),
            size = Size(nestW, nestH),
            style = Stroke(5 * dp, cap = StrokeCap.Round)
        )

        // shadow inside the nest
        val shadowScale = 1f - 0.45f * lift
        drawOval(
            Color.Black.copy(alpha = 0.45f * (1f - 0.5f * lift)),
            topLeft = Offset(cx - 15.dp.toPx() * shadowScale, groundY - 1 * dp),
            size = Size(30.dp.toPx() * shadowScale, 6.dp.toPx())
        )

        // egg
        drawOval(
            AppColors.Orange,
            topLeft = Offset(cx - eggW / 2f, bottom - eggH),
            size = Size(eggW, eggH)
        )
        drawOval(
            AppColors.TextPrimary.copy(alpha = 0.28f),
            topLeft = Offset(cx - eggW * 0.28f, bottom - eggH * 0.82f),
            size = Size(eggW * 0.22f, eggH * 0.26f)
        )

        // front lip of the nest, drawn over the egg's base
        drawArc(
            AppColors.Orange.copy(alpha = 0.55f), 20f, 140f, false,
            topLeft = Offset(cx - nestW / 2f + 4 * dp, groundY - nestH / 2f + 2 * dp),
            size = Size(nestW - 8 * dp, nestH),
            style = Stroke(4 * dp, cap = StrokeCap.Round)
        )
    }
}
