@file:Suppress("UnsafeOptInUsageError")
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.manhwanest.ui.downloads

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.res.stringResource
import com.example.manhwanest.download.DownloadTracker
import com.example.manhwanest.download.MangaDownloadService
import android.app.Activity
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.example.manhwanest.R
import com.example.manhwanest.ReaderActivity
import com.example.manhwanest.download.CachedTitle
import com.example.manhwanest.download.DownloadCache
import com.example.manhwanest.download.DownloadStorage
import com.example.manhwanest.download.anime.AnimeDownloadStatus
import com.example.manhwanest.download.anime.AnimeOfflineStore
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.sheets.Sheets
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Danger = AppColors.Danger

private class PageEntry(
    val ref: String, val number: String, val name: String, val bytes: Long,
    val state: Int = Download.STATE_COMPLETED, val total: Long = 0,
    val chapter: String? = null, val percent: Int = -1
)

private class Card(
    val key: String, val title: String, val cover: String, val entries: List<PageEntry>
)

/** Downloads page: one card per title, then the saved episodes or chapters inside it. */
@Composable
internal fun DownloadsPage(activity: Activity, tick: Int) {
    var type by rememberSaveable { mutableStateOf(DownloadCache.ANIME) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var saved by remember { mutableStateOf(DownloadCache.cached(activity)) }
    val version by DownloadCache.version.collectAsState()
    val live by AnimeDownloadStatus.items.collectAsState()
    val scope = rememberCoroutineScope()
    val queue by DownloadTracker.state.collectAsState()
    val pausedChapters by DownloadTracker.paused.collectAsState()

    LaunchedEffect(Unit) { AnimeDownloadStatus.start(activity) }
    // Rescan when the screen returns, or an anime download appears, finishes or is removed.
    val signature = live.values.map { it.id to it.state }.toSet()
    LaunchedEffect(tick, signature, queue.keys) { DownloadCache.refresh(activity) }
    LaunchedEffect(version) { saved = withContext(Dispatchers.IO) { DownloadCache.cached(activity) } }

    val cards = buildCards(activity, type, saved, live).let {
        if (type == DownloadCache.MANGA) withQueue(it, queue, pausedChapters) else it
    }
    val used = saved.sumOf { title -> title.bytes } +
        live.values.filter { it.state != Download.STATE_COMPLETED }.sumOf { it.bytes }
    val free = remember(tick, version) { (activity.getExternalFilesDir(null) ?: activity.filesDir).usableSpace }
    val card = cards.firstOrNull { it.key == openKey }
    val visible = card?.entries?.map { it.ref } ?: cards.map { it.key }

    fun goBack() {
        when {
            selected.isNotEmpty() -> selected = emptySet()
            openKey != null -> openKey = null
            else -> activity.finish()
        }
    }
    DisposableEffect(Unit) {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        }
        (activity as ComponentActivity).onBackPressedDispatcher.addCallback(callback)
        onDispose { callback.remove() }
    }

    fun delete(entries: List<PageEntry>, what: String) {
        Sheets.confirm(
            activity, activity.getString(R.string.p6_delete_download), "$what will be removed from this device.",
            activity.getString(R.string.p6_delete), true, Runnable {
                selected = emptySet()
                if (type == DownloadCache.ANIME) {
                    entries.forEach { AnimeOfflineStore.delete(activity, it.ref) }
                } else {
                    val (queued, finished) = entries.partition { it.chapter != null }
                    queued.forEach {
                        val owner = cards.first { c -> c.entries.any { e -> e.ref == it.ref } }
                        MangaDownloadService.cancel(activity, owner.key, it.chapter!!)
                    }
                    scope.launch {
                        withContext(Dispatchers.IO) { finished.forEach { File(it.ref).deleteRecursively() } }
                        DownloadCache.refresh(activity)
                    }
                }
            }
        )
    }

    fun deleteSelected() {
        val targets = card?.entries?.filter { it.ref in selected }
            ?: cards.filter { it.key in selected }.flatMap { it.entries }
        delete(targets, "${targets.size} downloaded item(s)")
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    Column(Modifier.fillMaxSize().background(AppColors.Bg).safeDrawingPadding()) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selected.isEmpty()) {
                RoundIcon(R.drawable.ic_dl_back, stringResource(R.string.p6_back)) { goBack() }
            } else {
                RoundIcon(R.drawable.ic_close, stringResource(R.string.p6_cancel_selection)) { selected = emptySet() }
            }
            Text(
                if (selected.isNotEmpty()) "${selected.size} selected" else card?.title ?: "Downloads",
                Modifier.weight(1f),
                color = AppColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (visible.isNotEmpty()) {
                RoundIcon(R.drawable.ic_select, stringResource(R.string.p6_select_all)) {
                    selected = if (selected.size == visible.size) emptySet() else visible.toSet()
                }
            }
            if (selected.isNotEmpty()) {
                RoundIcon(R.drawable.ic_bin, stringResource(R.string.p6_delete_selected), Danger) { deleteSelected() }
            }
        }

        if (card == null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DownloadCache.ANIME to "Anime", DownloadCache.MANGA to "Manga").forEach { (id, label) ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .background(if (type == id) AppColors.Orange else AppColors.Surface)
                            .clickable { type = id; selected = emptySet() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(label, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (card == null) {
            Text(
                "Storage used: ${formatSize(used)} \u00B7 ${formatSize(free)} free",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium
            )
        }

        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.p6_nothing_downloaded_yet), color = AppColors.TextSecondary)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (card == null) {
                items(cards, key = { it.key }) { item -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                    Tile(
                        selected = item.key in selected,
                        onClick = { if (selected.isEmpty()) openKey = item.key else toggle(item.key) },
                        onLongClick = { toggle(item.key) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlideImage(item.cover, Modifier.size(88.dp, 124.dp).clip(RoundedCornerShape(10.dp)))
                            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(item.title, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val unit = if (type == DownloadCache.ANIME) "episode(s)" else "chapter(s)"
                                Text("${item.entries.size} $unit \u00B7 ${formatSize(item.entries.sumOf { it.bytes })}",
                                    color = AppColors.TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                } }
            } else {
                items(card.entries, key = { it.ref }) { entry -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                    val selecting = selected.isNotEmpty()
                    val done = entry.state == Download.STATE_COMPLETED
                    fun open() {
                        if (type == DownloadCache.ANIME) AnimeOfflineStore.play(activity, entry.ref)
                        else read(activity, card.title, entry.ref)
                    }
                    Tile(
                        selected = entry.ref in selected,
                        onClick = { if (selecting) toggle(entry.ref) else if (done) open() },
                        onLongClick = { toggle(entry.ref) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                val unit = if (type == DownloadCache.ANIME) "Episode" else "Chapter"
                                val number = entry.number.removePrefix("Chapter ").trim()
                                Text("$unit $number", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                                if (entry.name.isNotBlank()) {
                                    Text(entry.name, color = AppColors.TextPrimary, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(status(entry), color = AppColors.TextSecondary,
                                    style = MaterialTheme.typography.labelMedium)
                                if (!done && entry.total > 0) {
                                    LinearProgressIndicator(
                                        progress = { (entry.bytes.toFloat() / entry.total).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp),
                                        color = AppColors.Orange
                                    )
                                }
                            }
                            if (!selecting) {
                                when (entry.state) {
                                    Download.STATE_COMPLETED -> RoundIcon(
                                        if (type == DownloadCache.ANIME) R.drawable.ic_dl_play
                                        else R.drawable.ic_dl_read,
                                        if (type == DownloadCache.ANIME) stringResource(R.string.p6_play) else stringResource(R.string.p6_read),
                                        filled = true
                                    ) { open() }
                                    Download.STATE_DOWNLOADING, Download.STATE_QUEUED ->
                                        RoundIcon(R.drawable.ic_dl_pause, stringResource(R.string.p6_pause)) {
                                            if (entry.chapter == null) AnimeOfflineStore.pause(activity, entry.ref)
                                            else MangaDownloadService.pause(activity, card.key, entry.chapter)
                                        }
                                    Download.STATE_STOPPED -> RoundIcon(R.drawable.ic_dl_play, stringResource(R.string.p6_resume)) {
                                        if (entry.chapter == null) AnimeOfflineStore.resume(activity, entry.ref)
                                        else MangaDownloadService.resume(activity, card.key, entry.chapter)
                                    }
                                    Download.STATE_FAILED -> RoundIcon(R.drawable.ic_dl_retry, stringResource(R.string.p6_retry)) {
                                        AnimeOfflineStore.retry(activity, entry.ref)
                                    }
                                }
                                RoundIcon(R.drawable.ic_bin, stringResource(R.string.p6_delete), Danger) {
                                    delete(listOf(entry), "This download")
                                }
                            }
                        }
                    }
                } }
            }
        }
    }
}

/** Finished items come from the saved index; unfinished anime ones from the live downloader. */
private fun buildCards(
    activity: Activity, type: String, saved: List<CachedTitle>,
    live: Map<String, com.example.manhwanest.download.anime.EpisodeDownload>
): List<Card> {
    val titles = LinkedHashMap<String, Pair<String, String>>()   // key -> title, cover
    val entries = HashMap<String, MutableList<PageEntry>>()
    saved.filter { it.type == type }.forEach { title ->
        titles[title.key] = title.title to title.cover
        title.items
            .filter { live[it.ref]?.state != Download.STATE_REMOVING }
            .forEach { entries.getOrPut(title.key) { ArrayList() }
                .add(PageEntry(it.ref, it.number, it.name, it.bytes)) }
    }
    if (type == DownloadCache.ANIME) {
        live.values.filter {
            it.state != Download.STATE_COMPLETED && it.state != Download.STATE_REMOVING
        }.forEach { item ->
            val info = AnimeOfflineStore.info(activity, item.id) ?: return@forEach
            val key = info.optInt("aniListId").toString()
            if (key !in titles) titles[key] = info.optString("showTitle") to info.optString("poster")
            entries.getOrPut(key) { ArrayList() }.add(
                PageEntry(item.id, info.optString("episodeNumber"), info.optString("episodeTitle"),
                    item.bytes, item.state, item.totalBytes)
            )
        }
    }
    return titles.mapNotNull { (key, value) ->
        val list = entries[key]?.distinctBy { it.ref } ?: return@mapNotNull null
        Card(key, value.first, value.second,
            list.sortedBy { Regex("\\d+(\\.\\d+)?").find(it.number)?.value?.toDoubleOrNull() ?: 0.0 })
    }
}

/** MB below 1 GB, otherwise GB with two decimals. */
private fun formatSize(bytes: Long): String =
    if (bytes >= 1_073_741_824L) String.format(java.util.Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    else "${bytes / 1_048_576L} MB"

private fun status(entry: PageEntry): String {
    if (entry.chapter != null) return when (entry.state) {
        Download.STATE_STOPPED -> "Paused" + if (entry.percent >= 0) " \u00B7 ${entry.percent}%" else ""
        Download.STATE_QUEUED -> "Queued"
        else -> "Downloading \u00B7 ${entry.percent}%"
    }
    val size = if (entry.total > 0) "${formatSize(entry.bytes)} / ~${formatSize(entry.total)}"
        else formatSize(entry.bytes)
    return when (entry.state) {
        Download.STATE_COMPLETED -> formatSize(entry.bytes)
        Download.STATE_DOWNLOADING -> "Downloading \u00B7 $size"
        Download.STATE_QUEUED -> "Queued \u00B7 $size"
        Download.STATE_STOPPED -> "Paused \u00B7 $size"
        Download.STATE_FAILED -> "Failed"
        else -> "Restarting\u2026"
    }
}

/** Adds chapters that are queued, downloading or paused to their manga's card. */
private fun withQueue(cards: List<Card>, queue: Map<String, Float>, paused: Set<String>): List<Card> {
    val result = LinkedHashMap<String, Card>()
    cards.forEach { result[it.key] = it }
    queue.forEach { (key, fraction) ->
        val title = key.substringBeforeLast('|')
        val chapter = key.substringAfterLast('|')
        val state = when {
            key in paused -> Download.STATE_STOPPED
            fraction < 0f -> Download.STATE_QUEUED
            else -> Download.STATE_DOWNLOADING
        }
        val entry = PageEntry(
            "queue:$key", chapter, "", 0L, state, 0L, chapter,
            if (fraction < 0f) -1 else (fraction * 100).toInt()
        )
        val old = result[title]
        // A chapter being fetched again replaces its saved row.
        val others = old?.entries.orEmpty().filter { it.number.removePrefix("Chapter ").trim() != chapter }
        val sorted = (others + entry).sortedBy {
            Regex("\\d+(\\.\\d+)?").find(it.number)?.value?.toDoubleOrNull() ?: 0.0
        }
        result[title] = Card(title, old?.title ?: title, old?.cover.orEmpty(), sorted)
    }
    return result.values.toList()
}

private fun read(activity: Activity, title: String, folder: String) {
    val chapters = ArrayList(DownloadStorage.chaptersForTitle(activity, title))
    val index = chapters.indexOfFirst { it.id == folder }
    if (index < 0) return
    activity.startActivity(
        Intent(activity, ReaderActivity::class.java)
            .putExtra("chapter_list", chapters)
            .putExtra("chapter_index", index)
            .putExtra("chapter_id", chapters[index].id)
            .putExtra("chapter_number", chapters[index].number)
            .putExtra("media_title", title)
            .putExtra("media_id", -1)
    )
}

@Composable
private fun Tile(
    selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(AppColors.Surface)
            .background(AppColors.Orange.copy(alpha = if (selected) 0.14f else 0f))
            .border(1.dp, if (selected) AppColors.Orange else AppColors.Stroke, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp)
    ) { content() }
}

@Composable
private fun RoundIcon(
    icon: Int, label: String, tint: Color = AppColors.TextSecondary,
    filled: Boolean = false, onClick: () -> Unit
) {
    Box(
        Modifier.minimumInteractiveComponentSize().size(36.dp).clip(CircleShape)
            .background(if (filled) AppColors.Orange else AppColors.Surface)
            .border(
                1.dp,
                if (filled) AppColors.Orange else if (tint == Danger) Danger else AppColors.Stroke,
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(20.dp),
            tint = if (filled) AppColors.TextPrimary else tint)
    }
}
