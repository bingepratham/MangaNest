package com.example.manhwanest.player.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Visual feedback for player gestures: a vertical level pill on the left (brightness) or right
 * (volume) edge, and a centred pill while swiping horizontally to seek. Never intercepts touches.
 */
class GestureFeedbackView(context: Context) : FrameLayout(context) {

    companion object {
        const val KIND_BRIGHTNESS = 0
        const val KIND_VOLUME = 1
    }

    private val ui = Handler(Looper.getMainLooper())

    private val levelPill = LinearLayout(context)
    private val levelPercent = TextView(context)
    private val levelTrack = FrameLayout(context)
    private val levelFill = View(context)
    private val levelGlyph = TextView(context)

    private val seekPill = LinearLayout(context)
    private val seekMain = TextView(context)
    private val seekSub = TextView(context)

    private val hideLevel = Runnable { fadeOut(levelPill) }
    private val hideSeek = Runnable { fadeOut(seekPill) }

    init {
        isClickable = false
        buildLevelPill(context)
        buildSeekPill(context)
    }

    private fun pillBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(0xCC000000.toInt())
        cornerRadius = context.dp(22).toFloat()
    }

    private fun buildLevelPill(c: Context) {
        levelPill.orientation = LinearLayout.VERTICAL
        levelPill.gravity = Gravity.CENTER_HORIZONTAL
        levelPill.setPadding(c.dp(14), c.dp(14), c.dp(14), c.dp(12))
        levelPill.visibility = View.GONE

        levelPercent.textSize = 14f
        levelPercent.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        levelPercent.setTextColor(PlayerTheme.ICE)
        levelPercent.gravity = Gravity.CENTER
        levelPercent.setShadowLayer(6f, 0f, 1f, 0xE6000000.toInt())
        levelPill.addView(levelPercent, LinearLayout.LayoutParams(
            c.dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))

        levelTrack.background = GradientDrawable().apply {
            setColor(0x66FFFFFF)
            cornerRadius = c.dp(3).toFloat()
        }
        levelFill.background = GradientDrawable().apply {
            setColor(PlayerTheme.FLAME)
            cornerRadius = c.dp(3).toFloat()
        }
        levelTrack.addView(levelFill, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        levelPill.addView(levelTrack, LinearLayout.LayoutParams(c.dp(6), c.dp(130)).apply {
            topMargin = c.dp(10)
            bottomMargin = c.dp(10)
        })

        levelGlyph.textSize = 16f
        levelGlyph.setTextColor(PlayerTheme.ICE)
        levelGlyph.setShadowLayer(6f, 0f, 1f, 0xE6000000.toInt())
        levelGlyph.gravity = Gravity.CENTER
        levelPill.addView(levelGlyph, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        addView(levelPill, LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.START))
    }

    private fun buildSeekPill(c: Context) {
        seekPill.orientation = LinearLayout.VERTICAL
        seekPill.gravity = Gravity.CENTER_HORIZONTAL
        seekPill.setPadding(c.dp(26), c.dp(14), c.dp(26), c.dp(14))
        seekPill.background = pillBackground()
        seekPill.visibility = View.GONE

        seekMain.textSize = 24f
        seekMain.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        seekMain.setTextColor(PlayerTheme.ICE)
        seekMain.gravity = Gravity.CENTER
        seekSub.textSize = 13f
        seekSub.setTextColor(PlayerTheme.ICE_DIM)
        seekSub.gravity = Gravity.CENTER
        seekPill.addView(seekMain)
        seekPill.addView(seekSub)
        addView(seekPill, LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    /**
     * The bar appears on the side opposite the finger so the hand never covers it:
     * brightness (left-side swipe) shows on the right, volume (right-side swipe) on the left.
     * [percent] is 0..100.
     */
    fun showLevel(kind: Int, percent: Int) {
        val p = percent.coerceIn(0, 100)
        val params = levelPill.layoutParams as LayoutParams
        params.gravity = Gravity.CENTER_VERTICAL or
                (if (kind == KIND_BRIGHTNESS) Gravity.END else Gravity.START)
        params.marginStart = context.dp(48)
        params.marginEnd = context.dp(48)
        levelPill.layoutParams = params
        levelGlyph.text = if (kind == KIND_BRIGHTNESS) "☀" else if (p == 0) "×" else "♪"
        levelPercent.text = "$p%"
        levelPill.contentDescription =
            (if (kind == KIND_BRIGHTNESS) "Brightness " else "Volume ") + "$p percent"
        val fillParams = levelFill.layoutParams
        fillParams.height = (context.dp(130) * (p / 100f)).toInt()
        levelFill.layoutParams = fillParams
        fadeIn(levelPill)
        ui.removeCallbacks(hideLevel)
        ui.postDelayed(hideLevel, 800L)
    }

    /** Horizontal-swipe seek preview: [deltaMs] is the change, [targetMs] the destination. */
    fun showSeek(deltaMs: Long, targetMs: Long, durationMs: Long) {
        val sign = if (deltaMs >= 0) "+" else "−"
        seekMain.text = sign + format(kotlin.math.abs(deltaMs))
        seekSub.text = if (durationMs > 0) "${format(targetMs)} / ${format(durationMs)}" else format(targetMs)
        seekPill.contentDescription = "Seek to ${format(targetMs)}"
        fadeIn(seekPill)
        ui.removeCallbacks(hideSeek)
    }

    /** Call when the swipe ends; the seek pill lingers briefly. */
    fun finishSeek() {
        ui.removeCallbacks(hideSeek)
        ui.postDelayed(hideSeek, 450L)
    }

    fun hideNow() {
        ui.removeCallbacks(hideLevel)
        ui.removeCallbacks(hideSeek)
        for (v in listOf<View>(levelPill, seekPill)) {
            v.animate().cancel()
            v.visibility = View.GONE
        }
    }

    override fun onDetachedFromWindow() {
        ui.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    private fun fadeIn(view: View) {
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        }
        view.animate().alpha(1f).setDuration(100L).start()
    }

    private fun fadeOut(view: View) {
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(180L).withEndAction {
            view.visibility = View.GONE
        }.start()
    }

    private fun format(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}
