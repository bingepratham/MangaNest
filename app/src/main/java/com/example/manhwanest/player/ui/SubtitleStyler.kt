package com.example.manhwanest.player.ui

import android.graphics.Color
import android.graphics.Typeface
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView

/**
 * Applies a [SubtitleStyle] to a SubtitleView.
 *
 * Embedded styles and font sizes are switched off so ASS/SSA colours, fonts and sizes
 * (and VTT/SRT span styling) from a source can no longer override the user's look.
 */
@UnstableApi
object SubtitleStyler {

    @JvmStatic
    fun apply(view: PlayerView, style: SubtitleStyle) {
        val subtitleView = view.subtitleView ?: return
        applyTo(subtitleView, style, style.sizeFraction)
    }

    /** [textFraction] lets the settings preview scale text to its smaller box. */
    @JvmStatic
    fun applyTo(subtitleView: SubtitleView, style: SubtitleStyle, textFraction: Float) {
        subtitleView.setApplyEmbeddedStyles(false)
        subtitleView.setApplyEmbeddedFontSizes(false)
        subtitleView.setFractionalTextSize(textFraction)
        subtitleView.setBottomPaddingFraction(style.bottomPaddingFraction)

        val alpha = (style.backgroundOpacity.coerceIn(0f, 1f) * 255f).toInt()
        val background = Color.argb(
            alpha,
            Color.red(style.backgroundColor),
            Color.green(style.backgroundColor),
            Color.blue(style.backgroundColor)
        )
        val edgeType = when (style.edge) {
            SubtitleStyle.EDGE_OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
            SubtitleStyle.EDGE_SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            else -> CaptionStyleCompat.EDGE_TYPE_NONE
        }
        subtitleView.setStyle(
            CaptionStyleCompat(
                style.textColor, background, Color.TRANSPARENT,
                edgeType, style.outlineColor, typefaceFor(style)
            )
        )
    }

    @JvmStatic
    fun typefaceFor(style: SubtitleStyle): Typeface =
        Typeface.create(style.fontFamily, if (style.bold) Typeface.BOLD else Typeface.NORMAL)
}
