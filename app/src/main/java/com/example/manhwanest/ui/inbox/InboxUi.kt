package com.example.manhwanest.ui.inbox

import com.example.manhwanest.R
import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.notify.InboxItem
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.lists.AppSwitch
import com.example.manhwanest.ui.theme.AppColors

@Composable
internal fun InboxScreen(host: InboxHost) {
    val items by host.items
    val animeOn by host.animeOn
    val mangaOn by host.mangaOn
    val needsPermission by host.needsPermission
    val checking by host.checking
    val lastChecked by host.lastChecked
    val unread = items.count { !it.read }

    Column(
        Modifier.fillMaxSize().background(AppColors.Bg).windowInsetsPadding(WindowInsets.systemBars)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AppColors.SurfaceAlt)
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
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.inbox_title), color = AppColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (unread > 0) "$unread unread" else "You're all caught up",
                    color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium
                )
            }
            if (unread > 0) {
                Text(
                    stringResource(R.string.inbox_mark_all),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { host.markAllRead() }.padding(8.dp),
                    color = AppColors.Orange, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SettingsCard(
                    animeOn, mangaOn, checking, lastChecked,
                    onAnime = { host.setAnime(it) }, onManga = { host.setManga(it) }, onCheck = { host.checkNow() }
                )
            }
            if (needsPermission && (animeOn || mangaOn)) {
                item { PermissionBanner { host.requestPermission() } }
            }
            if (items.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.inbox_empty), color = AppColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.inbox_empty_hint),
                            color = AppColors.TextSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(items, key = { it.key }) { item -> androidx.compose.foundation.layout.Box(Modifier.animateItem()) { InboxRow(item) { host.open(item) } } }
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.inbox_clear),
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { host.clearAll() }.padding(10.dp),
                            color = AppColors.TextSecondary, style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    animeOn: Boolean, mangaOn: Boolean, checking: Boolean, lastChecked: Long,
    onAnime: (Boolean) -> Unit, onManga: (Boolean) -> Unit, onCheck: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(AppColors.Surface).border(1.dp, AppColors.Stroke, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SwitchRow(stringResource(R.string.inbox_new_episodes), "Anime you're watching", animeOn, "New episodes alerts", onAnime)
        SwitchRow(stringResource(R.string.inbox_new_chapters), "Manga you're reading (checked every few hours)", mangaOn, "New chapters alerts", onManga)
        Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.Divider))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Last checked: ${InboxHost.timeAgo(lastChecked)}",
                modifier = Modifier.weight(1f), color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium
            )
            val pill = RoundedCornerShape(18.dp)
            Box(
                Modifier
                    .clip(pill)
                    .border(1.dp, AppColors.Orange, pill)
                    .clickable(enabled = !checking, onClick = onCheck)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    if (checking) "Checking\u2026" else "Check now",
                    color = AppColors.Orange, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, on: Boolean, description: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = AppColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.width(12.dp))
        AppSwitch(on, description, onChange)
    }
}

@Composable
private fun PermissionBanner(onAllow: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(AppColors.Orange.copy(alpha = 0.12f))
            .border(1.dp, AppColors.Orange.copy(alpha = 0.6f), shape).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.inbox_allow_hint),
            modifier = Modifier.weight(1f), color = AppColors.TextPrimary, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(AppColors.Orange).clickable(onClick = onAllow)
                .padding(horizontal = 16.dp, vertical = 9.dp)
        ) { Text(stringResource(R.string.inbox_allow), color = AppColors.TextPrimary, fontWeight = FontWeight.Black) }
    }
}

@Composable
private fun InboxRow(item: InboxItem, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (item.read) AppColors.Surface else AppColors.Orange.copy(alpha = 0.08f))
            .border(1.dp, if (item.read) AppColors.Stroke else AppColors.Orange.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlideImage(item.cover, Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, color = AppColors.TextPrimary, style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                item.message, color = AppColors.TextPrimary, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                InboxHost.timeAgo(item.time), color = AppColors.TextMuted, style = MaterialTheme.typography.labelSmall
            )
        }
        if (!item.read) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(10.dp).clip(CircleShape).background(AppColors.Orange))
        }
    }
}
