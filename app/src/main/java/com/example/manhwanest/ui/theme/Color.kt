package com.example.manhwanest.ui.theme

import androidx.compose.ui.graphics.Color

/** Mirrors res/values/colors.xml so Views and Compose always look like the same app. */
object AppColors {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF141416)
    val SurfaceAlt = Color(0xFF1E1E22)
    val Stroke = Color(0xFF2E2E34)
    val Orange = Color(0xFFFF6A00)
    val OrangeLight = Color(0xFFFF8A33)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFADADB5)
    val TextMuted = Color(0xFF90909A)
    val NavBg = Color(0xFF0B0B0C)
    val TextSoft = Color(0xFFD7D7DD)
    val Divider = Color(0xFF222227)
    val Success = Color(0xFF34C759)
    val Danger = Color(0xFFFF4D43)

    /** Orange-tinted fill for selected and highlighted areas. */
    val OrangeContainer = Color(0xFF3A1C06)
    val OnOrangeContainer = Color(0xFFFFD9BF)

    /** Placeholder (skeleton) base color. */
    val SkeletonBase = SurfaceAlt
}

/** The same colors as plain ints, for classic Android views. */
object AppArgb {
    const val ORANGE: Int = 0xFFFF6A00.toInt()
    const val ORANGE_PRESSED: Int = 0xFFE05F00.toInt()
    const val NAV_BG: Int = 0xFF0B0B0C.toInt()
    const val SURFACE_ALT: Int = 0xFF1E1E22.toInt()
    const val TEXT_PRIMARY: Int = 0xFFF5F5F7.toInt()
    const val TEXT_SECONDARY: Int = 0xFFADADB5.toInt()
}