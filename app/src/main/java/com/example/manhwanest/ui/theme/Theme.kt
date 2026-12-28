package com.example.manhwanest.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MangaNestColors = darkColorScheme(
    primary = AppColors.Orange,
    onPrimary = AppColors.TextPrimary,
    secondary = AppColors.OrangeLight,
    onSecondary = AppColors.TextPrimary,
    background = AppColors.Bg,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceAlt,
    onSurfaceVariant = AppColors.TextSecondary,
    outline = AppColors.Stroke,
    outlineVariant = AppColors.Stroke,
    error = AppColors.Danger,
    onError = AppColors.TextPrimary,
    // Without these, Material falls back to its purple defaults.
    primaryContainer = AppColors.OrangeContainer,
    onPrimaryContainer = AppColors.OnOrangeContainer,
    secondaryContainer = AppColors.OrangeContainer,
    onSecondaryContainer = AppColors.OnOrangeContainer,
    tertiary = AppColors.OrangeLight,
    tertiaryContainer = AppColors.OrangeContainer,
    onTertiaryContainer = AppColors.OnOrangeContainer,
    surfaceTint = AppColors.Surface,
    surfaceContainerLowest = AppColors.Bg,
    surfaceContainerLow = AppColors.Surface,
    surfaceContainer = AppColors.Surface,
    surfaceContainerHigh = AppColors.SurfaceAlt,
    surfaceContainerHighest = AppColors.SurfaceAlt
)

private val MangaNestShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/** Every Compose surface in the app is wrapped in this. */
@Composable
fun MangaNestTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MangaNestColors,
        typography = AppTypography,
        shapes = MangaNestShapes,
        content = content
    )
}
