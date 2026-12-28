package com.example.manhwanest.ui.calendar

import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.MediaParser
import com.example.manhwanest.R
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class CalendarActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        AiringCalendar.clear()   // fresh lists each time the page is opened
        setContentView(ComposeView(this).apply { setContent { com.example.manhwanest.ui.theme.MangaNestTheme { CalendarScreen() } } })
    }

    private fun open(mediaId: Int) {
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra("id", mediaId).putExtra("type", MediaParser.ANIME)
        )
    }

    @Composable
    private fun CalendarScreen() {
        var monthly by remember { mutableStateOf(false) }
        var anchor by remember { mutableLongStateOf(startOfDay(System.currentTimeMillis())) }
        var selected by remember { mutableLongStateOf(anchor) }
        var episodes by remember { mutableStateOf<List<AiringItem>>(emptyList()) }
        var loading by remember { mutableStateOf(true) }
        var problem by remember { mutableStateOf<String?>(null) }
        var attempt by remember { mutableIntStateOf(0) }

        val days = if (monthly) monthDays(anchor) else weekDays(anchor)

        LaunchedEffect(days.first(), days.size, attempt) {
            loading = true
            problem = null
            episodes = emptyList()
            try {
                episodes = withContext(Dispatchers.IO) {
                    AiringCalendar.load(this@CalendarActivity, days.first(), addDays(days.last(), 1))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't load the calendar."
            }
            loading = false
        }

        fun move(direction: Int) {
            val c = calendar(anchor)
            if (monthly) {
                c.set(Calendar.DAY_OF_MONTH, 1)
                c.add(Calendar.MONTH, direction)
            } else c.add(Calendar.DAY_OF_MONTH, 7 * direction)
            anchor = c.timeInMillis
            selected = anchor
        }

        val byDay = episodes.groupBy { startOfDay(it.time) }
        val title = if (monthly) format("MMMM yyyy", anchor)
        else "${format("d MMM", days.first())} \u2013 ${format("d MMM", days.last())}"

        Column(Modifier.fillMaxSize().background(AppColors.Bg).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(AppColors.Surface)
                    .clickable { finish() }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_dl_back), stringResource(R.string.cal_back), tint = AppColors.TextPrimary)
                }
                Text(stringResource(R.string.cal_title), Modifier.weight(1f).padding(start = 12.dp), color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Pill(stringResource(R.string.cal_today), false) {
                    anchor = startOfDay(System.currentTimeMillis())
                    selected = anchor
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Pill(stringResource(R.string.cal_week), !monthly) { monthly = false; anchor = selected }
                Pill(stringResource(R.string.cal_month), monthly) { monthly = true }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton({ move(-1) }) { Text("\u2039", color = AppColors.Orange, fontSize = 24.sp) }
                Text(title, Modifier.weight(1f), color = AppColors.TextPrimary,
                    textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                TextButton({ move(1) }) { Text("\u203A", color = AppColors.Orange, fontSize = 24.sp) }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AppColors.Orange)
            problem?.let { message ->
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(message, color = AppColors.TextSecondary, textAlign = TextAlign.Center)
                    TextButton({ attempt++ }) { Text(stringResource(R.string.cal_retry), color = AppColors.Orange) }
                }
            }
            if (monthly) MonthGrid(days, anchor, selected, byDay) { selected = it }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (if (monthly) listOf(selected) else days).forEach { day ->
                    item(key = "day$day") {
                        Text(
                            format("EEEE, d MMMM", day),
                            color = if (day == startOfDay(System.currentTimeMillis())) AppColors.Orange
                            else AppColors.TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val list = byDay[day].orEmpty()
                    if (list.isEmpty() && !loading && problem == null) {
                        item(key = "empty$day") {
                            Text(stringResource(R.string.cal_nothing), color = AppColors.TextSecondary,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    items(list, key = { "${it.mediaId}-${it.episode}-${it.time}" }) { androidx.compose.foundation.layout.Box(Modifier.animateItem()) { EpisodeCard(it) } }
                }
            }
        }
    }

    @Composable
    private fun MonthGrid(
        days: List<Long>, anchor: Long, selected: Long,
        byDay: Map<Long, List<AiringItem>>, onSelect: (Long) -> Unit
    ) {
        val month = calendar(anchor).get(Calendar.MONTH)
        val today = startOfDay(System.currentTimeMillis())
        Column(Modifier.padding(horizontal = 6.dp)) {
            Row {
                days.take(7).forEach {
                    Text(format("EEE", it), Modifier.weight(1f), color = AppColors.TextSecondary,
                        fontSize = 11.sp, textAlign = TextAlign.Center)
                }
            }
            days.chunked(7).forEach { week ->
                Row {
                    week.forEach { day ->
                        val list = byDay[day].orEmpty()
                        val inMonth = calendar(day).get(Calendar.MONTH) == month
                        Column(
                            Modifier.weight(1f).height(58.dp)
                                .border(if (day == selected) 1.5.dp else 0.5.dp,
                                    if (day == selected) AppColors.Orange else AppColors.Stroke)
                                .clickable { onSelect(day) }
                                .padding(2.dp)
                        ) {
                            Text(
                                format("d", day), fontSize = 11.sp,
                                fontWeight = if (day == today) FontWeight.Black else FontWeight.Normal,
                                color = when {
                                    day == today -> AppColors.Orange
                                    inMonth -> AppColors.TextPrimary
                                    else -> AppColors.TextSecondary.copy(alpha = 0.4f)
                                }
                            )
                            list.take(2).forEach {
                                Text(
                                    it.title, fontSize = 8.sp, lineHeight = 10.sp, maxLines = 1,
                                    overflow = TextOverflow.Clip, color = AppColors.TextPrimary,
                                    modifier = Modifier.fillMaxWidth().padding(top = 1.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(AppColors.Orange.copy(alpha = 0.3f))
                                        .padding(horizontal = 2.dp)
                                )
                            }
                            if (list.size > 2) {
                                Text("+${list.size - 2}", fontSize = 8.sp, lineHeight = 10.sp,
                                    color = AppColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun EpisodeCard(item: AiringItem) {
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(AppColors.Surface)
                .border(1.dp, AppColors.Stroke, shape).clickable { open(item.mediaId) }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlideImage(item.cover, Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.title, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val kind = if (item.status == "PLANNING") "Planning" else "Watching"
                Text("Episode ${item.episode} \u00B7 $kind", color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium)
            }
            Text(format("h:mm a", item.time), color = AppColors.Orange,
                style = MaterialTheme.typography.labelMedium)
        }
    }

    @Composable
    private fun Pill(label: String, active: Boolean, onClick: () -> Unit) {
        Text(
            label,
            Modifier.clip(CircleShape).background(if (active) AppColors.Orange else AppColors.Surface)
                .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
            color = AppColors.TextPrimary, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

private fun calendar(time: Long): Calendar = Calendar.getInstance().apply { timeInMillis = time }

private fun startOfDay(time: Long): Long = calendar(time).apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun addDays(time: Long, days: Int): Long =
    calendar(time).apply { add(Calendar.DAY_OF_MONTH, days) }.timeInMillis

/** Monday first. */
private fun weekDays(time: Long): List<Long> {
    val day = startOfDay(time)
    val monday = addDays(day, -((calendar(day).get(Calendar.DAY_OF_WEEK) + 5) % 7))
    return List(7) { addDays(monday, it) }
}

/** Whole weeks covering the month. */
private fun monthDays(time: Long): List<Long> {
    val c = calendar(startOfDay(time)).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val first = weekDays(c.timeInMillis).first()
    c.set(Calendar.DAY_OF_MONTH, c.getActualMaximum(Calendar.DAY_OF_MONTH))
    val last = weekDays(c.timeInMillis).last()
    val result = ArrayList<Long>()
    var day = first
    while (day <= last) {
        result.add(day)
        day = addDays(day, 1)
    }
    return result
}

private fun format(pattern: String, time: Long): String =
    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(time))
