package com.example.manhwanest.player.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.content.res.ColorStateList
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * In-player yes/no question shown over the (paused) video, e.g. "Start watching?".
 * Playback stays paused until the host receives an answer. Swallows touches so video gestures
 * don't fire behind it; the system back button still leaves the player without answering.
 */
class PlayerPromptView(context: Context) : FrameLayout(context) {

    interface Host {
        fun onYes()
        fun onNo(dontAskAgain: Boolean)
    }

    private val titleText = TextView(context)
    private val messageText = TextView(context)
    private val yesButton = TextView(context)
    private val noButton = TextView(context)
    private val dontAsk = CheckBox(context)
    private var host: Host? = null

    init {
        visibility = View.GONE
        isClickable = true
        isFocusable = true
        setBackgroundColor(0xB3000000.toInt())

        val metrics = context.resources.displayMetrics
        val cardWidth = minOf(metrics.widthPixels - context.dp(32), context.dp(420))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(24), context.dp(22), context.dp(24), context.dp(20))
            background = GradientDrawable().apply {
                setColor(PlayerTheme.SURFACE)
                cornerRadius = context.dp(20).toFloat()
            }
        }

        card.addView(TextView(context).apply {
            text = "▶"
            gravity = Gravity.CENTER
            textSize = 20f
            setTextColor(Color.BLACK)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(PlayerTheme.FLAME)
            }
        }, LinearLayout.LayoutParams(context.dp(48), context.dp(48)))

        titleText.textSize = 18f
        titleText.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        titleText.gravity = Gravity.CENTER
        titleText.setTextColor(PlayerTheme.ICE)
        card.addView(titleText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(12) })

        messageText.textSize = 14f
        messageText.gravity = Gravity.CENTER
        messageText.setTextColor(PlayerTheme.ICE_DIM)
        card.addView(messageText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(6) })

        dontAsk.textSize = 13f
        dontAsk.setTextColor(PlayerTheme.ICE_DIM)
        dontAsk.minHeight = context.dp(44)
        dontAsk.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(PlayerTheme.FLAME, PlayerTheme.ICE_DIM))
        card.addView(dontAsk, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(12) })

        styleButton(context, yesButton, primary = true)
        styleButton(context, noButton, primary = false)
        yesButton.setOnClickListener { host?.onYes() }
        noButton.setOnClickListener { host?.onNo(dontAsk.isChecked) }
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(noButton,
            LinearLayout.LayoutParams(0, context.dp(48), 1f).apply { marginEnd = context.dp(10) })
        buttons.addView(yesButton, LinearLayout.LayoutParams(0, context.dp(48), 1f))
        card.addView(buttons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(12) })

        addView(card, LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    fun show(
        title: String, message: String, yesLabel: String, noLabel: String,
        dontAskLabel: String, host: Host
    ) {
        this.host = host
        dontAsk.text = dontAskLabel
        dontAsk.isChecked = false
        titleText.text = title
        messageText.text = message
        yesButton.text = yesLabel
        yesButton.contentDescription = yesLabel
        noButton.text = noLabel
        noButton.contentDescription = noLabel
        contentDescription = "$title $message"
        animate().cancel()
        if (visibility != View.VISIBLE) {
            alpha = 0f
            visibility = View.VISIBLE
        }
        animate().alpha(1f).setDuration(180L).start()
    }

    fun hide() {
        if (visibility != View.VISIBLE) return
        animate().cancel()
        animate().alpha(0f).setDuration(150L).withEndAction { visibility = View.GONE }.start()
    }

    private fun styleButton(c: Context, button: TextView, primary: Boolean) {
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = c.dp(14).toFloat()
        }
        button.gravity = Gravity.CENTER
        button.textSize = 14f
        button.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
        button.maxLines = 1
        button.setTextColor(if (primary) Color.BLACK else PlayerTheme.ICE)
        button.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed),
                fill(if (primary) com.example.manhwanest.ui.theme.AppArgb.ORANGE_PRESSED else PlayerTheme.ROW_PRESSED))
            addState(intArrayOf(), fill(if (primary) PlayerTheme.FLAME else PlayerTheme.ROW_FILL))
        }
    }
}
