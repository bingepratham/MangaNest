package com.example.manhwanest.player.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Small outlined status pill that slides in from the left, stays a couple of seconds and slides
 * out again; a replacement for toasts. Messages queue so two never overlap, and it never takes
 * touches. Place it bottom-left, above the Skip button.
 */
class StatusPillView(context: Context) : LinearLayout(context) {

    companion object {
        const val KIND_SUCCESS = 0
        const val KIND_INFO = 1
        const val KIND_WARNING = 2
        private const val HOLD_MS = 2600L
    }

    private val ui = Handler(Looper.getMainLooper())
    private val queue = java.util.ArrayDeque<Pair<Int, String>>()
    private var showing = false
    private val icon = TextView(context)
    private val label = TextView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        isClickable = false
        isFocusable = false
        setPadding(context.dp(16), context.dp(9), context.dp(18), context.dp(9))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE

        icon.textSize = 16f
        icon.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(icon, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginEnd = context.dp(10) })

        label.textSize = 14f
        label.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        label.setTextColor(PlayerTheme.ICE)
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.maxWidth = (context.resources.displayMetrics.widthPixels * 0.6f).toInt()
        addView(label, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Queues [text]; it is shown as soon as earlier messages have slid out. */
    fun show(kind: Int, text: String) {
        queue.add(kind to text)
        if (!showing) next()
    }

    fun hideNow() {
        queue.clear()
        ui.removeCallbacksAndMessages(null)
        animate().cancel()
        visibility = View.GONE
        showing = false
    }

    private fun next() {
        val item = queue.poll()
        if (item == null) {
            showing = false
            return
        }
        showing = true
        val (kind, text) = item
        val glyph: String
        val accent: Int
        when (kind) {
            KIND_SUCCESS -> { glyph = "✓"; accent = PlayerTheme.FLAME }
            KIND_WARNING -> { glyph = "!"; accent = PlayerTheme.FLAME }
            else -> { glyph = "▶"; accent = PlayerTheme.FLAME }
        }
        icon.text = glyph
        icon.setTextColor(accent)
        label.text = text
        contentDescription = text
        background = GradientDrawable().apply {
            setColor(0x73000000)
            cornerRadius = context.dp(10).toFloat()
            setStroke(context.dp(2), if (kind == KIND_WARNING) PlayerTheme.FLAME else PlayerTheme.ICE)
        }

        val slide = -context.dp(36).toFloat()
        animate().cancel()
        alpha = 0f
        translationX = slide
        visibility = View.VISIBLE
        animate().alpha(1f).translationX(0f).setDuration(220L)
            .setInterpolator(DecelerateInterpolator()).start()
        ui.postDelayed({
            animate().alpha(0f).translationX(slide).setDuration(200L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    visibility = View.GONE
                    next()
                }.start()
        }, HOLD_MS)
    }

    override fun onDetachedFromWindow() {
        ui.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }
}
