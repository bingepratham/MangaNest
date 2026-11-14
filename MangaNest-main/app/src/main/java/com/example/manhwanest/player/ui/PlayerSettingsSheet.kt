package com.example.manhwanest.player.ui

import android.app.Activity

/** Grouped player settings: playback, display and subtitles. Changes apply immediately. */
object PlayerSettingsSheet {

    @JvmField
    val SPEEDS = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    const val ORIENTATION_LANDSCAPE = 0
    const val ORIENTATION_AUTO = 1
    const val ORIENTATION_PORTRAIT = 2

    interface Host {
        fun autoNext(): Boolean
        fun setAutoNext(enabled: Boolean)
        fun autoSkip(): Boolean
        fun setAutoSkip(enabled: Boolean)
        fun defaultSpeedIndex(): Int
        fun setDefaultSpeedIndex(index: Int)
        fun orientationMode(): Int
        fun setOrientationMode(mode: Int)
        fun openSubtitleAppearance()
        fun trackingAvailable(): Boolean
        fun signedIn(): Boolean
        fun tracking(): Boolean
        fun setTracking(enabled: Boolean)
        fun trackingStatus(): String
    }

    @JvmStatic
    fun show(activity: Activity, host: Host): PlayerSheet {
        val sheet = PlayerSheet(activity, "Settings")

        sheet.section("Playback")
        sheet.switchRow("Auto-next episode", host.autoNext()) { host.setAutoNext(it) }
        sheet.switchRow("Auto-skip intro & outro", host.autoSkip()) { host.setAutoSkip(it) }
        val speedLabels = SPEEDS.map { speed ->
            (if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()) + "x"
        }
        sheet.chipRow("Default speed", speedLabels, host.defaultSpeedIndex()) { host.setDefaultSpeedIndex(it) }

        sheet.section("Display")
        sheet.chipRow("Screen orientation", listOf("Landscape", "Auto-rotate", "Portrait"),
            host.orientationMode()) { host.setOrientationMode(it) }

        if (host.trackingAvailable()) {
            sheet.section("AniList")
            if (host.signedIn()) {
                sheet.switchRow("Track progress on AniList", host.tracking()) { host.setTracking(it) }
            }
            sheet.messageRow(host.trackingStatus())
        }

        sheet.section("Subtitles")
        sheet.actionRow("Subtitle appearance") {
            sheet.dismissNow()
            host.openSubtitleAppearance()
        }

        sheet.show()
        return sheet
    }
}
