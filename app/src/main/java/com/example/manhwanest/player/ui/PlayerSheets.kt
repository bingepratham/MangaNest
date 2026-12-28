package com.example.manhwanest.player.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * The player's selection sheets, all built on [PlayerSheet]:
 * generic single-choice lists (subtitles, audio, quality, speed), the combined source/server
 * sheet, and the episode panel. They only render and report taps; the activity does the work.
 */
object PlayerSheets {

    /** Result of an asynchronous switch. [errorMessage] is null on success. */
    interface Done { fun finished(errorMessage: String?) }

    class Choice(
        val title: String,
        val subtitle: String?,
        val selected: Boolean,
        val onPick: Runnable
    )

    // ---- generic single-choice list ------------------------------------------------------------

    /**
     * @param emptyMessage shown instead of [choices] when there is nothing to choose
     * @param footerLabel optional extra action row at the bottom (e.g. "Subtitle appearance")
     */
    @JvmStatic
    fun showChoices(
        activity: Activity, title: String, choices: List<Choice>,
        emptyMessage: String?, footerLabel: String?, footerAction: Runnable?
    ): PlayerSheet {
        val sheet = PlayerSheet(activity, title)
        if (choices.isEmpty()) {
            sheet.messageRow(emptyMessage ?: "Nothing to choose from.")
        } else {
            for (choice in choices) {
                sheet.listRow(choice.title, choice.subtitle, null, choice.selected, true) {
                    choice.onPick.run()
                    sheet.dismiss()
                }
            }
        }
        if (footerLabel != null && footerAction != null) {
            sheet.actionRow(footerLabel) {
                sheet.dismissNow()
                footerAction.run()
            }
        }
        sheet.show()
        return sheet
    }

    // ---- source & server -----------------------------------------------------------------------

    interface ServersCallback { fun loaded(servers: List<String>?, errorMessage: String?) }

    interface SourceHost {
        fun sourceNames(): List<String>
        fun currentSource(): String
        fun currentServer(): String
        fun loadServers(callback: ServersCallback)
        fun switchSource(name: String, done: Done)
        fun switchServer(name: String, done: Done)
        fun isServerFailed(name: String): Boolean
    }

    private fun audioBadge(name: String): String? {
        val lower = name.lowercase()
        return when {
            lower.contains("dub") -> "DUB"
            lower.contains("sub") -> "SUB"
            else -> null
        }
    }

    /** Source picker: only where episodes come from. */
    @JvmStatic
    fun showSources(activity: Activity, host: SourceHost): PlayerSheet {
        val sheet = PlayerSheet(activity, "Source")
        var busyName: String? = null
        var failure: String? = null

        fun build() {
            sheet.clear()
            sheet.messageRow("Choose where episodes are streamed from. Your episode and position are kept.")
            failure?.let { sheet.messageRow("⚠ $it") }
            val busy = busyName != null
            val current = host.currentSource()
            for (name in host.sourceNames()) {
                val isCurrent = name.equals(current, ignoreCase = true)
                val loading = busyName == name
                sheet.listRow(name, null, if (loading) "Loading…" else null,
                    isCurrent, !busy || loading) {
                    if (busyName != null || isCurrent) return@listRow
                    busyName = name
                    failure = null
                    build()
                    host.switchSource(name, object : Done {
                        override fun finished(errorMessage: String?) {
                            if (errorMessage == null) {
                                sheet.dismiss()
                            } else {
                                busyName = null
                                failure = "Source switch failed: $errorMessage"
                                if (sheet.isShowing) build()
                            }
                        }
                    })
                }
            }
        }

        build()
        sheet.show()
        return sheet
    }

    /** Server picker: servers of the current source, grouped by SUB / DUB. */
    @JvmStatic
    fun showServers(activity: Activity, host: SourceHost): PlayerSheet {
        val sheet = PlayerSheet(activity, "Server")
        var busyName: String? = null
        var failure: String? = null
        var servers: List<String>? = null
        var serversError: String? = null
        var loadingServers = true

        fun fetch(onDone: () -> Unit) {
            host.loadServers(object : ServersCallback {
                override fun loaded(result: List<String>?, errorMessage: String?) {
                    loadingServers = false
                    servers = result
                    serversError = errorMessage
                    onDone()
                }
            })
        }

        fun build() {
            sheet.clear()
            sheet.messageRow("Streaming from ${host.currentSource()}")
            failure?.let { sheet.messageRow("⚠ $it") }
            val busy = busyName != null
            val list = servers
            when {
                loadingServers -> sheet.messageRow("Loading servers…")
                serversError != null -> sheet.messageRow("Couldn't load servers: $serversError")
                list.isNullOrEmpty() -> sheet.messageRow("No servers available for this episode.")
                else -> {
                    val currentServer = host.currentServer()
                    fun serverRow(name: String) {
                        val isCurrent = name.equals(currentServer, ignoreCase = true)
                        val failed = host.isServerFailed(name)
                        val loading = busyName == name
                        val trailing = when {
                            loading -> "Loading…"
                            failed -> "⚠ Failed"
                            else -> null
                        }
                        val subtitle = if (failed && !loading) "Failed earlier · tap to try again" else null
                        sheet.listRow(name, subtitle, trailing, isCurrent, !busy || loading) {
                            if (busyName != null || isCurrent) return@listRow
                            busyName = name
                            failure = null
                            build()
                            host.switchServer(name, object : Done {
                                override fun finished(errorMessage: String?) {
                                    if (errorMessage == null) {
                                        sheet.dismiss()
                                    } else {
                                        busyName = null
                                        failure = "Server switch failed: $errorMessage"
                                        if (sheet.isShowing) build()
                                    }
                                }
                            })
                        }
                    }
                    val subs = list.filter { audioBadge(it) == "SUB" }
                    val dubs = list.filter { audioBadge(it) == "DUB" }
                    val others = list.filter { audioBadge(it) == null }
                    if (subs.isNotEmpty()) {
                        sheet.section("Subtitled · SUB")
                        subs.forEach { serverRow(it) }
                    }
                    if (dubs.isNotEmpty()) {
                        sheet.section("Dubbed · DUB")
                        dubs.forEach { serverRow(it) }
                    }
                    if (others.isNotEmpty()) {
                        sheet.section(if (subs.isEmpty() && dubs.isEmpty()) "Servers" else "Other")
                        others.forEach { serverRow(it) }
                    }
                }
            }
            if (!loadingServers && serversError != null) {
                sheet.actionRow("Retry") {
                    loadingServers = true
                    serversError = null
                    build()
                    fetch { if (sheet.isShowing) build() }
                }
            }
        }

        build()
        sheet.show()
        fetch { if (sheet.isShowing) build() }
        return sheet
    }

    // ---- episode panel ---------------------------------------------------------------------------

    class EpisodeRow(
        val number: String,
        val title: String?,
        val watched: Boolean,
        val current: Boolean,
        /** 0..1 of the episode already watched; drawn as the orange line. */
        val fraction: Float = 0f
    )

    interface EpisodeHost { fun onChoose(index: Int, done: Done) }

    @JvmStatic
    fun showEpisodes(
        activity: Activity, title: String, rows: List<EpisodeRow>, host: EpisodeHost
    ): PlayerSheet {
        val sheet = PlayerSheet(activity, title)
        val pageSize = 50
        val currentIndex = rows.indexOfFirst { it.current }
        var page = if (currentIndex >= 0) currentIndex / pageSize else 0
        var busyIndex = -1
        val notice = sheet.messageRow("") as TextView
        notice.visibility = View.GONE
        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var currentView: View? = null

        fun renderRows() {
            listBox.removeAllViews()
            currentView = null
            val start = page * pageSize
            val end = minOf(rows.size, start + pageSize)
            for (i in start until end) {
                val row = rows[i]
                val loading = busyIndex == i
                val view = episodeRow(activity, row, loading, busyIndex < 0 || loading) {
                    if (busyIndex >= 0) return@episodeRow
                    if (row.current) {
                        sheet.dismiss()
                        return@episodeRow
                    }
                    busyIndex = i
                    notice.visibility = View.GONE
                    renderRows()
                    host.onChoose(i, object : Done {
                        override fun finished(errorMessage: String?) {
                            if (errorMessage == null) {
                                sheet.dismiss()
                            } else {
                                busyIndex = -1
                                notice.text = "⚠ Couldn't load that episode: $errorMessage"
                                notice.visibility = View.VISIBLE
                                if (sheet.isShowing) renderRows()
                            }
                        }
                    })
                }
                listBox.addView(view, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = activity.dp(2) })
                if (row.current) currentView = view
            }
        }

        sheet.section(if (rows.size == 1) "1 episode" else "${rows.size} episodes")
        if (rows.size > pageSize) {
            val labels = ArrayList<String>()
            var start = 0
            while (start < rows.size) {
                val end = minOf(rows.size, start + pageSize) - 1
                labels.add("${rows[start].number}–${rows[end].number}")
                start += pageSize
            }
            sheet.chipRow("Range", labels, page) { p ->
                page = p
                renderRows()
            }
        }
        sheet.addView(listBox)
        renderRows()
        sheet.show()
        currentView?.let { sheet.scrollTo(it) }
        return sheet
    }

    private fun episodeRow(
        activity: Activity, row: EpisodeRow, loading: Boolean, enabled: Boolean, onClick: () -> Unit
    ): View {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = activity.dp(60)
            setPadding(activity.dp(8), activity.dp(8), activity.dp(14), activity.dp(8))
            alpha = if (enabled) 1f else 0.45f
            val label = row.title?.takeIf { it.isNotBlank() } ?: "Episode ${row.number}"
            contentDescription = "Episode ${row.number}, $label" +
                    (if (row.current) ", now playing" else if (row.watched) ", watched" else "")
            background = if (row.current) GradientDrawable().apply {
                setColor(0x26FF6A00)
                cornerRadius = activity.dp(14).toFloat()
                setStroke(activity.dp(1), 0x66FF6A00)
            } else pressBackground(activity)
            setOnClickListener { if (enabled) onClick() }
        }
        container.addView(TextView(activity).apply {
            text = row.number
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            maxLines = 1
            setTextColor(if (row.current) PlayerTheme.FLAME else PlayerTheme.ICE)
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(12).toFloat()
                setColor(if (row.current) 0x33FF6A00 else PlayerTheme.ROW_FILL)
            }
        }, LinearLayout.LayoutParams(activity.dp(46), activity.dp(46)).apply { marginEnd = activity.dp(12) })

        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(activity).apply {
            text = row.title?.takeIf { it.isNotBlank() } ?: "Episode ${row.number}"
            textSize = 15f
            typeface = if (row.current) com.example.manhwanest.ui.theme.AppFonts.bold else com.example.manhwanest.ui.theme.AppFonts.regular
            setTextColor(if (row.watched && !row.current) PlayerTheme.ICE_DIM else PlayerTheme.ICE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val status = when {
            loading -> "Loading…"
            row.current -> "Now playing"
            row.watched -> "Watched"
            else -> null
        }
        if (status != null) {
            column.addView(TextView(activity).apply {
                text = status
                textSize = 12f
                setTextColor(if (row.current || loading) PlayerTheme.FLAME else PlayerTheme.ICE_DIM)
            })
        }
        if (row.fraction > 0.01f) {
            val bar = android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
            bar.isIndeterminate = false
            bar.max = 1000
            bar.progress = (row.fraction.coerceAtMost(1f) * 1000f).toInt()
            bar.progressDrawable = activity.getDrawable(com.example.manhwanest.R.drawable.progress_orange)
            bar.contentDescription = "${(row.fraction * 100f).toInt()} percent watched"
            column.addView(bar, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(4)).apply { topMargin = activity.dp(6) })
        }
        container.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val trailing = when {
            row.current -> "▶"
            row.watched -> "✓"
            else -> ""
        }
        if (trailing.isNotEmpty()) {
            container.addView(TextView(activity).apply {
                text = trailing
                textSize = 14f
                typeface = com.example.manhwanest.ui.theme.AppFonts.bold
                setTextColor(if (row.current) PlayerTheme.FLAME else PlayerTheme.ICE_DIM)
                setPadding(activity.dp(10), 0, 0, 0)
            })
        }
        return container
    }

    private fun pressBackground(activity: Activity): StateListDrawable {
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = activity.dp(14).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), fill(PlayerTheme.ROW_PRESSED))
            addState(intArrayOf(), fill(Color.TRANSPARENT))
        }
    }
}
