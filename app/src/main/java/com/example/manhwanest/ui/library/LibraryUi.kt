@file:OptIn(ExperimentalFoundationApi::class)

package com.example.manhwanest.ui.library

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.data.LibraryEntry
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.lists.EmptyState
import com.example.manhwanest.ui.lists.CircleIconButton
import com.example.manhwanest.ui.lists.GridViewIcon
import com.example.manhwanest.ui.lists.ListViewIcon
import com.example.manhwanest.ui.lists.MagnifierIcon
import com.example.manhwanest.ui.lists.MediaGridCard
import com.example.manhwanest.ui.lists.MediaGridSkeleton
import com.example.manhwanest.ui.lists.MediaListCard
import com.example.manhwanest.ui.lists.MediaListSkeleton
import com.example.manhwanest.ui.lists.SortIcon
import com.example.manhwanest.ui.theme.AppColors

private val StatusTabs = listOf(
    "CURRENT" to "In progress",
    "PLANNING" to "Planning",
    "COMPLETED" to "Completed",
    "PAUSED" to "Paused",
    "DROPPED" to "Dropped",
    "ALL" to "All"
)

@Composable
internal fun LibraryScreen(host: LibraryHost) {
    val loggedIn by host.loggedIn
    val loading by host.loading
    val entries by host.entries
    val failed by host.failedTypes
    val type by host.typeFilter
    val status by host.status
    val query by host.query
    val sort by host.sort
    val grid by host.grid

    // filter + search + sort, recomputed only when an input changes
    val base = remember(entries, type, query) {
        val q = query.trim().lowercase()
        entries.filter { e ->
            (type == 0 || (type == 1 && !e.isAnime) || (type == 2 && e.isAnime)) &&
                (q.isEmpty() || e.manga.title.lowercase().contains(q))
        }
    }
    val counts = remember(base) { base.groupingBy { it.bucket }.eachCount() }
    val shown = remember(base, status, sort) {
        val visible = if (status == "ALL") base else base.filter { it.bucket == status }
        when (sort) {
            1 -> visible.sortedBy { it.manga.title.lowercase() }
            2 -> visible.sortedByDescending { if (it.userScore > 0) it.userScore else it.manga.score }
            else -> visible.sortedByDescending { it.updatedAt }
        }
    }

    Column(Modifier.fillMaxSize().background(AppColors.Bg)) {
        Header(host, grid)
        if (loggedIn) {
            SearchBar(query) { new ->
                // searching looks through the whole library, not just the open tab
                if (query.isBlank() && new.isNotBlank()) host.status.value = "ALL"
                host.query.value = new
            }
            Spacer(Modifier.height(10.dp))
            TypeRow(type) { host.typeFilter.intValue = it }
            Spacer(Modifier.height(10.dp))
            StatusRow(status, counts, type) { host.status.value = it }
            Spacer(Modifier.height(10.dp))
        }

        when {
            !loggedIn && !loading -> LoginPrompt(host)
            loading && entries.isEmpty() -> if (grid) MediaGridSkeleton() else MediaListSkeleton()
            shown.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val msg = when {
                    failed.isNotEmpty() && entries.isEmpty() -> "Couldn't load your library.\nPull down to try again."
                    query.isNotBlank() -> "No titles match \u201C${query.trim()}\u201D."
                    else -> "Nothing here yet."
                }
                EmptyState(
                    msg,
                    if (query.isNotBlank()) "Search AniList" else null,
                    if (query.isNotBlank()) ({ host.openSearch() }) else null
                )
            }
            grid -> LibraryGrid(host, shown)
            else -> LibraryList(host, shown)
        }
    }
}

// ============================================================================ header & filters

@Composable
private fun Header(host: LibraryHost, grid: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.p6_my_library), color = AppColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.p6_your_collection_all_in_one_place),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium
            )
        }
        CircleIconButton(stringResource(R.string.p6_downloads), onClick = { host.openDownloads() }) { DownloadIcon() }
        CircleIconButton(if (grid) stringResource(R.string.p6_show_as_list) else stringResource(R.string.p6_show_as_grid), onClick = { host.setGrid(!grid) }) {
            if (grid) ListViewIcon() else GridViewIcon()
        }
        CircleIconButton(stringResource(R.string.p6_sort), onClick = { host.pickSort() }) { SortIcon() }
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(AppColors.SurfaceAlt)
            .border(1.dp, AppColors.Stroke, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MagnifierIcon()
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    stringResource(R.string.p6_search_your_library),
                    color = AppColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = AppColors.TextPrimary),
                cursorBrush = SolidColor(AppColors.Orange),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(12.dp)) {
                    val w = size.width
                    drawLine(AppColors.TextSecondary, Offset(0f, 0f), Offset(w, w), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(AppColors.TextSecondary, Offset(w, 0f), Offset(0f, w), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun TypeRow(type: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("All", "Manga", "Anime").forEachIndexed { i, label ->
            Pill(label, type == i, solid = true) { onSelect(i) }
        }
    }
}

@Composable
private fun StatusRow(status: String, counts: Map<String, Int>, type: Int, onSelect: (String) -> Unit) {
    val current = when (type) {
        1 -> "Reading"
        2 -> "Watching"
        else -> "In progress"
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusTabs.forEach { (key, defaultLabel) ->
            val label = if (key == "CURRENT") current else defaultLabel
            val n = if (key == "ALL") counts.values.sum() else counts[key] ?: 0
            Pill("$label \u00B7 $n", status == key, solid = false) { onSelect(key) }
        }
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, solid: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val bg by animateColorAsState(
        if (selected) AppColors.Orange else if (solid) AppColors.SurfaceAlt else Color.Transparent,
        tween(160), label = "pill"
    )
    Box(
        Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

// ============================================================================ list / grid

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.LibraryList(host: LibraryHost, shown: List<LibraryEntry>) {
    LazyColumn(
        state = host.listState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(shown, key = { it.id }) { entry -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
            ListCard(host, entry)
        } }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.LibraryGrid(host: LibraryHost, shown: List<LibraryEntry>) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = host.gridState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(shown, key = { it.id }) { entry -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
            GridCard(host, entry)
        } }
    }
}

private fun progressLabel(e: LibraryEntry): String {
    val m = e.manga
    if (e.bucket == "COMPLETED") return "Completed"
    if (e.bucket == "PLANNING") return "Planned"
    val unit = if (e.isAnime) "Ep" else "Ch"
    if (m.progress < 0) return ""
    return "$unit ${m.progress}" + if (m.total > 0) " / ${m.total}" else ""
}

private fun fraction(e: LibraryEntry): Float {
    val m = e.manga
    if (e.bucket == "COMPLETED") return 1f
    if (m.total <= 0 || m.progress <= 0) return 0f
    return (m.progress.toFloat() / m.total).coerceIn(0f, 1f)
}

@Composable
private fun ListCard(host: LibraryHost, e: LibraryEntry) {
    val f = fraction(e)
    MediaListCard(
        title = e.manga.title,
        imageUrl = e.manga.imageUrl,
        meta = listOf(e.manga.typeLabel, if (e.userScore > 0) "\u2605 ${e.userScore / 10f}" else "")
            .filter { it.isNotEmpty() }.joinToString(" \u00B7 "),
        detail = progressLabel(e),
        fraction = if (f > 0f || e.bucket == "CURRENT") f else null,
        newCount = if (e.behind > 0 && e.bucket == "CURRENT") e.behind else 0,
        onClick = { host.open(e) },
        onLongClick = { host.menu(e) },
        onMenu = { host.menu(e) }
    )
}
@Composable
private fun GridCard(host: LibraryHost, e: LibraryEntry) {
    MediaGridCard(
        title = e.manga.title,
        imageUrl = e.manga.imageUrl,
        caption = progressLabel(e),
        fraction = fraction(e),
        newCount = if (e.behind > 0 && e.bucket == "CURRENT") e.behind else 0,
        onClick = { host.open(e) },
        onLongClick = { host.menu(e) }
    )
}
// ============================================================================ states

@Composable
private fun LoginPrompt(host: LibraryHost) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.Surface)
            .border(1.dp, AppColors.Stroke, RoundedCornerShape(20.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.p6_log_in_to_see_your_library),
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.p6_your_reading_and_watching_lists_come_fro),
            color = AppColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.Orange)
                .clickable { host.openLogin() }
                .padding(horizontal = 26.dp, vertical = 13.dp)
        ) {
            Text(stringResource(R.string.p6_log_in_with_anilist), color = AppColors.TextPrimary, fontWeight = FontWeight.Black)
        }
    }
}

// ============================================================================ icons

@Composable
private fun DownloadIcon() {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val sw = 2.dp.toPx()
        val c = AppColors.TextPrimary
        drawLine(c, Offset(w * 0.5f, w * 0.12f), Offset(w * 0.5f, w * 0.64f), sw, StrokeCap.Round)
        drawLine(c, Offset(w * 0.28f, w * 0.44f), Offset(w * 0.5f, w * 0.66f), sw, StrokeCap.Round)
        drawLine(c, Offset(w * 0.72f, w * 0.44f), Offset(w * 0.5f, w * 0.66f), sw, StrokeCap.Round)
        drawLine(c, Offset(w * 0.2f, w * 0.86f), Offset(w * 0.8f, w * 0.86f), sw, StrokeCap.Round)
    }
}

