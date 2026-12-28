package com.example.manhwanest.ui.lists

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.components.GlideImage
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.theme.AppColors

/*
 * The title cards shared by the Library and Search screens, in list and grid form, plus their
 * loading skeletons. Both screens feed them plain values, so a card looks identical everywhere.
 */

@Composable
internal fun NewBadge(count: Int) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.Orange)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            "$count new", color = AppColors.TextPrimary,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black
        )
    }
}

/**
 * @param meta     small line under the title (type, score...)
 * @param detail   bold line (progress such as "Ch 12 / 60"); empty = hidden
 * @param fraction progress bar 0..1, or null for no bar
 * @param newCount "N new" badge when > 0
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaListCard(
    title: String,
    imageUrl: String?,
    meta: String,
    detail: String,
    fraction: Float?,
    newCount: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onMenu: (() -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(16.dp)
    val origin = PosterOrigin.capture(imageUrl)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Surface)
            .border(1.dp, AppColors.Stroke, shape)
            .combinedClickable(
                onClick = { origin.record(); onClick() },
                onLongClick = onLongClick?.let { long ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        long()
                    }
                }
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlideImage(imageUrl, origin.modifier.width(66.dp).height(96.dp).clip(RoundedCornerShape(12.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = AppColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    meta,
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (detail.isNotEmpty() || newCount > 0) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (detail.isNotEmpty()) {
                        Text(
                            detail,
                            color = AppColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (newCount > 0) NewBadge(newCount)
                }
            }
            if (fraction != null) {
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(AppColors.Stroke)) {
                    if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).background(AppColors.Orange))
                }
            }
        }
        if (onMenu != null) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMenu)
                    .semantics { contentDescription = "More options" },
                contentAlignment = Alignment.Center
            ) { DotsIcon() }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaGridCard(
    title: String,
    imageUrl: String?,
    caption: String,
    fraction: Float?,
    newCount: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val origin = PosterOrigin.capture(imageUrl)
    Column(
        Modifier.combinedClickable(
            onClick = { origin.record(); onClick() },
            onLongClick = onLongClick?.let { long ->
                {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    long()
                }
            }
        )
    ) {
        Box(origin.modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(AppColors.SurfaceAlt)) {
            GlideImage(imageUrl, Modifier.fillMaxSize())
            if (newCount > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { NewBadge(newCount) }
            if (fraction != null) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.55f)))
                if (fraction > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).background(AppColors.Orange))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (caption.isNotEmpty()) {
            Text(
                caption,
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MediaListSkeleton(count: Int = 5) {
    ShimmerProvider {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(count) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.Surface)
                        .padding(10.dp)
                ) {
                    ShimmerBox(Modifier.width(66.dp).height(96.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        ShimmerBox(Modifier.fillMaxWidth(0.85f).height(14.dp), RoundedCornerShape(6.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.4f).height(11.dp), RoundedCornerShape(6.dp))
                        Spacer(Modifier.height(2.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.3f).height(12.dp), RoundedCornerShape(6.dp))
                        ShimmerBox(Modifier.fillMaxWidth().height(4.dp), RoundedCornerShape(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun MediaGridSkeleton(rows: Int = 3) {
    ShimmerProvider {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            repeat(rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) {
                        Column(Modifier.weight(1f)) {
                            ShimmerBox(Modifier.fillMaxWidth().aspectRatio(2f / 3f), RoundedCornerShape(12.dp))
                            Spacer(Modifier.height(6.dp))
                            ShimmerBox(Modifier.fillMaxWidth(0.9f).height(12.dp), RoundedCornerShape(6.dp))
                            Spacer(Modifier.height(4.dp))
                            ShimmerBox(Modifier.fillMaxWidth(0.5f).height(10.dp), RoundedCornerShape(6.dp))
                        }
                    }
                }
            }
        }
    }
}
