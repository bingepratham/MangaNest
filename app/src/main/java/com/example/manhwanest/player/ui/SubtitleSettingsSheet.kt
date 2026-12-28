package com.example.manhwanest.player.ui

import com.example.manhwanest.R
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import kotlin.math.roundToInt

/** Subtitle appearance sheet. Every change is applied live and persisted. */
@UnstableApi
object SubtitleSettingsSheet {

    private val FONT_LABELS = listOf("Sans", "Serif", "Mono", "Casual", "Condensed")
    private val FONT_FAMILIES = listOf("sans-serif", "serif", "monospace", "casual", "sans-serif-condensed")
    private val TEXT_COLORS = intArrayOf(
        0xFFF5F5F5.toInt(), 0xFFFFE066.toInt(), 0xFF7FDBFF.toInt(), 0xFFA8F0A0.toInt(), 0xFFFF6A00.toInt())
    private val BG_COLORS = intArrayOf(
        0xFF000000.toInt(), 0xFF1A1A1A.toInt(), 0xFF0B1B33.toInt(), 0xFF2A0B33.toInt())
    private val EDGE_COLORS = intArrayOf(
        0xFF000000.toInt(), 0xFF0B1B33.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF6A00.toInt())

    private const val SIZE_MIN_SCALE = 0.6f
    private const val SIZE_STEP = 0.05f
    private const val SIZE_STEPS = 24 // 0.6x .. 1.8x
    private const val OFFSET_STEPS = 20 // 0% .. 20% of player height

    /** @param referenceHeightPx height of the real player view, so the preview text scales like it. */
    @JvmStatic
    fun show(activity: Activity, controller: SubtitleController, referenceHeightPx: Int): PlayerSheet {
        val sheet = PlayerSheet(activity, activity.getString(R.string.p5_subtitle_appearance))
        val previewHeight = activity.dp(104)
        val reference = if (referenceHeightPx > 0) referenceHeightPx
        else activity.resources.displayMetrics.heightPixels
        var preview: SubtitleView? = null
        val sample = Cue.Builder().setText("Subtitles look like this\non every source").build()

        fun refreshPreview() {
            val view = preview ?: return
            val style = controller.style
            val fraction = (style.sizeFraction * reference / previewHeight).coerceAtMost(0.45f)
            SubtitleStyler.applyTo(view, style, fraction)
            view.setCues(controller.normalize(listOf(sample)))
        }

        fun change(transform: (SubtitleStyle) -> SubtitleStyle) {
            controller.update(transform(controller.style))
            refreshPreview()
        }

        fun buildContent() {
            sheet.clear()
            val s = controller.style

            // Preview on a dark "scene" so contrast is judged realistically.
            val box = FrameLayout(activity)
            box.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3A3A46.toInt(), 0xFF101015.toInt())
            ).apply { cornerRadius = activity.dp(14).toFloat() }
            val sv = SubtitleView(activity)
            preview = sv
            box.addView(sv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            box.contentDescription = activity.getString(R.string.p5_subtitle_preview)
            sheet.content.addView(box, android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, previewHeight
            ).apply { topMargin = activity.dp(8) })

            sheet.section("Text")
            sheet.chipRow("Font", FONT_LABELS,
                FONT_FAMILIES.indexOf(s.fontFamily).coerceAtLeast(0)) { i ->
                change { it.copy(fontFamily = FONT_FAMILIES[i]) }
            }
            sheet.chipRow("Weight", listOf("Regular", "Bold"), if (s.bold) 1 else 0) { i ->
                change { it.copy(bold = i == 1) }
            }
            val sizeProgress = ((s.sizeFraction / SubtitleStyle.DEFAULT_SIZE - SIZE_MIN_SCALE) / SIZE_STEP)
                .roundToInt().coerceIn(0, SIZE_STEPS)
            sheet.sliderRow("Size", SIZE_STEPS, sizeProgress,
                { p -> "${((SIZE_MIN_SCALE + p * SIZE_STEP) * 100).roundToInt()}%" }) { p ->
                change { it.copy(sizeFraction = SubtitleStyle.DEFAULT_SIZE * (SIZE_MIN_SCALE + p * SIZE_STEP)) }
            }
            sheet.colorRow(activity.getString(R.string.p5_text_colour), TEXT_COLORS, s.textColor) { c ->
                change { it.copy(textColor = c) }
            }

            sheet.section("Background")
            sheet.colorRow("Colour", BG_COLORS, s.backgroundColor) { c ->
                change { it.copy(backgroundColor = c) }
            }
            sheet.sliderRow("Opacity", 20, (s.backgroundOpacity * 20).roundToInt().coerceIn(0, 20),
                { p -> "${p * 5}%" }) { p ->
                change { it.copy(backgroundOpacity = p / 20f) }
            }

            sheet.section("Edge")
            var edgeColorRow: View? = null
            sheet.chipRow("Style", listOf("None", "Outline", "Shadow"), s.edge) { i ->
                change { it.copy(edge = i) }
                edgeColorRow?.visibility = if (i == SubtitleStyle.EDGE_NONE) View.GONE else View.VISIBLE
            }
            val edgeRow = sheet.colorRow(activity.getString(R.string.p5_edge_colour), EDGE_COLORS, s.outlineColor) { c ->
                change { it.copy(outlineColor = c) }
            }
            edgeRow.visibility = if (s.edge == SubtitleStyle.EDGE_NONE) View.GONE else View.VISIBLE
            edgeColorRow = edgeRow

            sheet.section("Placement")
            var offsetRow: View? = null
            sheet.chipRow("Position", listOf("Bottom", "Centre", "Top"), s.position) { i ->
                change { it.copy(position = i) }
                offsetRow?.visibility = if (i == SubtitleStyle.POS_BOTTOM) View.VISIBLE else View.GONE
            }
            sheet.chipRow("Alignment", listOf("Centre", "Left", "Right"), s.alignment) { i ->
                change { it.copy(alignment = i) }
            }
            val distanceRow = sheet.sliderRow(activity.getString(R.string.p5_distance_from_bottom), OFFSET_STEPS,
                (s.bottomPaddingFraction * 100).roundToInt().coerceIn(0, OFFSET_STEPS),
                { p -> "$p%" }) { p ->
                change { it.copy(bottomPaddingFraction = p / 100f) }
            }
            distanceRow.visibility = if (s.position == SubtitleStyle.POS_BOTTOM) View.VISIBLE else View.GONE
            offsetRow = distanceRow

            sheet.actionRow(activity.getString(R.string.p5_reset_to_defaults)) {
                controller.update(SubtitleStyle())
                buildContent()
            }
            box.post { refreshPreview() }
        }

        buildContent()
        sheet.show()
        return sheet
    }
}
