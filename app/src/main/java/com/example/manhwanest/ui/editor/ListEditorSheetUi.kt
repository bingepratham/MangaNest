@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.manhwanest.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.manhwanest.ListStatus
import com.example.manhwanest.data.FuzzyDate
import com.example.manhwanest.data.ListEntry
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.Radii
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

private val FieldBorder = Color(0xFF3F3F3F)
private val MangaStatuses = listOf("Planning", "Reading", "Completed", "Re-reading", "Paused", "Dropped")
private val AnimeStatuses = listOf("Planning", "Watching", "Completed", "Re-watching", "Paused", "Dropped")
private val Months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

// ============================================================================ the sheet

@Composable
internal fun ListEditorSheet(req: EditorRequest, onClosed: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (() -> Unit) -> Unit = { after ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onClosed()
            after()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onClosed,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AppColors.Surface,
        contentColor = AppColors.TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.6f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3A3A3A))
            )
        }
    ) {
        EditorBody(req, close)
    }
}

@Composable
private fun EditorBody(req: EditorRequest, close: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val anime = req.anime
    val total = req.total
    val statuses = if (anime) AnimeStatuses else MangaStatuses
    val initial = req.initial

    fun clampProgress(v: Int) = if (total > 0) v.coerceIn(0, total) else v.coerceAtLeast(0)

    var status by remember { mutableStateOf(ListStatus.toUi(initial.status, anime)) }
    var progress by remember { mutableIntStateOf(clampProgress(initial.progress)) }
    var scoreText by remember {
        mutableStateOf(if (initial.scoreRaw <= 0) "" else formatScore(initial.scoreRaw))
    }
    var scoreCapped by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(initial.startedAt) }
    var completed by remember { mutableStateOf(initial.completedAt) }
    var repeatCount by remember { mutableIntStateOf(initial.repeat) }
    var notes by remember { mutableStateOf(initial.notes) }
    var isPrivate by remember { mutableStateOf(initial.isPrivate) }
    var statusOpen by remember { mutableStateOf(false) }
    var otherOpen by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }     // "start" | "end"

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
    ) {
        Text("List Editor", color = AppColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
        if (!req.mediaTitle.isNullOrBlank()) {
            Text(
                req.mediaTitle, modifier = Modifier.padding(top = 2.dp),
                color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium, maxLines = 1
            )
        }
        Spacer(Modifier.height(14.dp))

        // ------------------------------------------------------------ status
        OutlinedField(
            label = "STATUS",
            borderColor = if (statusOpen) AppColors.Orange else FieldBorder,
            onClick = { statusOpen = !statusOpen }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ListIcon()
                Spacer(Modifier.width(16.dp))
                Text(
                    status.uppercase(),
                    modifier = Modifier.weight(1f),
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Chevron(open = statusOpen, color = AppColors.TextSecondary)
            }
        }
        AnimatedVisibility(
            visible = statusOpen,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(100))
        ) {
            Column(Modifier.padding(top = 6.dp)) {
                statuses.forEach { option ->
                    val selected = option == status
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AppColors.Orange.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable {
                                status = option
                                statusOpen = false
                                val api = ListStatus.toApi(option)
                                // like AniList: finishing means all of it, and dates fill in
                                if (api == "COMPLETED") {
                                    if (total > 0) progress = total
                                    if (completed == null) completed = today()
                                }
                                if ((api == "CURRENT" || api == "COMPLETED") && started == null) started = today()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            option,
                            modifier = Modifier.weight(1f),
                            color = if (selected) AppColors.Orange else AppColors.TextPrimary,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (selected) CheckMark(AppColors.Orange)
                    }
                }
            }
        }

        // ------------------------------------------------------------ progress  [field] [-1] [+1]
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedField(label = "PROGRESS", modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlusCircleIcon()
                    Spacer(Modifier.width(14.dp))
                    BasicTextField(
                        value = progress.toString(),
                        onValueChange = { text ->
                            progress = clampProgress(text.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = AppColors.TextPrimary, fontWeight = FontWeight.Black
                        ),
                        cursorBrush = SolidColor(AppColors.Orange),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "/ ${if (total > 0) total.toString() else "?"}",
                        color = AppColors.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            StepPill("\u22121", enabled = progress > 0) {
                progress = clampProgress(progress - 1)
            }
            StepPill("+1", enabled = total == 0 || progress < total) {
                progress = clampProgress(progress + 1)
            }
        }

        // ------------------------------------------------------------ score (never above 10)
        Spacer(Modifier.height(10.dp))
        val scoreFilled = scoreText.isNotEmpty()
        OutlinedField(
            label = if (scoreFilled) "SCORE" else null,
            borderColor = if (scoreCapped) AppColors.Danger else FieldBorder
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StarIcon(if (scoreFilled) AppColors.Orange else AppColors.TextSecondary)
                Spacer(Modifier.width(16.dp))
                Box(Modifier.weight(1f)) {
                    if (!scoreFilled) {
                        Text(
                            "SCORE",
                            color = AppColors.TextSecondary,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                    }
                    BasicTextField(
                        value = scoreText,
                        onValueChange = { raw ->
                            val cleaned = cleanScore(raw)
                            val v = cleaned.toFloatOrNull()
                            if (v != null && v > 10f) {
                                scoreText = "10"
                                scoreCapped = true
                            } else {
                                scoreText = cleaned
                                scoreCapped = false
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = AppColors.TextPrimary, fontWeight = FontWeight.Black
                        ),
                        cursorBrush = SolidColor(AppColors.Orange),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    if (scoreCapped) "Max 10" else "/ 10",
                    color = if (scoreCapped) AppColors.Danger else AppColors.TextSecondary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // ------------------------------------------------------------ dates
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField("STARTED AT", started, Modifier.weight(1f)) { picking = "start" }
            DateField("COMPLETED AT", completed, Modifier.weight(1f)) { picking = "end" }
        }

        // ------------------------------------------------------------ other
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { otherOpen = !otherOpen }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Other",
                modifier = Modifier.weight(1f),
                color = AppColors.Orange,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold
            )
            Chevron(open = otherOpen, color = AppColors.TextSecondary)
        }
        AnimatedVisibility(
            visible = otherOpen,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(100))
        ) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (anime) "Total rewatches" else "Total rereads",
                        modifier = Modifier.weight(1f),
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    SmallStep("\u2212", repeatCount > 0) { repeatCount = (repeatCount - 1).coerceAtLeast(0) }
                    Text(
                        repeatCount.toString(),
                        modifier = Modifier.width(36.dp),
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )
                    SmallStep("+", repeatCount < 99) { repeatCount += 1 }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Private (hide from others)",
                        modifier = Modifier.weight(1f),
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Toggle(isPrivate) { isPrivate = it }
                }
                OutlinedField(label = "NOTES") {
                    BasicTextField(
                        value = notes,
                        onValueChange = { notes = it.take(2000) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = AppColors.TextPrimary),
                        cursorBrush = SolidColor(AppColors.Orange),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                    )
                }
            }
        }

        // ------------------------------------------------------------ remove / save
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (req.exists) {
                OutlinedButton(
                    onClick = {
                        // ask first; the sheet stays open until the removal is confirmed
                        Sheets.confirm(
                            context, "Remove from your list?",
                            "${req.mediaTitle ?: "This title"} will be removed from your AniList.",
                            "Remove", true,
                            Runnable { close { req.onRemove() } }
                        )
                    },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, AppColors.Danger),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Danger)
                ) { Text("Remove", fontWeight = FontWeight.Black, fontSize = 16.sp) }
            }
            Button(
                onClick = {
                    val draft = ListEntry(
                        id = req.initial.id,
                        status = ListStatus.toApi(status),
                        progress = clampProgress(progress),
                        scoreRaw = scoreToRaw(scoreText),
                        startedAt = started,
                        completedAt = completed,
                        repeat = repeatCount,
                        notes = notes.trim(),
                        isPrivate = isPrivate
                    )
                    close { req.onSave(draft) }
                },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Orange, contentColor = Color.White)
            ) { Text("Save", fontWeight = FontWeight.Black, fontSize = 16.sp) }
        }
    }

    // ---------------------------------------------------------------- calendar popup
    picking?.let { which ->
        DatePickerCard(
            initial = if (which == "start") started else completed,
            onPick = { picked ->
                if (which == "start") started = picked else completed = picked
                picking = null
            },
            onDismiss = { picking = null }
        )
    }
}

// ============================================================================ pieces

/** An outlined field with the label sitting in the border, like the reference design. */
@Composable
private fun OutlinedField(
    label: String?,
    modifier: Modifier = Modifier,
    borderColor: Color = FieldBorder,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.padding(top = 8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .border(1.5.dp, borderColor, shape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
            content = content
        )
        if (label != null) {
            Text(
                label,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 14.dp, y = (-1).dp)
                    .background(AppColors.Surface)
                    .padding(horizontal = 4.dp),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun DateField(label: String, value: FuzzyDate?, modifier: Modifier, onClick: () -> Unit) {
    OutlinedField(
        label = if (value != null) label else null,
        modifier = modifier,
        borderColor = if (value != null) FieldBorder else FieldBorder,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CalendarIcon(if (value != null) AppColors.Orange else AppColors.TextSecondary)
            Spacer(Modifier.width(12.dp))
            Text(
                if (value != null) "${value.day} ${Months[(value.month - 1).coerceIn(0, 11)]} ${value.year}" else label,
                color = if (value != null) AppColors.TextPrimary else AppColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StepPill(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .padding(top = 8.dp)
            .size(width = 54.dp, height = 56.dp)
            .clip(shape)
            .border(1.5.dp, if (enabled) AppColors.Orange else FieldBorder, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (enabled) AppColors.Orange else AppColors.TextMuted,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Black
        )
    }
}

@Composable
private fun SmallStep(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(1.dp, if (enabled) FieldBorder else AppColors.Stroke, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (enabled) AppColors.TextPrimary else AppColors.TextMuted,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(if (checked) AppColors.Orange else Color(0xFF3A3A3A), tween(160), label = "track")
    val knob by animateFloatAsState(if (checked) 1f else 0f, tween(160), label = "knob")
    val noRipple = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(interactionSource = noRipple, indication = null) { onChange(!checked) }
            .semantics { contentDescription = if (checked) "Private on" else "Private off" }
            .padding(3.dp)
    ) {
        Box(
            Modifier
                .offset(x = (20.dp * knob))
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

// ============================================================================ calendar

@Composable
private fun DatePickerCard(initial: FuzzyDate?, onPick: (FuzzyDate?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: today()).toUtcMillis())
    val colors = DatePickerDefaults.colors(
        containerColor = AppColors.SurfaceAlt,
        titleContentColor = AppColors.TextSecondary,
        headlineContentColor = AppColors.TextPrimary,
        weekdayContentColor = AppColors.TextSecondary,
        subheadContentColor = AppColors.TextPrimary,
        navigationContentColor = AppColors.TextPrimary,
        yearContentColor = AppColors.TextPrimary,
        selectedYearContentColor = Color.White,
        selectedYearContainerColor = AppColors.Orange,
        dayContentColor = AppColors.TextPrimary,
        selectedDayContentColor = Color.White,
        selectedDayContainerColor = AppColors.Orange,
        todayContentColor = AppColors.Orange,
        todayDateBorderColor = AppColors.Orange
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(state.selectedDateMillis?.let { fromUtcMillis(it) }) }) {
                Text("OK", color = AppColors.Orange, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick(null) }) {
                    Text("Clear", color = AppColors.Danger, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = AppColors.TextSecondary, fontWeight = FontWeight.Medium)
                }
            }
        },
        shape = Radii.card,
        colors = colors
    ) {
        DatePicker(state = state, colors = colors, showModeToggle = false)
    }
}

// ---- date maths (java.util only: minSdk 24 has no java.time) ----

private fun utc(): Calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))

private fun today(): FuzzyDate {
    val c = Calendar.getInstance()          // the user's local "today"
    return FuzzyDate(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

private fun FuzzyDate.toUtcMillis(): Long = utc().apply {
    clear()
    set(year, month - 1, day, 0, 0, 0)
}.timeInMillis

private fun fromUtcMillis(ms: Long): FuzzyDate {
    val c = utc().apply { timeInMillis = ms }
    return FuzzyDate(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

// ---- score maths: the user types 0-10 (one decimal), AniList stores 0-100 ----

private fun cleanScore(raw: String): String {
    val sb = StringBuilder()
    var dot = false
    for (ch in raw) {
        when {
            ch.isDigit() -> if (!dot || sb.length - sb.indexOf(".") <= 1) sb.append(ch)
            ch == '.' && !dot && sb.isNotEmpty() -> { sb.append('.'); dot = true }
        }
    }
    return sb.toString().take(4)
}

private fun scoreToRaw(text: String): Int {
    val v = text.toFloatOrNull() ?: return 0
    return (v.coerceIn(0f, 10f) * 10f).roundToInt().coerceIn(0, 100)
}

private fun formatScore(raw: Int): String {
    val v = raw / 10f
    return if (raw % 10 == 0) (raw / 10).toString() else String.format(java.util.Locale.US, "%.1f", v)
}

// ============================================================================ icons

@Composable
private fun ListIcon() {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val sw = 2.dp.toPx()
        listOf(0.22f, 0.5f, 0.78f).forEach { y ->
            drawLine(AppColors.TextSecondary, Offset(w * 0.08f, w * y), Offset(w * 0.62f, w * y), sw, StrokeCap.Round)
        }
        val p = Path().apply {
            moveTo(w * 0.72f, w * 0.60f); lineTo(w * 0.94f, w * 0.78f); lineTo(w * 0.72f, w * 0.96f); close()
        }
        drawPath(p, AppColors.TextSecondary)
    }
}

@Composable
private fun PlusCircleIcon() {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val sw = 1.8.dp.toPx()
        drawCircle(AppColors.TextSecondary, radius = w / 2 - sw, style = Stroke(sw))
        drawLine(AppColors.TextSecondary, Offset(w * 0.5f, w * 0.28f), Offset(w * 0.5f, w * 0.72f), sw, StrokeCap.Round)
        drawLine(AppColors.TextSecondary, Offset(w * 0.28f, w * 0.5f), Offset(w * 0.72f, w * 0.5f), sw, StrokeCap.Round)
    }
}

@Composable
private fun StarIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val c = Offset(w / 2f, w * 0.54f)
        val outer = w * 0.48f
        val inner = outer * 0.42f
        val path = Path()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outer else inner
            val a = Math.toRadians((-90 + i * 36).toDouble())
            val x = c.x + (r * Math.cos(a)).toFloat()
            val y = c.y + (r * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color)
    }
}

@Composable
private fun CalendarIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val sw = 1.8.dp.toPx()
        drawRoundRect(
            color, topLeft = Offset(w * 0.1f, w * 0.18f), size = Size(w * 0.8f, w * 0.72f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f), style = Stroke(sw)
        )
        drawLine(color, Offset(w * 0.1f, w * 0.42f), Offset(w * 0.9f, w * 0.42f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, w * 0.06f), Offset(w * 0.32f, w * 0.26f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.68f, w * 0.06f), Offset(w * 0.68f, w * 0.26f), sw, StrokeCap.Round)
    }
}

@Composable
private fun Chevron(open: Boolean, color: Color) {
    val angle by animateFloatAsState(if (open) 180f else 0f, tween(180), label = "chevron")
    Canvas(Modifier.size(20.dp).rotate(angle)) {
        val w = size.width
        val p = Path().apply {
            moveTo(w * 0.2f, w * 0.38f); lineTo(w * 0.5f, w * 0.68f); lineTo(w * 0.8f, w * 0.38f)
        }
        drawPath(p, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun CheckMark(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w * 0.18f, w * 0.52f), Offset(w * 0.4f, w * 0.74f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.4f, w * 0.74f), Offset(w * 0.82f, w * 0.28f), sw, StrokeCap.Round)
    }
}
