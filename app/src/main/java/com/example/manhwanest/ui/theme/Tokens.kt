package com.example.manhwanest.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Spacing scale. Use these instead of raw dp numbers in new UI. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
}

/** Corner radii that match the existing XML drawables (chips 20, tiles 14, posters 12, hero 20). */
object Radii {
    val poster = RoundedCornerShape(12.dp)
    val tile = RoundedCornerShape(14.dp)
    val card = RoundedCornerShape(16.dp)
    val hero = RoundedCornerShape(20.dp)
    val chip = RoundedCornerShape(20.dp)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}
