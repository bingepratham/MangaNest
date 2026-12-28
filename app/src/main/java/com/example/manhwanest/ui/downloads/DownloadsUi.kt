package com.example.manhwanest.ui.downloads

import androidx.compose.ui.res.stringResource
import com.example.manhwanest.R
import androidx.compose.runtime.collectAsState
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.download.DownloadStorage
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.lists.EmptyState
import com.example.manhwanest.ui.lists.ToolChip
import com.example.manhwanest.ui.lists.drawCheck
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class DownloadsData(
    val manga: List<DownloadStorage.DownloadItem>,
    val anime: List<DownloadStorage.DownloadItem>
)

private fun pathOf(item: DownloadStorage.DownloadItem) = item.directory.absolutePath

private fun numberOf(item: DownloadStorage.DownloadItem): Double =
    com.example.manhwanest.ChapterNumber.clean(item.chapter).toDoubleOrNull() ?: Double.MAX_VALUE

@Composable
internal fun DownloadsScreen(activity: Activity, tick: Int, onBack: () -> Unit) {
    var type by rememberSaveable { mutableStateOf(DownloadStorage.TYPE_MANGA) }
    var data by remember { mutableStateOf<DownloadsData?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var localTick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val animeDownloads by com.example.manhwanest.download.anime.AnimeDownloadStatus.items.collectAsState()
    LaunchedEffect(Unit) { com.example.manhwanest.download.anime.AnimeDownloadStatus.start(activity) }

    // (re)scan storage off the main thread whenever the host says so
    LaunchedEffect(tick, localTick) {
        val fresh = withContext(Dispatchers.IO) {
            DownloadsData(
                DownloadStorage.list(activity, DownloadStorage.TYPE_MANGA),
                DownloadStorage.list(activity, DownloadStorage.TYPE_ANIME)
            )
        }
        data = fresh
        val alive = (fresh.manga + fresh.anime).map(::pathOf).toSet()
        selected = selected.filter { it in alive }.toSet()
    }

    val isManga = type == DownloadStorage.TYPE_MANGA
    val items = data?.let { if (isManga) it.manga else it.anime }.orEmpty()
    val groups = remember(items) {
        items.groupBy { it.title }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .map { (title, list) -> title to list.sortedBy(::numberOf) }
    }

    fun deleteItems(targets: List<DownloadStorage.DownloadItem>) {
        scope.launch {
            val deleted = withContext(Dispatchers.IO) { targets.count { DownloadStorage.delete(it) } }
            selected = selected - targets.map(::pathOf).toSet()
            localTick++
            if (deleted == targets.size) {
                Feedback.success(activity, if (deleted == 1) "Download deleted" else "Deleted $deleted downloads")
            } else {
                Feedback.error(activity, "Couldn't delete ${targets.size - deleted} of ${targets.size}")
            }
        }
    }

    fun confirmDelete(targets: List<DownloadStorage.DownloadItem>) {
        if (targets.isEmpty()) return
        val message = if (targets.size == 1) "${targets[0].label()} will be removed from this device."
        else "${targets.size} downloads will be removed from this device."
        Sheets.confirm(
            activity,
            if (targets.size == 1) activity.getString(R.string.p6_delete_download) else activity.getString(R.string.p6_delete_selected_downloads),
            message, activity.getString(R.string.p6_delete), true, Runnable { deleteItems(targets) }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(AppColors.Bg)
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        Header(onBack)
        Box(Modifier.padding(horizontal = 16.dp)) {
            TypeTabs(
                type = type,
                mangaCount = data?.manga?.size,
                animeCount = animeDownloads.size,
                onSelect = { type = it; selected = emptySet() }
            )
        }
        Spacer(Modifier.height(12.dp))

        if (!isManga) {
            AnimeDownloadsSection(activity)
            return@Column
        }

        val chosen = items.filter { pathOf(it) in selected }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val noun = if (isManga) "chapter" else "episode"
            Text(
                if (data == null) "Loading\u2026"
                else "${items.size} downloaded $noun${if (items.size == 1) "" else "s"}",
                modifier = Modifier.weight(1f),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
            if (items.isNotEmpty()) {
                val all = chosen.size == items.size
                ToolChip(if (all) "Clear" else "Select all", onClick = {
                    selected = if (all) emptySet() else items.map(::pathOf).toSet()
                })
            }
            AnimatedVisibility(
                visible = chosen.isNotEmpty(),
                enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.85f),
                exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.85f)
            ) {
                DangerChip("Delete (${chosen.size})") { confirmDelete(chosen) }
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            data == null -> DownloadsSkeleton()
            items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(
                    if (isManga) "No downloaded manga chapters yet.\nOpen a manga, go to Read and tap the download arrow."
                    else "Anime downloads are coming soon."
                )
            }
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                groups.forEach { (title, list) ->
                    item(key = title) {
                        GroupCard(
                            title = title,
                            items = list,
                            noun = if (isManga) "chapter" else "episode",
                            selected = selected,
                            onToggle = { item ->
                                val p = pathOf(item)
                                selected = if (p in selected) selected - p else selected + p
                            },
                            onToggleGroup = {
                                val paths = list.map(::pathOf).toSet()
                                selected = if (selected.containsAll(paths)) selected - paths else selected + paths
                            },
                            onDelete = { confirmDelete(listOf(it)) }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================ header & tabs

@Composable
private fun Header(onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(AppColors.SurfaceAlt)
                .clickable(onClick = onBack)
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
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(R.string.p6_downloads), color = AppColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.p6_manage_your_offline_chapters_and_episode),
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun TypeTabs(type: String, mangaCount: Int?, animeCount: Int?, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.SurfaceAlt)
            .padding(4.dp)
    ) {
        TabPill("Manga", mangaCount, type == DownloadStorage.TYPE_MANGA, Modifier.weight(1f)) {
            onSelect(DownloadStorage.TYPE_MANGA)
        }
        TabPill("Anime", animeCount, type == DownloadStorage.TYPE_ANIME, Modifier.weight(1f)) {
            onSelect(DownloadStorage.TYPE_ANIME)
        }
    }
}

@Composable
private fun TabPill(label: String, count: Int?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) AppColors.Orange else Color.Transparent, tween(180), label = "tab")
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (count == null) label else "$label \u00B7 $count",
            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun DangerChip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .height(34.dp)
            .clip(shape)
            .background(AppColors.Danger)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = AppColors.TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

// ============================================================================ one title

@Composable
private fun GroupCard(
    title: String,
    items: List<DownloadStorage.DownloadItem>,
    noun: String,
    selected: Set<String>,
    onToggle: (DownloadStorage.DownloadItem) -> Unit,
    onToggleGroup: () -> Unit,
    onDelete: (DownloadStorage.DownloadItem) -> Unit
) {
    val allSelected = items.all { pathOf(it) in selected }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Surface,
        border = BorderStroke(1.dp, AppColors.Stroke)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggleGroup).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectDot(allSelected)
                Spacer(Modifier.width(12.dp))
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.Orange.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        "${items.size} $noun${if (items.size == 1) "" else "s"}",
                        color = AppColors.OrangeLight,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            items.forEach { item ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.Divider))
                val isSelected = pathOf(item) in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) AppColors.Orange.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { onToggle(item) }
                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SelectDot(isSelected)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${noun.replaceFirstChar { it.uppercase() }} ${item.chapter}",
                        modifier = Modifier.weight(1f),
                        color = AppColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { onDelete(item) }
                            .semantics { contentDescription = "Delete ${item.label()}" },
                        contentAlignment = Alignment.Center
                    ) { TrashIcon(AppColors.TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun SelectDot(checked: Boolean) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        if (checked) {
            drawCircle(AppColors.Orange)
            drawCheck(AppColors.TextPrimary, w)
        } else {
            drawCircle(
                AppColors.Stroke, radius = w / 2 - 1.dp.toPx(),
                style = Stroke(1.6.dp.toPx())
            )
        }
    }
}

@Composable
private fun TrashIcon(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val sw = w * 0.085f
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(color, Offset(w * 0.18f, w * 0.27f), Offset(w * 0.82f, w * 0.27f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, w * 0.27f), Offset(w * 0.40f, w * 0.16f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, w * 0.16f), Offset(w * 0.60f, w * 0.16f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.60f, w * 0.16f), Offset(w * 0.60f, w * 0.27f), sw, StrokeCap.Round)
        val body = Path().apply {
            moveTo(w * 0.26f, w * 0.34f)
            lineTo(w * 0.31f, w * 0.84f)
            lineTo(w * 0.69f, w * 0.84f)
            lineTo(w * 0.74f, w * 0.34f)
        }
        drawPath(body, color, style = stroke)
    }
}

// ============================================================================ loading

@Composable
private fun DownloadsSkeleton() {
    ShimmerProvider {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(3) {
                ShimmerBox(Modifier.fillMaxWidth().height(130.dp), RoundedCornerShape(16.dp), AppColors.Surface)
            }
        }
    }
}
