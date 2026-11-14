package com.example.manhwanest.player.ui

import android.content.Context
import android.text.Layout
import androidx.media3.common.text.Cue
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

/**
 * Owns the global subtitle look for one player session.
 *
 * Styling (colour, font, size, edge, background) is applied to the SubtitleView by
 * [SubtitleStyler]. Placement is enforced here: every text cue, whatever its format or source,
 * is merged into one cue and re-positioned (top/centre/bottom + alignment), so ASS \pos tags
 * and per-source cue lines cannot move subtitles around or make cues overlap.
 * Image-based subtitles (PGS/DVB) are passed through untouched.
 *
 * Call [attach] after PlayerView.setPlayer(player) so this listener runs after the
 * PlayerView's own cue listener and wins.
 */
@UnstableApi
class SubtitleController(
    private val context: Context,
    private val playerView: PlayerView
) : Player.Listener {

    var style: SubtitleStyle = SubtitlePrefs.load(context)
        private set

    private var player: Player? = null

    fun attach(player: Player) {
        detach()
        this.player = player
        player.addListener(this)
        SubtitleStyler.apply(playerView, style)
        refreshCues()
    }

    fun detach() {
        player?.removeListener(this)
        player = null
    }

    /** Applies, persists and immediately re-renders the current cues with [newStyle]. */
    fun update(newStyle: SubtitleStyle) {
        style = newStyle
        SubtitlePrefs.save(context, newStyle)
        SubtitleStyler.apply(playerView, newStyle)
        refreshCues()
    }

    override fun onCues(cueGroup: CueGroup) {
        playerView.subtitleView?.setCues(normalize(cueGroup.cues))
    }

    private fun refreshCues() {
        val current = player ?: return
        playerView.subtitleView?.setCues(normalize(current.currentCues.cues))
    }

    /** Public so the settings preview renders through the exact same path. */
    fun normalize(cues: List<Cue>): List<Cue> {
        val bitmapCues = cues.filter { it.bitmap != null }
        val lines = cues.filter { it.bitmap == null }
            .mapNotNull { it.text?.toString()?.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return bitmapCues

        val alignment = when (style.alignment) {
            SubtitleStyle.ALIGN_LEFT -> Layout.Alignment.ALIGN_NORMAL
            SubtitleStyle.ALIGN_RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val builder = Cue.Builder()
            .setText(lines.joinToString("\n"))
            .setTextAlignment(alignment)
            .setSize(0.92f)
            .setPosition(0.5f)
            .setPositionAnchor(Cue.ANCHOR_TYPE_MIDDLE)
        when (style.position) {
            SubtitleStyle.POS_TOP ->
                builder.setLine(0.06f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
            SubtitleStyle.POS_CENTER ->
                builder.setLine(0.5f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_MIDDLE)
            else -> Unit // bottom: default placement, offset by the SubtitleView's bottom padding
        }
        return bitmapCues + builder.build()
    }
}
