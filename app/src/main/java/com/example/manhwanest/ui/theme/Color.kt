package com.example.manhwanest.ui.theme

import androidx.compose.ui.graphics.Color

/** Mirrors res/values/colors.xml so Views and Compose always look like the same app. */
object AppColors {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF121212)
    val SurfaceAlt = Color(0xFF1A1A1A)
    val Stroke = Color(0xFF2A2A2A)
    val Orange = Color(0xFFFF6A00)
    val OrangeLight = Color(0xFFFF8A33)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA0A0A0)
    val TextMuted = Color(0xFF6E6E6E)
    val NavBg = Color(0xFF0A0A0A)
    val Success = Color(0xFF34C759)
    val Danger = Color(0xFFFF5252)

    /** Placeholder (skeleton) base color. */
    val SkeletonBase = SurfaceAlt
}
