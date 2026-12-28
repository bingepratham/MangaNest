@file:OptIn(ExperimentalLayoutApi::class)

package com.example.manhwanest.ui.sheets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.manhwanest.ui.theme.AppColors

private val MangaStatuses = listOf("Planning", "Reading", "Completed", "Re-reading", "Paused", "Dropped")
private val AnimeStatuses = listOf("Planning", "Watching", "Completed", "Re-watching", "Paused", "Dropped")

/** The list-entry editor card: status chips, a progress stepper with the total, and a 1-10 score. */
@Composable
internal fun ListEditorContent(spec: EditorSpec, close: (() -> Unit) -> Unit) {
    val statuses = if (spec.anime) AnimeStatuses else MangaStatuses
    val startStatus = statuses.firstOrNull { it.equals(spec.status, ignoreCase = true) } ?: "Planning"
    val total = spec.total

    fun clamp(v: Int) = if (total > 0) v.coerceIn(0, total) else v.coerceAtLeast(0)

    var status by remember { mutableStateOf(startStatus) }
    var progress by remember { mutableIntStateOf(clamp(spec.progress)) }
    var score by remember { mutableIntStateOf(spec.score.coerceIn(0, 10)) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
    ) {
        Text("Edit list entry", color = AppColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
        if (!spec.mediaTitle.isNullOrBlank()) {
            Text(
                spec.mediaTitle,
                modifier = Modifier.padding(top = 2.dp),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // ---------------------------------------------------------------- status
        Label("Status")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            statuses.forEach { option ->
                val selected = option == status
                val bg by animateColorAsState(
                    if (selected) AppColors.Orange else AppColors.SurfaceAlt, tween(160), label = "status"
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(bg)
                        .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, RoundedCornerShape(20.dp))
                        .clickable {
                            status = option
                            // finishing a series means all of it, like on AniList
                            if (option == "Completed" && total > 0) progress = total
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        option,
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // ---------------------------------------------------------------- progress
        Label(if (spec.anime) "Episodes watched" else "Chapters read")
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton(minus = true, enabled = progress > 0) { progress = clamp(progress - 1) }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Bottom
            ) {
                BasicTextField(
                    value = progress.toString(),
                    onValueChange = { text ->
                        progress = clamp(text.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = AppColors.TextPrimary, textAlign = TextAlign.End, fontSize = 28.sp
                    ),
                    cursorBrush = SolidColor(AppColors.Orange),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(76.dp)
                )
                Text(
                    if (total > 0) " / $total" else " / ?",
                    modifier = Modifier.padding(bottom = 4.dp),
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            StepButton(minus = false, enabled = total == 0 || progress < total) { progress = clamp(progress + 1) }
        }
        if (total > 0) {
            val fraction by animateFloatAsState(progress.toFloat() / total, tween(200), label = "bar")
            Box(
                Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(AppColors.Stroke)
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp)
                        .background(AppColors.Orange)
                )
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniChip("Finish") { progress = total }
                MiniChip("Reset") { progress = 0 }
            }
        }

        // ---------------------------------------------------------------- score
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "SCORE",
                modifier = Modifier.weight(1f),
                color = AppColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Text(
                if (score == 0) "Not scored" else "$score / 10",
                color = if (score == 0) AppColors.TextMuted else AppColors.Orange,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1..5, 6..10).forEach { range ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    range.forEach { n ->
                        val selected = n == score
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AppColors.Orange else AppColors.SurfaceAlt)
                                .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, RoundedCornerShape(12.dp))
                                .clickable { score = if (selected) 0 else n }   // tap again to clear
                                .semantics { contentDescription = "Score $n" },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$n",
                                color = AppColors.TextPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Black else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- actions
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                status = startStatus
                progress = clamp(spec.progress)
                score = spec.score.coerceIn(0, 10)
            }) { Text("Undo edits", color = AppColors.Orange, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = { close { } },
                modifier = Modifier.height(48.dp).width(96.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AppColors.Stroke),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary)
            ) { Text("Cancel", fontWeight = FontWeight.Medium) }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = {
                    val out = status
                    val outProgress = progress.toString()
                    val outScore = if (score == 0) "" else score.toString()
                    close { spec.onSave.onSave(out, outProgress, outScore) }
                },
                modifier = Modifier.height(48.dp).width(104.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Orange, contentColor = AppColors.TextPrimary)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
        color = AppColors.TextMuted,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
}

@Composable
private fun StepButton(minus: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(AppColors.SurfaceAlt)
            .border(1.dp, AppColors.Stroke, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = if (minus) "Decrease" else "Increase" },
        contentAlignment = Alignment.Center
    ) {
        val tint = if (enabled) AppColors.TextPrimary else AppColors.TextMuted
        Canvas(Modifier.size(16.dp)) {
            val w = size.width
            val sw = 2.2.dp.toPx()
            drawLine(tint, Offset(w * 0.1f, w * 0.5f), Offset(w * 0.9f, w * 0.5f), sw, StrokeCap.Round)
            if (!minus) drawLine(tint, Offset(w * 0.5f, w * 0.1f), Offset(w * 0.5f, w * 0.9f), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun MiniChip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .clip(shape)
            .background(AppColors.SurfaceAlt)
            .border(1.dp, AppColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
    }
}
