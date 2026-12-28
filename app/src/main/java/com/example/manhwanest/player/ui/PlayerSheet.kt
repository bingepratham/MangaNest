package com.example.manhwanest.player.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** MangaNest brand colours used by player UI. */
object PlayerTheme {
    val FLAME = com.example.manhwanest.ui.theme.AppArgb.ORANGE
    val OBSIDIAN = com.example.manhwanest.ui.theme.AppArgb.NAV_BG
    val CARBON = com.example.manhwanest.ui.theme.AppArgb.SURFACE_ALT
    val ICE = com.example.manhwanest.ui.theme.AppArgb.TEXT_PRIMARY
    val ICE_DIM = 0xB3F5F5F5.toInt()
    val ICE_FAINT = 0x66F5F5F5
    val SURFACE = 0xF21A1A1A.toInt()
    val ROW_FILL = 0x1FFFFFFF
    val ROW_PRESSED = 0x33FFFFFF
    const val SHEET_IN_MS = 220L
    const val SHEET_OUT_MS = 170L
}

internal fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/**
 * Reusable dark bottom sheet for the player: floating rounded panel, dimmed scrim,
 * slide-up animation, immersive (system bars stay hidden), cutout/inset aware.
 * Add rows with the helper functions, then call [show].
 */
class PlayerSheet(private val activity: Activity, titleText: String) {

    private val dialog = Dialog(activity)
    private val root = FrameLayout(activity)
    private val scrim = View(activity)
    private val scroll = ScrollView(activity)
    private val panel: LinearLayout
    val content = LinearLayout(activity)
    private var dismissing = false

    init {
        val margin = activity.dp(12)
        val metrics = activity.resources.displayMetrics
        val panelWidth = minOf(metrics.widthPixels - margin * 2, activity.dp(460))
        val maxHeight = (metrics.heightPixels * 0.86f).toInt()

        panel = object : LinearLayout(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(
                    widthMeasureSpec,
                    View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
                )
            }
        }
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true // swallow taps so they don't reach the scrim
        panel.background = GradientDrawable().apply {
            setColor(PlayerTheme.SURFACE)
            cornerRadius = activity.dp(20).toFloat()
        }

        // Header: title + close
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(20), activity.dp(8), activity.dp(8), activity.dp(4))
        }
        header.addView(TextView(activity).apply {
            text = titleText
            setTextColor(PlayerTheme.ICE)
            textSize = 18f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            maxLines = 1
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(activity).apply {
            text = "✕"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(PlayerTheme.ICE_DIM)
            contentDescription = "Close"
            background = pressDrawable(Color.TRANSPARENT, PlayerTheme.ROW_PRESSED, activity.dp(22).toFloat())
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)))
        panel.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content.orientation = LinearLayout.VERTICAL
        content.setPadding(activity.dp(20), activity.dp(4), activity.dp(20), activity.dp(20))
        scroll.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        panel.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        scrim.setBackgroundColor(0x99000000.toInt())
        scrim.setOnClickListener { dismiss() }
        root.addView(scrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(panel, FrameLayout.LayoutParams(
            panelWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = margin })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setDimAmount(0f)
            if (Build.VERSION.SDK_INT >= 28) {
                attributes = attributes.also {
                    it.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
    }

    // ---- rows ------------------------------------------------------------------------------

    fun clear() = content.removeAllViews()

    val isShowing: Boolean get() = dialog.isShowing

    /** Scrolls so [target] (any descendant of [content]) sits near the top. */
    fun scrollTo(target: View) {
        scroll.post {
            var y = 0
            var v: View = target
            while (v !== content) {
                y += v.top
                v = v.parent as? View ?: break
            }
            scroll.scrollTo(0, (y - activity.dp(80)).coerceAtLeast(0))
        }
    }

    fun messageRow(text: String): View = addView(TextView(activity).apply {
        this.text = text
        textSize = 14f
        setTextColor(PlayerTheme.ICE_DIM)
        setPadding(activity.dp(8), activity.dp(14), activity.dp(8), activity.dp(14))
    })

    /**
     * One selectable list row: check column, title (+ optional subtitle), optional trailing label.
     * Selection is shown with a check mark and bold title as well as the orange tint.
     */
    fun listRow(
        title: String, subtitle: String?, trailing: String?, selected: Boolean,
        enabled: Boolean, onClick: () -> Unit
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = activity.dp(52)
            setPadding(activity.dp(4), activity.dp(8), activity.dp(14), activity.dp(8))
            alpha = if (enabled) 1f else 0.45f
            contentDescription = if (selected) "$title, selected" else title
            background = if (selected) GradientDrawable().apply {
                setColor(0x26FF6A00)
                cornerRadius = activity.dp(14).toFloat()
                setStroke(activity.dp(1), 0x66FF6A00)
            } else pressDrawable(Color.TRANSPARENT, PlayerTheme.ROW_PRESSED, activity.dp(14).toFloat())
            setOnClickListener { if (enabled) onClick() }
        }
        row.addView(TextView(activity).apply {
            text = if (selected) "✓" else ""
            gravity = Gravity.CENTER
            textSize = 16f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            setTextColor(PlayerTheme.FLAME)
        }, LinearLayout.LayoutParams(activity.dp(32), ViewGroup.LayoutParams.WRAP_CONTENT))
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(activity).apply {
            text = title
            textSize = 15f
            typeface = if (selected) com.example.manhwanest.ui.theme.AppFonts.bold else com.example.manhwanest.ui.theme.AppFonts.regular
            setTextColor(PlayerTheme.ICE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) {
            column.addView(TextView(activity).apply {
                text = subtitle
                textSize = 12f
                setTextColor(PlayerTheme.ICE_DIM)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!trailing.isNullOrBlank()) {
            row.addView(TextView(activity).apply {
                text = trailing
                textSize = 12f
                typeface = com.example.manhwanest.ui.theme.AppFonts.bold
                setTextColor(PlayerTheme.ICE_DIM)
                setPadding(activity.dp(10), 0, 0, 0)
            })
        }
        addView(row)
        (row.layoutParams as LinearLayout.LayoutParams).bottomMargin = activity.dp(2)
        return row
    }

    fun addView(view: View): View {
        content.addView(view, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    fun section(label: String): View = addView(TextView(activity).apply {
        text = label.uppercase()
        textSize = 11f
        letterSpacing = 0.08f
        typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        setTextColor(PlayerTheme.ICE_FAINT)
        setPadding(0, activity.dp(18), 0, activity.dp(6))
    })

    private fun rowLabel(text: String): TextView = TextView(activity).apply {
        this.text = text
        textSize = 14f
        setTextColor(PlayerTheme.ICE)
    }

    private fun rowContainer(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, activity.dp(8), 0, activity.dp(8))
    }

    fun switchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, activity.dp(6), 0, activity.dp(6))
        }
        row.addView(rowLabel(label), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = Switch(activity).apply {
            isChecked = checked
            contentDescription = label
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(PlayerTheme.FLAME, com.example.manhwanest.ui.theme.AppArgb.TEXT_SECONDARY))
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x66FF6A00, 0x44FFFFFF))
            setOnCheckedChangeListener { _, isOn -> onChange(isOn) }
        }
        row.addView(toggle)
        return addView(row)
    }

    fun sliderRow(
        label: String, max: Int, progress: Int,
        valueText: (Int) -> String, onChange: (Int) -> Unit
    ): View {
        val row = rowContainer()
        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(rowLabel(label), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val value = TextView(activity).apply {
            textSize = 13f
            setTextColor(PlayerTheme.ICE_DIM)
            text = valueText(progress)
        }
        top.addView(value)
        row.addView(top)
        val bar = SeekBar(activity).apply {
            this.max = max
            this.progress = progress
            contentDescription = label
            progressTintList = ColorStateList.valueOf(PlayerTheme.FLAME)
            thumbTintList = ColorStateList.valueOf(PlayerTheme.FLAME)
            progressBackgroundTintList = ColorStateList.valueOf(0x44FFFFFF)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    value.text = valueText(p)
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        row.addView(bar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(40)))
        return addView(row)
    }

    fun chipRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val row = rowContainer()
        row.addView(rowLabel(label))
        val chips = ArrayList<TextView>()
        val strip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(8), 0, 0)
        }
        fun restyle(current: Int) {
            chips.forEachIndexed { i, chip -> styleChip(chip, options[i], i == current) }
        }
        options.forEachIndexed { index, option ->
            val chip = TextView(activity).apply {
                gravity = Gravity.CENTER
                textSize = 13f
                minimumHeight = activity.dp(40)
                setPadding(activity.dp(14), 0, activity.dp(14), 0)
                contentDescription = "$label: $option"
                setOnClickListener {
                    restyle(index)
                    onSelect(index)
                }
            }
            chips.add(chip)
            strip.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, activity.dp(40)
            ).apply { rightMargin = activity.dp(8) })
        }
        restyle(selected)
        val scroller = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(strip)
        }
        row.addView(scroller)
        return addView(row)
    }

    private fun styleChip(chip: TextView, option: String, selected: Boolean) {
        chip.text = if (selected) "✓  $option" else option
        chip.typeface = if (selected) com.example.manhwanest.ui.theme.AppFonts.bold else com.example.manhwanest.ui.theme.AppFonts.regular
        chip.setTextColor(if (selected) PlayerTheme.FLAME else PlayerTheme.ICE_DIM)
        chip.background = GradientDrawable().apply {
            cornerRadius = activity.dp(20).toFloat()
            if (selected) {
                setColor(0x33FF6A00)
                setStroke(activity.dp(1) + 1, PlayerTheme.FLAME)
            } else {
                setColor(PlayerTheme.ROW_FILL)
            }
        }
    }

    fun colorRow(label: String, colors: IntArray, selected: Int, onSelect: (Int) -> Unit): View {
        val row = rowContainer()
        row.addView(rowLabel(label))
        val strip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(8), 0, 0)
        }
        val swatches = ArrayList<TextView>()
        fun restyle(current: Int) {
            swatches.forEachIndexed { i, sw ->
                val on = colors[i] == current
                sw.text = if (on) "✓" else ""
                val light = (Color.red(colors[i]) * 299 + Color.green(colors[i]) * 587 +
                        Color.blue(colors[i]) * 114) / 1000 > 140
                sw.setTextColor(if (light) Color.BLACK else Color.WHITE)
                sw.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colors[i])
                    setStroke(
                        if (on) activity.dp(2) else activity.dp(1),
                        if (on) PlayerTheme.FLAME else 0x44FFFFFF)
                }
            }
        }
        colors.forEachIndexed { index, color ->
            val swatch = TextView(activity).apply {
                gravity = Gravity.CENTER
                textSize = 14f
                typeface = com.example.manhwanest.ui.theme.AppFonts.bold
                contentDescription = "$label option ${index + 1}"
                setOnClickListener {
                    restyle(color)
                    onSelect(color)
                }
            }
            swatches.add(swatch)
            strip.addView(swatch, LinearLayout.LayoutParams(activity.dp(40), activity.dp(40))
                .apply { rightMargin = activity.dp(10) })
        }
        restyle(selected)
        row.addView(strip)
        return addView(row)
    }

    fun actionRow(label: String, onClick: () -> Unit): View {
        val view = TextView(activity).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(PlayerTheme.ICE)
            minimumHeight = activity.dp(48)
            background = pressDrawable(PlayerTheme.ROW_FILL, PlayerTheme.ROW_PRESSED, activity.dp(14).toFloat())
            setOnClickListener { onClick() }
        }
        addView(view)
        (view.layoutParams as LinearLayout.LayoutParams).topMargin = activity.dp(16)
        return view
    }

    // ---- lifecycle -------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    fun show() {
        panel.alpha = 0f
        scrim.alpha = 0f
        dialog.window?.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        dialog.show()
        dialog.window?.let { w ->
            // Keep the player immersive: mirror the Activity's system-bar flags, then regain focus.
            w.decorView.systemUiVisibility = activity.window.decorView.systemUiVisibility
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        panel.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                panel.viewTreeObserver.removeOnPreDrawListener(this)
                panel.translationY = panel.height.toFloat() + activity.dp(24)
                panel.alpha = 1f
                panel.animate().translationY(0f).setDuration(PlayerTheme.SHEET_IN_MS)
                    .setInterpolator(DecelerateInterpolator()).start()
                scrim.animate().alpha(1f).setDuration(PlayerTheme.SHEET_IN_MS).start()
                return true
            }
        })
    }

    fun dismiss() {
        if (dismissing || !dialog.isShowing) return
        dismissing = true
        scrim.animate().alpha(0f).setDuration(PlayerTheme.SHEET_OUT_MS).start()
        panel.animate().translationY(panel.height.toFloat() + activity.dp(24))
            .setDuration(PlayerTheme.SHEET_OUT_MS)
            .withEndAction { dismissNow() }
            .start()
    }

    /** Immediate, non-animated close; safe to call from Activity lifecycle callbacks. */
    fun dismissNow() {
        try {
            if (dialog.isShowing) dialog.dismiss()
        } catch (e: IllegalArgumentException) {
            // window already detached
        }
    }

    private fun pressDrawable(normal: Int, pressed: Int, radius: Float): StateListDrawable {
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), fill(pressed))
            addState(intArrayOf(), fill(normal))
        }
    }
}
