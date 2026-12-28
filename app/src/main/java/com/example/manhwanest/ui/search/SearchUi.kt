package com.example.manhwanest.ui.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.manhwanest.MediaParser
import com.example.manhwanest.ui.lists.AppSwitch
import com.example.manhwanest.ui.lists.CircleIconButton
import com.example.manhwanest.ui.lists.EmptyState
import com.example.manhwanest.ui.lists.FiltersIcon
import com.example.manhwanest.ui.lists.GridViewIcon
import com.example.manhwanest.ui.lists.ListViewIcon
import com.example.manhwanest.ui.lists.MagnifierIcon
import com.example.manhwanest.ui.lists.MediaGridCard
import com.example.manhwanest.ui.lists.MediaGridSkeleton
import com.example.manhwanest.ui.lists.MediaListCard
import com.example.manhwanest.ui.lists.MediaListSkeleton
import com.example.manhwanest.ui.lists.SortIcon
import com.example.manhwanest.ui.theme.AppColors

@Composable
internal fun SearchScreen(host: SearchHost) {
    val query by host.query
    val searched by host.searched
    val results by host.results
    val loading by host.loading
    val failed by host.failed
    val hasNext by host.hasNext
    val grid by host.grid

    Column(
        Modifier
            .fillMaxSize()
            .background(AppColors.Bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .imePadding()
    ) {
        TopBar(host, query)
        Spacer(Modifier.height(10.dp))
        TypeRow(host)
        Spacer(Modifier.height(10.dp))
        ControlRow(host)
        ActiveFilters(host)
        Spacer(Modifier.height(10.dp))

        when {
            !searched -> RecentPage(host)
            failed && results.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                EmptyState("Couldn't load results.\nCheck your connection.", "Retry") { host.retry() }
            }
            loading && results.isEmpty() -> if (grid) MediaGridSkeleton() else MediaListSkeleton()
            results.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                EmptyState(
                    if (query.isBlank()) "Nothing matches these filters."
                    else "No results for \u201C${query.trim()}\u201D."
                )
            }
            grid -> ResultsGrid(host, results, hasNext)
            else -> ResultsList(host, results, hasNext)
        }
    }
}

// ============================================================================ top bar

@Composable
private fun TopBar(host: SearchHost, query: String) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable { host.back() }
                .semantics { contentDescription = "Back" },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(18.dp)) {
                val w = size.width
                val sw = 2.dp.toPx()
                drawLine(AppColors.TextPrimary, Offset(w * 0.9f, w * 0.5f), Offset(w * 0.12f, w * 0.5f), sw, StrokeCap.Round)
                drawLine(AppColors.TextPrimary, Offset(w * 0.45f, w * 0.12f), Offset(w * 0.12f, w * 0.5f), sw, StrokeCap.Round)
                drawLine(AppColors.TextPrimary, Offset(w * 0.45f, w * 0.88f), Offset(w * 0.12f, w * 0.5f), sw, StrokeCap.Round)
            }
        }
        Row(
            Modifier
                .weight(1f)
                .height(50.dp)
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
                    Text("Search manga & anime\u2026", color = AppColors.TextMuted, style = MaterialTheme.typography.bodyLarge)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { host.onQueryChanged(it) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = AppColors.TextPrimary),
                    cursorBrush = SolidColor(AppColors.Orange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        host.submit()
                        keyboard?.hide()
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            if (query.isNotEmpty()) CloseDot("Clear") { host.onQueryChanged("") }
        }
    }
}

@Composable
private fun CloseDot(description: String, size: Int = 30, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(11.dp)) {
            val w = this.size.width
            drawLine(AppColors.TextSecondary, Offset(0f, 0f), Offset(w, w), 1.8.dp.toPx(), StrokeCap.Round)
            drawLine(AppColors.TextSecondary, Offset(w, 0f), Offset(0f, w), 1.8.dp.toPx(), StrokeCap.Round)
        }
    }
}

// ============================================================================ type + controls

@Composable
private fun TypeRow(host: SearchHost) {
    val type by host.type
    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("All", type == null) { host.setType(null) }
        Pill("Manga", type == MediaParser.MANGA) { host.setType(MediaParser.MANGA) }
        Pill("Anime", type == MediaParser.ANIME) { host.setType(MediaParser.ANIME) }
    }
}

/** One short row: Filters, Sort, (18+), grid/list. Everything else lives behind these. */
@Composable
private fun ControlRow(host: SearchHost) {
    val sort by host.sortIndex
    val grid by host.grid
    val adultAvailable by host.adultAvailable
    val includeAdult by host.includeAdult
    val count = host.activeFilterCount()

    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Filters button, with how many filters are on
        val active = count > 0
        val shape = RoundedCornerShape(20.dp)
        Row(
            Modifier
                .height(40.dp)
                .clip(shape)
                .background(if (active) AppColors.Orange.copy(alpha = 0.16f) else AppColors.SurfaceAlt)
                .border(1.dp, if (active) AppColors.Orange else AppColors.Stroke, shape)
                .clickable { host.openFilters() }
                .padding(horizontal = 14.dp)
                .semantics { contentDescription = "Filters" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            FiltersIcon(if (active) AppColors.OrangeLight else AppColors.TextPrimary)
            Spacer(Modifier.width(8.dp))
            Text(
                "Filters",
                color = if (active) AppColors.OrangeLight else AppColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            if (active) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(AppColors.Orange),
                    contentAlignment = Alignment.Center
                ) {
                    Text("$count", color = AppColors.TextPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                }
            }
        }
        CircleIconButton("Sort", onClick = { host.pickSort() }) {
            SortIcon(if (sort != 0) AppColors.OrangeLight else AppColors.TextPrimary)
        }
        Spacer(Modifier.weight(1f))
        if (adultAvailable) {
            Text(
                "18+", color = if (includeAdult) AppColors.OrangeLight else AppColors.TextSecondary,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black
            )
            Spacer(Modifier.width(8.dp))
            AppSwitch(includeAdult, "18+ results") { host.toggleAdult() }
        }
        CircleIconButton(if (grid) "Show as list" else "Show as grid", onClick = { host.toggleGrid() }) {
            if (grid) ListViewIcon() else GridViewIcon()
        }
    }
}

/** Only when filters are on: what they are, each removable with one tap. */
@Composable
private fun ActiveFilters(host: SearchHost) {
    val format by host.format
    val status by host.status
    val period by host.period
    val genre by host.genre
    val type by host.type
    if (host.activeFilterCount() == 0) return
    val formats = if (type == MediaParser.ANIME) AnimeFormats else MangaFormats

    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        format?.let { f ->
            ActiveChip(formats.firstOrNull { it.first == f }?.second ?: f) { host.format.value = null; host.filtersChanged() }
        }
        status?.let { s ->
            ActiveChip(Statuses.firstOrNull { it.first == s }?.second ?: s) { host.status.value = null; host.filtersChanged() }
        }
        period?.let { p -> ActiveChip(periodLabel(p)) { host.period.value = null; host.filtersChanged() } }
        genre?.let { g -> ActiveChip(g) { host.genre.value = null; host.filtersChanged() } }
    }
}

@Composable
private fun ActiveChip(label: String, onClear: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .height(30.dp)
            .clip(shape)
            .background(AppColors.Orange.copy(alpha = 0.14f))
            .border(1.dp, AppColors.Orange.copy(alpha = 0.7f), shape)
            .padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, color = AppColors.OrangeLight, style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold, maxLines = 1
        )
        CloseDot("Remove $label", 26, onClear)
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val bg by animateColorAsState(if (selected) AppColors.Orange else AppColors.SurfaceAlt, tween(160), label = "pill")
    Box(
        Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

// ============================================================================ recent searches (the only idle content)

@Composable
private fun ColumnScope.RecentPage(host: SearchHost) {
    val recents by host.recents
    if (recents.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(AppColors.SurfaceAlt),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(28.dp)) {
                        val w = size.width
                        val sw = 2.4.dp.toPx()
                        drawCircle(AppColors.TextMuted, radius = w * 0.3f, center = Offset(w * 0.44f, w * 0.44f), style = Stroke(sw))
                        drawLine(AppColors.TextMuted, Offset(w * 0.66f, w * 0.66f), Offset(w * 0.9f, w * 0.9f), sw, StrokeCap.Round)
                    }
                }
                Text(
                    "Search for manga and anime",
                    color = AppColors.TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Recent searches", modifier = Modifier.weight(1f), color = AppColors.TextPrimary,
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Black
            )
            Text(
                "Clear all",
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { host.clearRecents() }.padding(6.dp),
                color = AppColors.Orange, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(4.dp))
        recents.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clickable { host.useRecent(r) }.padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val w = size.width
                    val sw = 1.8.dp.toPx()
                    drawCircle(AppColors.TextMuted, radius = w / 2 - sw, style = Stroke(sw))
                    drawLine(AppColors.TextMuted, Offset(w / 2, w * 0.28f), Offset(w / 2, w / 2), sw, StrokeCap.Round)
                    drawLine(AppColors.TextMuted, Offset(w / 2, w / 2), Offset(w * 0.68f, w * 0.6f), sw, StrokeCap.Round)
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    r, modifier = Modifier.weight(1f), color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1
                )
                CloseDot("Remove $r", 40) { host.removeRecent(r) }
            }
        }
    }
}

// ============================================================================ results (same cards as the Library)

@Composable
private fun ColumnScope.ResultsGrid(host: SearchHost, results: List<com.example.manhwanest.Manga>, hasNext: Boolean) {
    LaunchedEffect(host.gridState, results.size, hasNext) {
        snapshotFlow { host.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (hasNext && last >= results.size - 7) host.loadMore() }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = host.gridState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(results, key = { "${it.type}-${it.id}" }) { m -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
            MediaGridCard(
                title = m.title, imageUrl = m.imageUrl, caption = m.subtitle.orEmpty(),
                fraction = null, newCount = 0, onClick = { host.open(m) }, onLongClick = null
            )
        } }
    }
}

@Composable
private fun ColumnScope.ResultsList(host: SearchHost, results: List<com.example.manhwanest.Manga>, hasNext: Boolean) {
    LaunchedEffect(host.listState, results.size, hasNext) {
        snapshotFlow { host.listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (hasNext && last >= results.size - 5) host.loadMore() }
    }
    LazyColumn(
        state = host.listState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(results, key = { "${it.type}-${it.id}" }) { m -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
            MediaListCard(
                title = m.title, imageUrl = m.imageUrl, meta = m.subtitle.orEmpty(), detail = "",
                fraction = null, newCount = 0, onClick = { host.open(m) }, onLongClick = null, onMenu = null
            )
        } }
    }
}
