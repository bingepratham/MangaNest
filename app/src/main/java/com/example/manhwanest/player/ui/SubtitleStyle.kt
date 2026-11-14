package com.example.manhwanest.player.ui

import android.content.Context
import android.graphics.Color

/** The one subtitle look used for every source, format and server. */
data class SubtitleStyle(
    val fontFamily: String = FONT_SANS,
    val bold: Boolean = true,
    /** Text height as a fraction of the player height. */
    val sizeFraction: Float = DEFAULT_SIZE,
    val textColor: Int = 0xFFF5F5F5.toInt(),
    val backgroundColor: Int = Color.BLACK,
    /** 0f..1f, applied to [backgroundColor]. */
    val backgroundOpacity: Float = 0.35f,
    val edge: Int = EDGE_OUTLINE,
    val outlineColor: Int = Color.BLACK,
    val position: Int = POS_BOTTOM,
    val alignment: Int = ALIGN_CENTER,
    /** Distance from the bottom edge as a fraction of the player height (bottom position only). */
    val bottomPaddingFraction: Float = 0.08f
) {
    companion object {
        const val FONT_SANS = "sans-serif"
        const val DEFAULT_SIZE = 0.055f

        const val EDGE_NONE = 0
        const val EDGE_OUTLINE = 1
        const val EDGE_SHADOW = 2

        const val POS_BOTTOM = 0
        const val POS_CENTER = 1
        const val POS_TOP = 2

        const val ALIGN_CENTER = 0
        const val ALIGN_LEFT = 1
        const val ALIGN_RIGHT = 2
    }
}

/** Persists [SubtitleStyle] so it survives app restarts and source switches. */
object SubtitlePrefs {
    private const val FILE = "manganest_subtitle_style"

    @JvmStatic
    fun load(context: Context): SubtitleStyle {
        val d = SubtitleStyle()
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return SubtitleStyle(
            fontFamily = p.getString("font_family", d.fontFamily) ?: d.fontFamily,
            bold = p.getBoolean("bold", d.bold),
            sizeFraction = p.getFloat("size_fraction", d.sizeFraction).coerceIn(0.02f, 0.12f),
            textColor = p.getInt("text_color", d.textColor),
            backgroundColor = p.getInt("bg_color", d.backgroundColor),
            backgroundOpacity = p.getFloat("bg_opacity", d.backgroundOpacity).coerceIn(0f, 1f),
            edge = p.getInt("edge", d.edge).coerceIn(SubtitleStyle.EDGE_NONE, SubtitleStyle.EDGE_SHADOW),
            outlineColor = p.getInt("outline_color", d.outlineColor),
            position = p.getInt("position", d.position).coerceIn(SubtitleStyle.POS_BOTTOM, SubtitleStyle.POS_TOP),
            alignment = p.getInt("alignment", d.alignment).coerceIn(SubtitleStyle.ALIGN_CENTER, SubtitleStyle.ALIGN_RIGHT),
            bottomPaddingFraction = p.getFloat("bottom_padding", d.bottomPaddingFraction).coerceIn(0f, 0.3f)
        )
    }

    @JvmStatic
    fun save(context: Context, s: SubtitleStyle) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("font_family", s.fontFamily)
            .putBoolean("bold", s.bold)
            .putFloat("size_fraction", s.sizeFraction)
            .putInt("text_color", s.textColor)
            .putInt("bg_color", s.backgroundColor)
            .putFloat("bg_opacity", s.backgroundOpacity)
            .putInt("edge", s.edge)
            .putInt("outline_color", s.outlineColor)
            .putInt("position", s.position)
            .putInt("alignment", s.alignment)
            .putFloat("bottom_padding", s.bottomPaddingFraction)
            .apply()
    }
}
