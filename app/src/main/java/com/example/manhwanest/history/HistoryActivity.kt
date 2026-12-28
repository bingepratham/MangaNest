package com.example.manhwanest.history

import androidx.compose.ui.res.stringResource
import android.os.Bundle
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.MediaParser
import com.example.manhwanest.R
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.theme.AppColors

class HistoryActivity : AppCompatActivity() {
    private val entries = mutableStateOf<List<HistoryEntry>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply { setContent { com.example.manhwanest.ui.theme.MangaNestTheme { Screen() } } })
    }

    override fun onResume() {
        super.onResume()
        entries.value = HistoryStore.all(this)
    }

    @Composable
    private fun Screen() {
        Column(Modifier.fillMaxSize().background(AppColors.Bg).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ finish() }) {
                    Icon(painterResource(R.drawable.ic_dl_back), stringResource(R.string.p6_back), tint = AppColors.TextPrimary)
                }
                Text(stringResource(R.string.p6_history), Modifier.weight(1f), color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (entries.value.isNotEmpty()) TextButton({
                    HistoryStore.clear(this@HistoryActivity)
                    entries.value = emptyList()
                }) { Text(stringResource(R.string.p6_clear_all), color = AppColors.Orange) }
            }
            if (entries.value.isEmpty()) {
                Text(stringResource(R.string.p6_nothing_watched_or_read_yet), Modifier.padding(24.dp), color = AppColors.TextSecondary)
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries.value, key = { it.key }) { entry ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface)
                            .clickable { Resume.open(this@HistoryActivity, entry) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlideImage(entry.cover, Modifier.size(48.dp, 68.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(entry.title, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val unit = if (entry.type == MediaParser.ANIME) "Episode" else "Chapter"
                            Text("$unit ${entry.number.removePrefix("Chapter ")} \u00B7 " +
                                DateUtils.getRelativeTimeSpanString(entry.time),
                                color = AppColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton({
                            HistoryStore.remove(this@HistoryActivity, entry.key)
                            entries.value = entries.value - entry
                        }) {
                            Icon(painterResource(R.drawable.ic_bin), stringResource(R.string.p6_remove), tint = AppColors.Danger)
                        }
                    }
                }
            }
        }
    }
}
