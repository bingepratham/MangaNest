package com.example.manhwanest.player.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import com.example.manhwanest.R
import java.util.Locale

/**
 * MangaNest's custom player chrome, drawn over a PlayerView that has its stock controller disabled.
 *
 *  - top bar: back, show title, episode line, source/server line, plus a slot for action buttons
 *  - centre: rewind 10s, play/pause, forward 10s, buffering spinner, double-tap seek feedback
 *  - bottom: position, seek bar (played/buffered/thumb), duration, previous/next episode,
 *    plus a slot for playback preference buttons
 *
 * It drives the existing ExoPlayer instance directly (no second player) and reports
 * back/previous/next to the host through [Listener].
 */
@UnstableApi
class PlayerControlsView(context: Context) : FrameLayout(context) {

    interface Listener {
        fun onBack()
        fun onPreviousEpisode()
        fun onNextEpisode()
        fun onShowEpisodes()
        fun onControlsVisibilityChanged(visible: Boolean)
    }

    private val ui = Handler(Looper.getMainLooper())
    private var listener: Listener? = null
    private var player: Player? = null
    private var controlsVisible = false
    private var locked = false
    private var scrubbing = false

    private val topBar = LinearLayout(context)
    private val bottomBar = LinearLayout(context)
    private val centerCluster = LinearLayout(context)
    private val spinner = ProgressBar(context)
    private val seekFeedback = TextView(context)

    private val titleText = TextView(context)
    private val episodeText = TextView(context)
    private val sourceText = TextView(context)
    private val actionsSlot = HorizontalScrollView(context)
    private val extrasSlot = HorizontalScrollView(context)

    private val playPause = ImageView(context)
    private val rewind = FrameLayout(context)
    private val forward = FrameLayout(context)
    private val timeBar = DefaultTimeBar(context)
    private val positionText = TextView(context)
    private val durationText = TextView(context)
    private val prevButton = LinearLayout(context)
    private val nextButton = LinearLayout(context)
    private val nextLabel = TextView(context)
    private val episodesButton = LinearLayout(context)

    private var topBasePad = IntArray(4)
    private var bottomBasePad = IntArray(4)

    private var feedbackSeconds = 0
    private var feedbackForward = true
    private var feedbackAt = 0L

    private val hideRunnable = Runnable { hide() }
    private val hideFeedback = Runnable {
        seekFeedback.animate().alpha(0f).setDuration(180L).withEndAction {
            seekFeedback.visibility = View.GONE
        }.start()
    }
    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            if (controlsVisible) ui.postDelayed(this, 250L)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            updateState()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) scheduleHide()
        }
    }

    init {
        buildTopBar(context)
        buildCenter(context)
        buildBottomBar(context)

        spinner.isIndeterminate = true
        spinner.indeterminateTintList = ColorStateList.valueOf(PlayerTheme.FLAME)
        spinner.visibility = View.GONE
        addView(spinner, LayoutParams(context.dp(44), context.dp(44), Gravity.CENTER))

        seekFeedback.textSize = 15f
        seekFeedback.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        seekFeedback.setTextColor(PlayerTheme.ICE)
        seekFeedback.gravity = Gravity.CENTER
        seekFeedback.setPadding(context.dp(18), context.dp(10), context.dp(18), context.dp(10))
        seekFeedback.background = GradientDrawable().apply {
            setColor(0xB3000000.toInt())
            cornerRadius = context.dp(22).toFloat()
        }
        seekFeedback.visibility = View.GONE
        addView(seekFeedback, LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.START))

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            topBar.setPadding(topBasePad[0] + b.left, topBasePad[1] + b.top,
                topBasePad[2] + b.right, topBasePad[3])
            bottomBar.setPadding(bottomBasePad[0] + b.left, bottomBasePad[1],
                bottomBasePad[2] + b.right, bottomBasePad[3] + b.bottom)
            insets
        }
        updateEpisodeNavUi(null, null)
    }

    // ---- public API --------------------------------------------------------------------------

    fun setListener(listener: Listener?) { this.listener = listener }

    fun setHeader(title: String, episode: String, source: String) {
        titleText.text = title
        episodeText.text = episode
        sourceText.text = source
        sourceText.visibility = if (source.isBlank()) View.GONE else View.VISIBLE
    }

    /** Pass the label (e.g. "Ep 6") of the neighbouring episode, or null when there is none. */
    fun setEpisodeNav(previousLabel: String?, nextEpisodeLabel: String?) =
        updateEpisodeNavUi(previousLabel, nextEpisodeLabel)

    fun setTopActions(view: View) {
        actionsSlot.removeAllViews()
        actionsSlot.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun setBottomActions(view: View) {
        extrasSlot.removeAllViews()
        extrasSlot.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun bind(newPlayer: Player?) {
        player?.removeListener(playerListener)
        player = newPlayer
        newPlayer?.addListener(playerListener)
        updateState()
    }

    fun isControlsVisible(): Boolean = controlsVisible

    fun toggle() { if (controlsVisible) hide() else show() }

    fun show() {
        if (locked) return
        if (!controlsVisible) {
            controlsVisible = true
            reveal(topBar, -context.dp(10))
            reveal(centerCluster, 0)
            reveal(bottomBar, context.dp(10))
            ui.removeCallbacks(ticker)
            ui.post(ticker)
            listener?.onControlsVisibilityChanged(true)
        }
        scheduleHide()
    }

    fun hide() {
        if (!controlsVisible || scrubbing) return
        controlsVisible = false
        ui.removeCallbacks(hideRunnable)
        ui.removeCallbacks(ticker)
        conceal(topBar, -context.dp(10))
        conceal(centerCluster, 0)
        conceal(bottomBar, context.dp(10))
        listener?.onControlsVisibilityChanged(false)
    }

    fun hideImmediately() {
        ui.removeCallbacks(hideRunnable)
        ui.removeCallbacks(ticker)
        val wasVisible = controlsVisible
        controlsVisible = false
        for (v in listOf<View>(topBar, centerCluster, bottomBar)) {
            v.animate().cancel()
            v.visibility = View.GONE
        }
        if (wasVisible) listener?.onControlsVisibilityChanged(false)
    }

    fun setLocked(isLocked: Boolean) {
        locked = isLocked
        if (isLocked) hideImmediately()
    }

    /** Animated "+10s" bubble on the tapped side; repeated taps in a row accumulate. */
    /** A circle that spreads from the tapped side on double-tap seek. */
    private fun ripple(forward: Boolean) {
        val circle = View(context)
        circle.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x40FFFFFF)
        }
        val size = context.dp(160)
        val params = LayoutParams(size, size,
            Gravity.CENTER_VERTICAL or (if (forward) Gravity.END else Gravity.START))
        params.marginStart = context.dp(32)
        params.marginEnd = context.dp(32)
        addView(circle, params)
        circle.scaleX = 0.3f
        circle.scaleY = 0.3f
        circle.animate().scaleX(1.4f).scaleY(1.4f).alpha(0f).setDuration(420L)
            .withEndAction { removeView(circle) }.start()
    }

    fun showSeekFeedback(forward: Boolean, seconds: Int) {
        val now = System.currentTimeMillis()
        feedbackSeconds = if (forward == feedbackForward && now - feedbackAt < 900L)
            feedbackSeconds + seconds else seconds
        feedbackForward = forward
        feedbackAt = now
        seekFeedback.text = if (forward) "$feedbackSeconds s  ›››" else "‹‹‹  $feedbackSeconds s"
        seekFeedback.contentDescription = (if (forward) "Forward " else "Back ") + "$feedbackSeconds seconds"
        val params = seekFeedback.layoutParams as LayoutParams
        params.gravity = Gravity.CENTER_VERTICAL or (if (forward) Gravity.END else Gravity.START)
        params.marginStart = context.dp(72)
        params.marginEnd = context.dp(72)
        seekFeedback.layoutParams = params
        ui.removeCallbacks(hideFeedback)
        seekFeedback.animate().cancel()
        if (seekFeedback.visibility != View.VISIBLE) {
            seekFeedback.alpha = 0f
            seekFeedback.scaleX = 0.9f
            seekFeedback.scaleY = 0.9f
            seekFeedback.visibility = View.VISIBLE
        }
        seekFeedback.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
        ui.postDelayed(hideFeedback, 650L)
        ripple(forward)
    }

    // ---- touch: any touch on the chrome keeps it open -----------------------------------------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && controlsVisible) scheduleHide()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        ui.removeCallbacksAndMessages(null)
        player?.removeListener(playerListener)
        super.onDetachedFromWindow()
    }

    // ---- building ------------------------------------------------------------------------------

    private fun buildTopBar(c: Context) {
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBasePad = intArrayOf(c.dp(8), c.dp(8), c.dp(12), c.dp(28))
        topBar.setPadding(topBasePad[0], topBasePad[1], topBasePad[2], topBasePad[3])
        topBar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0x00000000))
        topBar.visibility = View.GONE

        val back = iconButton(c, R.drawable.ic_pl_back, "Back", 44, 10)
        back.setOnClickListener { listener?.onBack() }
        topBar.addView(back, LinearLayout.LayoutParams(c.dp(44), c.dp(44)))

        val textColumn = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(6), 0, c.dp(8), 0)
        }
        titleText.apply {
            textSize = 16f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            setTextColor(PlayerTheme.ICE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        episodeText.apply {
            textSize = 12f
            setTextColor(PlayerTheme.ICE_DIM)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        sourceText.apply {
            textSize = 11f
            setTextColor(PlayerTheme.FLAME)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        textColumn.addView(titleText)
        textColumn.addView(episodeText)
        textColumn.addView(sourceText)
        topBar.addView(textColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        actionsSlot.isHorizontalScrollBarEnabled = false
        actionsSlot.overScrollMode = View.OVER_SCROLL_NEVER
        actionsSlot.isFillViewport = true
        // Natural width: every action button stays visible and the title takes what is left.
        // (The slot still scrolls as a fallback on very narrow screens.)
        topBar.addView(actionsSlot, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        addView(topBar, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP))
    }

    private fun buildCenter(c: Context) {
        centerCluster.orientation = LinearLayout.HORIZONTAL
        centerCluster.gravity = Gravity.CENTER
        centerCluster.visibility = View.GONE

        fillSeekButton(c, rewind, mirrored = false, label = "Rewind 10 seconds") { seekBy(-10_000L) }
        fillSeekButton(c, forward, mirrored = true, label = "Forward 10 seconds") { seekBy(10_000L) }

        playPause.setImageResource(R.drawable.ic_pl_play)
        playPause.scaleType = ImageView.ScaleType.CENTER_INSIDE
        playPause.setPadding(c.dp(22), c.dp(22), c.dp(22), c.dp(22))
        playPause.contentDescription = "Play"
        playPause.imageTintList = ColorStateList.valueOf(PlayerTheme.OBSIDIAN)
        playPause.background = pressCircle(PlayerTheme.FLAME, com.example.manhwanest.ui.theme.AppArgb.ORANGE_PRESSED)
        playPause.elevation = c.dp(6).toFloat()
        playPause.setOnClickListener { togglePlayback() }

        centerCluster.addView(rewind, LinearLayout.LayoutParams(c.dp(60), c.dp(60)))
        centerCluster.addView(playPause, LinearLayout.LayoutParams(c.dp(84), c.dp(84)).apply {
            marginStart = c.dp(30)
            marginEnd = c.dp(30)
        })
        centerCluster.addView(forward, LinearLayout.LayoutParams(c.dp(60), c.dp(60)))
        addView(centerCluster, LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    /** Round translucent button with a crisp "replay 10" / "forward 10" icon. */
    private fun fillSeekButton(
        c: Context, holder: FrameLayout, mirrored: Boolean, label: String, onClick: () -> Unit
    ) {
        holder.background = pressCircle(0x73000000, 0xA6000000.toInt())
        holder.contentDescription = label
        holder.isClickable = true
        holder.setOnClickListener { onClick() }
        val icon = ImageView(c).apply {
            setImageResource(if (mirrored) R.drawable.ic_pl_forward_10 else R.drawable.ic_pl_replay_10)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(c.dp(13), c.dp(13), c.dp(13), c.dp(13))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        holder.addView(icon, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun buildBottomBar(c: Context) {
        bottomBar.orientation = LinearLayout.VERTICAL
        bottomBasePad = intArrayOf(c.dp(16), c.dp(32), c.dp(16), c.dp(8))
        bottomBar.setPadding(bottomBasePad[0], bottomBasePad[1], bottomBasePad[2], bottomBasePad[3])
        bottomBar.background = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xD9000000.toInt(), 0x00000000))
        bottomBar.visibility = View.GONE

        // Row 1: position | seek bar | duration
        val seekRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (t in listOf(positionText, durationText)) {
            t.textSize = 12f
            t.setTextColor(PlayerTheme.ICE)
            t.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            t.gravity = Gravity.CENTER
            t.text = "0:00"
        }
        timeBar.setPlayedColor(PlayerTheme.FLAME)
        timeBar.setScrubberColor(PlayerTheme.FLAME)
        timeBar.setBufferedColor(0x66F5F5F5)
        timeBar.setUnplayedColor(0x33F5F5F5)
        timeBar.contentDescription = "Seek bar"
        timeBar.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) {
                scrubbing = true
                ui.removeCallbacks(hideRunnable)
                positionText.text = format(position)
            }
            override fun onScrubMove(timeBar: TimeBar, position: Long) {
                positionText.text = format(position)
            }
            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                scrubbing = false
                if (!canceled) player?.seekTo(position)
                updateProgress()
                scheduleHide()
            }
        })
        seekRow.addView(positionText, LinearLayout.LayoutParams(c.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        seekRow.addView(timeBar, LinearLayout.LayoutParams(0, c.dp(40), 1f))
        seekRow.addView(durationText, LinearLayout.LayoutParams(c.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        bottomBar.addView(seekRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Row 2: previous / next episode, then the preference buttons
        val navRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fillNavButton(c, prevButton, R.drawable.ic_pl_prev, null, "Previous episode", "Previous")
        fillNavButton(c, nextButton, R.drawable.ic_pl_next, nextLabel, "Next episode", "Next")
        fillNavButton(c, episodesButton, R.drawable.ic_pl_list, null, "Episode list", "Episodes")
        prevButton.setOnClickListener { listener?.onPreviousEpisode() }
        nextButton.setOnClickListener { listener?.onNextEpisode() }
        episodesButton.setOnClickListener { listener?.onShowEpisodes() }
        navRow.addView(prevButton, LinearLayout.LayoutParams(
            c.dp(44), c.dp(44)).apply { marginEnd = c.dp(8) })
        navRow.addView(nextButton, LinearLayout.LayoutParams(
            c.dp(44), c.dp(44)).apply { marginEnd = c.dp(8) })
        navRow.addView(episodesButton, LinearLayout.LayoutParams(c.dp(44), c.dp(44)))
        extrasSlot.isHorizontalScrollBarEnabled = false
        extrasSlot.overScrollMode = View.OVER_SCROLL_NEVER
        extrasSlot.isFillViewport = true
        navRow.addView(extrasSlot, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginStart = c.dp(12) })
        bottomBar.addView(navRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        addView(bottomBar, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    /** Icon-only round button (the label is kept as the accessibility description). */
    private fun fillNavButton(
        c: Context, button: LinearLayout, icon: Int, label: TextView?, description: String, defaultText: String
    ) {
        button.orientation = LinearLayout.HORIZONTAL
        button.gravity = Gravity.CENTER
        button.setPadding(c.dp(10), c.dp(10), c.dp(10), c.dp(10))
        button.contentDescription = description
        button.isClickable = true
        button.background = pill(0x26FFFFFF, 0x40FFFFFF)
        val image = ImageView(c).apply {
            setImageResource(icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        button.addView(image, LinearLayout.LayoutParams(c.dp(24), c.dp(24)))
        // The text label is no longer shown; keep the view so the Next label state stays valid.
        label?.text = defaultText
    }

    private fun updateEpisodeNavUi(previousLabel: String?, nextEpisodeLabel: String?) {
        setNavEnabled(prevButton, previousLabel != null)
        setNavEnabled(nextButton, nextEpisodeLabel != null)
        nextLabel.text = if (nextEpisodeLabel.isNullOrBlank()) "Next" else "Next · $nextEpisodeLabel"
        prevButton.contentDescription = if (previousLabel != null) "Previous episode, $previousLabel"
        else "Previous episode unavailable"
        nextButton.contentDescription = if (nextEpisodeLabel != null) "Next episode, $nextEpisodeLabel"
        else "Next episode unavailable"
    }

    private fun setNavEnabled(button: View, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else 0.35f
    }

    // ---- behaviour ------------------------------------------------------------------------------

    private fun togglePlayback() {
        val p = player ?: return
        playPause.animate().cancel()
        playPause.scaleX = 0.88f
        playPause.scaleY = 0.88f
        playPause.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
        when {
            p.playbackState == Player.STATE_ENDED -> { p.seekTo(0L); p.play() }
            p.playWhenReady -> p.pause()
            else -> p.play()
        }
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        var target = (p.currentPosition + deltaMs).coerceAtLeast(0L)
        if (p.duration != C.TIME_UNSET && p.duration > 0L) target = target.coerceAtMost(p.duration)
        p.seekTo(target)
        showSeekFeedback(deltaMs > 0, (kotlin.math.abs(deltaMs) / 1000L).toInt())
        updateProgress()
    }

    private fun updateState() {
        val p = player
        if (p == null) {
            spinner.visibility = View.GONE
            return
        }
        val buffering = p.playbackState == Player.STATE_BUFFERING
        spinner.visibility = if (buffering) View.VISIBLE else View.GONE
        val showPause = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        // pop the icon only when it actually changes
        if (playPause.contentDescription != if (showPause) "Pause" else "Play") {
            playPause.scaleX = 0.7f
            playPause.scaleY = 0.7f
            playPause.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
        }
        playPause.setImageResource(if (showPause) R.drawable.ic_pl_pause else R.drawable.ic_pl_play)
        playPause.contentDescription = if (showPause) "Pause" else "Play"
        playPause.visibility = if (buffering) View.INVISIBLE else View.VISIBLE
        updateProgress()
    }

    private fun updateProgress() {
        val p = player ?: return
        if (scrubbing) return
        val duration = if (p.duration == C.TIME_UNSET) 0L else p.duration.coerceAtLeast(0L)
        val position = p.currentPosition.coerceAtLeast(0L)
        timeBar.setDuration(duration)
        timeBar.setPosition(position)
        timeBar.setBufferedPosition(p.bufferedPosition.coerceAtLeast(0L))
        positionText.text = format(position)
        durationText.text = format(duration)
    }

    private fun scheduleHide() {
        ui.removeCallbacks(hideRunnable)
        if (controlsVisible && !scrubbing && player?.isPlaying == true) {
            ui.postDelayed(hideRunnable, 3500L)
        }
    }

    private fun reveal(view: View, startOffset: Int) {
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.translationY = startOffset.toFloat()
            view.visibility = View.VISIBLE
        }
        view.animate().alpha(1f).translationY(0f).setDuration(200L)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun conceal(view: View, endOffset: Int) {
        view.animate().cancel()
        view.animate().alpha(0f).translationY(endOffset.toFloat()).setDuration(180L)
            .withEndAction { view.visibility = View.GONE }.start()
    }

    private fun format(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    // ---- drawing helpers --------------------------------------------------------------------------

    private fun iconButton(c: Context, res: Int, description: String, size: Int, padding: Int): ImageView =
        ImageView(c).apply {
            setImageResource(res)
            contentDescription = description
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(c.dp(padding), c.dp(padding), c.dp(padding), c.dp(padding))
            minimumWidth = c.dp(size)
            minimumHeight = c.dp(size)
            background = pressCircle(0x00000000, 0x33FFFFFF)
        }

    private fun pressCircle(normal: Int, pressed: Int): StateListDrawable {
        fun fill(color: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), fill(pressed))
            addState(intArrayOf(), fill(normal))
        }
    }

    private fun pill(normal: Int, pressed: Int): StateListDrawable {
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = context.dp(22).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), fill(pressed))
            addState(intArrayOf(), fill(normal))
        }
    }
}
