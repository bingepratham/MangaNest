@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.manhwanest.ui.editor

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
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

private val FieldBorder = AppColors.Stroke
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
                    .background(AppColors.Stroke)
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
    var moreOpen by remember { mutableStateOf(initial.notes.isNotEmpty() || initial.repeat > 0 || initial.isPrivate) }
    var picking by remember { mutableStateOf<String?>(null) }     // "start" | "end"

    fun choose(option: String) {
        status = option
        val api = ListStatus.toApi(option)
        // like AniList: finishing means all of it, and dates fill in
        if (api == "COMPLETED") {
            if (total > 0) progress = total
            if (completed == null) completed = today()
        }
        if ((api == "CURRENT" || api == "COMPLETED") && started == null) started = today()
    }

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(
                if (req.exists) "EDIT ENTRY" else "ADD TO LIST",
                color = AppColors.Orange, style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black, letterSpacing = 1.5.sp
            )
            Text(
                req.mediaTitle?.takeIf { it.isNotBlank() } ?: "This title",
                color = AppColors.TextPrimary, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }

        // ------------------------------------------------------------ status pills
        statuses.chunked(3).let { rows ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { option ->
                            Pill(option, option == status, Modifier.weight(1f)) { choose(option) }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------ progress
        Section {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Caption(if (anime) "Episodes watched" else "Chapters read")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = progress.toString(),
                            onValueChange = { text ->
                                progress = clampProgress(text.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineMedium.copy(color = AppColors.TextPrimary),
                            cursorBrush = SolidColor(AppColors.Orange),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(IntrinsicSize.Min).widthIn(min = 16.dp)
                        )
                        Text(
                            " / ${if (total > 0) total.toString() else "?"}",
                            color = AppColors.TextSecondary, style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
                RoundStep("\u2212", "Decrease progress", progress > 0) { progress = clampProgress(progress - 1) }
                Spacer(Modifier.width(10.dp))
                RoundStep("+", "Increase progress", total == 0 || progress < total) {
                    progress = clampProgress(progress + 1)
                }
            }
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { progress.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(5.dp).clip(CircleShape),
                    color = AppColors.Orange, trackColor = AppColors.Stroke
                )
            }
        }

        // ------------------------------------------------------------ score (never above 10)
        Section {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(stringResource(R.string.editor_score), Modifier.weight(1f))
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
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        color = AppColors.Orange, textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(AppColors.Orange),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(48.dp),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterEnd) {
                            if (scoreText.isEmpty()) {
                                Text("\u2014", color = AppColors.TextMuted, style = MaterialTheme.typography.titleLarge)
                            }
                            field()
                        }
                    }
                )
                Text(" / 10", color = AppColors.TextSecondary, style = MaterialTheme.typography.titleMedium)
            }
            Slider(
                value = scoreText.toFloatOrNull()?.coerceIn(0f, 10f) ?: 0f,
                onValueChange = { value ->
                    val raw = (value * 2).roundToInt() * 5      // half-point steps; type for finer
                    scoreText = if (raw == 0) "" else formatScore(raw)
                    scoreCapped = false
                },
                valueRange = 0f..10f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Orange,
                    activeTrackColor = AppColors.Orange,
                    inactiveTrackColor = AppColors.Stroke
                )
            )
            if (scoreCapped) {
                Text(stringResource(R.string.editor_max), color = AppColors.Danger, style = MaterialTheme.typography.labelMedium)
            }
        }

        // ------------------------------------------------------------ dates
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DateTile(stringResource(R.string.editor_started), started, Modifier.weight(1f)) { picking = "start" }
            DateTile(stringResource(R.string.editor_finished), completed, Modifier.weight(1f)) { picking = "end" }
        }

        // ------------------------------------------------------------ more
        Section {
            Row(
                Modifier.fillMaxWidth().clickable { moreOpen = !moreOpen }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.editor_more), Modifier.weight(1f), color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                Text(if (moreOpen) "Hide" else "Show", color = AppColors.Orange, fontWeight = FontWeight.Bold)
            }
            AnimatedVisibility(
                visible = moreOpen,
                enter = expandVertically(tween(180)) + fadeIn(tween(140)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(100))
            ) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (anime) "Total rewatches" else "Total rereads",
                            Modifier.weight(1f), color = AppColors.TextPrimary
                        )
                        RoundStep("\u2212", "Fewer repeats", repeatCount > 0) { repeatCount -= 1 }
                        Text(
                            repeatCount.toString(), Modifier.width(40.dp), color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Black, textAlign = TextAlign.Center
                        )
                        RoundStep("+", "More repeats", repeatCount < 99) { repeatCount += 1 }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.editor_private), Modifier.weight(1f), color = AppColors.TextPrimary)
                        Switch(
                            checked = isPrivate,
                            onCheckedChange = { isPrivate = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AppColors.TextPrimary,
                                checkedTrackColor = AppColors.Orange,
                                uncheckedThumbColor = AppColors.TextSecondary,
                                uncheckedTrackColor = AppColors.Surface,
                                uncheckedBorderColor = AppColors.Stroke
                            )
                        )
                    }
                    val box = RoundedCornerShape(12.dp)
                    BasicTextField(
                        value = notes,
                        onValueChange = { notes = it.take(2000) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = AppColors.TextPrimary),
                        cursorBrush = SolidColor(AppColors.Orange),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp)
                            .clip(box).background(AppColors.Surface)
                            .border(1.dp, AppColors.Stroke, box).padding(12.dp),
                        decorationBox = { field ->
                            Box {
                                if (notes.isEmpty()) Text("Add a note\u2026", color = AppColors.TextMuted)
                                field()
                            }
                        }
                    )
                }
            }
        }

        // ------------------------------------------------------------ remove / save
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (req.exists) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(AppColors.SurfaceAlt)
                        .border(1.dp, AppColors.Danger, CircleShape)
                        .clickable {
                            // ask first; the sheet stays open until the removal is confirmed
                            Sheets.confirm(
                                context, "Remove from your list?",
                                "${req.mediaTitle ?: "This title"} will be removed from your AniList.",
                                "Remove", true,
                                Runnable { close { req.onRemove() } }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_bin), "Remove from list", tint = AppColors.Danger)
                }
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
                modifier = Modifier.weight(1f).height(52.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Orange, contentColor = AppColors.TextPrimary
                )
            ) { Text(stringResource(R.string.editor_save), fontWeight = FontWeight.Black, fontSize = 16.sp) }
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

@Composable
private fun Section(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(Radii.card).background(AppColors.SurfaceAlt).padding(14.dp),
        content = content
    )
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Pill(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.minimumInteractiveComponentSize().height(40.dp).clip(CircleShape)
            .background(if (selected) AppColors.Orange else AppColors.SurfaceAlt)
            .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, maxLines = 1, color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun RoundStep(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.minimumInteractiveComponentSize().size(40.dp).clip(CircleShape).background(AppColors.Surface)
            .border(1.dp, AppColors.Stroke, CircleShape)
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(
            symbol, color = if (enabled) AppColors.TextPrimary else AppColors.TextMuted,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

@Composable
private fun DateTile(label: String, value: FuzzyDate?, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(Radii.card).background(AppColors.SurfaceAlt).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(20.dp),
            tint = if (value != null) AppColors.Orange else AppColors.TextSecondary
        )
        Column(Modifier.padding(start = 10.dp)) {
            Caption(label)
            Text(
                if (value != null) "${value.day} ${Months[(value.month - 1).coerceIn(0, 11)]} ${value.year}"
                else "Not set",
                color = if (value != null) AppColors.TextPrimary else AppColors.TextMuted,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1
            )
        }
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
        selectedYearContentColor = AppColors.TextPrimary,
        selectedYearContainerColor = AppColors.Orange,
        dayContentColor = AppColors.TextPrimary,
        selectedDayContentColor = AppColors.TextPrimary,
        selectedDayContainerColor = AppColors.Orange,
        todayContentColor = AppColors.Orange,
        todayDateBorderColor = AppColors.Orange
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(state.selectedDateMillis?.let { fromUtcMillis(it) }) }) {
                Text(stringResource(R.string.editor_ok), color = AppColors.Orange, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick(null) }) {
                    Text(stringResource(R.string.editor_clear), color = AppColors.Danger, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.editor_cancel), color = AppColors.TextSecondary, fontWeight = FontWeight.Medium)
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
