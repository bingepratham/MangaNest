package com.example.manhwanest.player.ui

import com.example.manhwanest.R
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * In-player error panel shown over the video when playback fails: a plain-language message plus
 * Retry, Switch server and Back. Swallows touches so video gestures don't fire behind it.
 */
class PlayerErrorView(context: Context) : FrameLayout(context) {

    interface Host {
        fun onRetry()
        fun onSwitchServer()
        fun onBack()
    }

    private val messageText = TextView(context)
    private val codeText = TextView(context)
    private val card = LinearLayout(context)
    private var host: Host? = null

    init {
        visibility = View.GONE
        isClickable = true
        isFocusable = true
        setBackgroundColor(0xD9000000.toInt())

        val metrics = context.resources.displayMetrics
        val cardWidth = minOf(metrics.widthPixels - context.dp(32), context.dp(460))
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setPadding(context.dp(24), context.dp(22), context.dp(24), context.dp(20))
        card.background = GradientDrawable().apply {
            setColor(PlayerTheme.SURFACE)
            cornerRadius = context.dp(20).toFloat()
        }

        card.addView(TextView(context).apply {
            text = "!"
            gravity = Gravity.CENTER
            textSize = 22f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            setTextColor(PlayerTheme.FLAME)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x1FFF6A00)
                setStroke(context.dp(2), PlayerTheme.FLAME)
            }
        }, LinearLayout.LayoutParams(context.dp(48), context.dp(48)))

        card.addView(TextView(context).apply {
            text = context.getString(R.string.p5_playback_interrupted)
            textSize = 18f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            gravity = Gravity.CENTER
            setTextColor(PlayerTheme.ICE)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(12) })

        messageText.textSize = 14f
        messageText.gravity = Gravity.CENTER
        messageText.setTextColor(PlayerTheme.ICE_DIM)
        card.addView(messageText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(6) })

        codeText.textSize = 11f
        codeText.gravity = Gravity.CENTER
        codeText.setTextColor(PlayerTheme.ICE_FAINT)
        card.addView(codeText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(4) })

        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(button(context, context.getString(R.string.p5_retry), primary = true) { host?.onRetry() },
            LinearLayout.LayoutParams(0, context.dp(48), 1f).apply { marginEnd = context.dp(8) })
        buttons.addView(button(context, context.getString(R.string.p5_switch_server), primary = false) { host?.onSwitchServer() },
            LinearLayout.LayoutParams(0, context.dp(48), 1f).apply { marginEnd = context.dp(8) })
        buttons.addView(button(context, context.getString(R.string.p5_back), primary = false) { host?.onBack() },
            LinearLayout.LayoutParams(0, context.dp(48), 1f))
        card.addView(buttons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(18) })

        addView(card, LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    fun show(message: String, code: String, host: Host) {
        this.host = host
        messageText.text = message
        codeText.text = "Error code: $code"
        contentDescription = "Playback interrupted. $message"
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

    private fun button(c: Context, label: String, primary: Boolean, onClick: () -> Unit): TextView {
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = c.dp(14).toFloat()
        }
        return TextView(c).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            maxLines = 1
            setTextColor(if (primary) Color.BLACK else PlayerTheme.ICE)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed),
                    fill(if (primary) com.example.manhwanest.ui.theme.AppArgb.ORANGE_PRESSED else PlayerTheme.ROW_PRESSED))
                addState(intArrayOf(), fill(if (primary) PlayerTheme.FLAME else PlayerTheme.ROW_FILL))
            }
            contentDescription = label
            setOnClickListener { onClick() }
        }
    }
}
