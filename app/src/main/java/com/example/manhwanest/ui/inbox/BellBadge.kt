package com.example.manhwanest.ui.inbox

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/** Puts a small orange unread counter on the corner of the Home bell. */
class BellBadge private constructor(private val badge: TextView) {

    fun set(count: Int) {
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
        badge.text = if (count > 9) "9+" else count.toString()
    }

    companion object {
        /** Wraps [bell] in a FrameLayout (same place, same size) and adds the badge on top of it. */
        @JvmStatic
        fun attach(bell: View): BellBadge {
            val parent = bell.parent as ViewGroup
            val index = parent.indexOfChild(bell)
            val params = bell.layoutParams
            parent.removeView(bell)

            val context = bell.context
            val density = context.resources.displayMetrics.density
            val frame = FrameLayout(context)
            frame.layoutParams = params
            frame.addView(bell, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

            val badge = TextView(context)
            badge.setTextColor(Color.WHITE)
            badge.textSize = 9f
            badge.typeface = com.example.manhwanest.ui.theme.AppFonts.bold
            badge.gravity = Gravity.CENTER
            badge.minWidth = (16 * density).toInt()
            badge.setPadding((4 * density).toInt(), 0, (4 * density).toInt(), 0)
            badge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8 * density
                setColor(com.example.manhwanest.ui.theme.AppArgb.ORANGE)
                setStroke((1.5f * density).toInt(), Color.BLACK)
            }
            badge.visibility = View.GONE
            frame.addView(
                badge,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, (16 * density).toInt(), Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = (3 * density).toInt()
                    marginEnd = (2 * density).toInt()
                }
            )
            parent.addView(frame, index)
            return BellBadge(badge)
        }
    }
}
