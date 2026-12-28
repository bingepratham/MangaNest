@file:OptIn(ExperimentalLayoutApi::class)

package com.example.manhwanest.ui.search

import com.example.manhwanest.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.manhwanest.MediaParser
import com.example.manhwanest.ui.theme.AppColors

/** The Filters bottom sheet: format, status, year and genre in one place, applied together. */
@Composable
internal fun FiltersContent(host: SearchHost, close: (() -> Unit) -> Unit) {
    var format by remember { mutableStateOf(host.format.value) }
    var status by remember { mutableStateOf(host.status.value) }
    var period by remember { mutableStateOf(host.period.value) }
    var genre by remember { mutableStateOf(host.genre.value) }
    val genres by host.genres
    val type = host.type.value
    val formats = if (type == MediaParser.ANIME) AnimeFormats else MangaFormats

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.filter_title), modifier = Modifier.weight(1f),
                color = AppColors.TextPrimary, style = MaterialTheme.typography.titleMedium
            )
            TextButton(onClick = { format = null; status = null; period = null; genre = null }) {
                Text(stringResource(R.string.filter_reset), color = AppColors.Orange, fontWeight = FontWeight.Bold)
            }
        }

        if (type != null) {
            Section(stringResource(R.string.filter_format))
            Choices(formats, format) { format = it }
        } else {
            Text(
                stringResource(R.string.filter_pick_type),
                modifier = Modifier.padding(top = 6.dp),
                color = AppColors.TextMuted,
                style = MaterialTheme.typography.labelMedium
            )
        }

        Section(stringResource(R.string.filter_status))
        Choices(Statuses, status) { status = it }

        Section(stringResource(R.string.filter_year))
        Choices(periodChoices(), period) { period = it }

        Section(stringResource(R.string.filter_genre))
        if (genres.isEmpty()) {
            Text("Loading genres\u2026", color = AppColors.TextMuted, style = MaterialTheme.typography.labelMedium)
        } else {
            Choices(genres.map { it to it }, genre) { genre = it }
        }

        Spacer(Modifier.height(22.dp))
        Button(
            onClick = {
                val f = format
                val s = status
                val p = period
                val g = genre
                close { host.applyFilters(f, s, p, g) }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.Orange, contentColor = AppColors.TextPrimary)
        ) { Text(stringResource(R.string.filter_show), fontWeight = FontWeight.Black, fontSize = 16.sp) }
    }
}

/** This year and the five before it, then the decades. Values are AniList date patterns. */
private fun periodChoices(): List<Pair<String, String>> {
    val now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val years = (now downTo now - 5).map { "$it%" to it.toString() }
    val decades = listOf("201%" to "2010s", "200%" to "2000s", "199%" to "1990s", "198%" to "1980s")
    return years + decades
}

@Composable
private fun Section(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
        color = AppColors.TextMuted,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
}

/** Single choice: tap to select, tap the selected one again to clear. */
@Composable
private fun Choices(items: List<Pair<String, String>>, selected: String?, onSelect: (String?) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (key, label) ->
            val on = key == selected
            val bg by animateColorAsState(if (on) AppColors.Orange else AppColors.SurfaceAlt, tween(160), label = "choice")
            Box(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(bg)
                    .border(1.dp, if (on) AppColors.Orange else AppColors.Stroke, RoundedCornerShape(20.dp))
                    .clickable { onSelect(if (on) null else key) }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    label,
                    color = if (on) AppColors.TextPrimary else AppColors.TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}
