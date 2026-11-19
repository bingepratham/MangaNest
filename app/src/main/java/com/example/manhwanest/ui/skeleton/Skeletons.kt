package com.example.manhwanest.ui.skeleton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.components.ShimmerBox
import com.example.manhwanest.ui.components.ShimmerProvider
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.Radii

/** Which placeholder layout to draw. Sizes match the real item layouts so nothing jumps. */
enum class SkeletonKind { HERO, POSTER_ROW, GENRE_GRID, EXPLORE_GRID }

@Composable
fun Skeleton(kind: SkeletonKind, modifier: Modifier = Modifier) {
    ShimmerProvider {
        Box(modifier.clearAndSetSemantics { contentDescription = "Loading" }) {
            when (kind) {
                SkeletonKind.HERO -> HeroSkeleton()
                SkeletonKind.POSTER_ROW -> PosterRowSkeleton()
                SkeletonKind.GENRE_GRID -> GenreGridSkeleton()
                SkeletonKind.EXPLORE_GRID -> ExploreGridSkeleton()
            }
        }
    }
}

@Composable
private fun Bar(width: Dp?, height: Dp, modifier: Modifier = Modifier) {
    val base = if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()
    ShimmerBox(
        modifier = modifier.then(base).height(height),
        shape = RoundedCornerShape(6.dp)
    )
}

// ---------------- hero (285dp tall card, 16dp side margins, 20dp corners) ----------------

@Composable
private fun HeroSkeleton() {
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ShimmerBox(Modifier.fillMaxSize(), Radii.hero, base = AppColors.Surface)
        Column(
            Modifier.align(Alignment.BottomStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Bar(width = 220.dp, height = 24.dp)
            Bar(width = 150.dp, height = 12.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) {
                    ShimmerBox(Modifier.width(64.dp).height(22.dp), RoundedCornerShape(11.dp))
                }
            }
            Bar(width = null, height = 10.dp, modifier = Modifier.padding(end = 32.dp))
            Bar(width = 200.dp, height = 10.dp)
        }
    }
}

// ---------------- poster row (104dp wide posters, 156dp tall) ----------------

@Composable
private fun PosterRowSkeleton() {
    LazyRow(
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = 20.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(List(6) { it }) {
            Column(Modifier.width(104.dp)) {
                ShimmerBox(Modifier.fillMaxWidth().height(156.dp), Radii.poster)
                Spacer(Modifier.height(8.dp))
                Bar(width = 84.dp, height = 12.dp)
                Spacer(Modifier.height(6.dp))
                Bar(width = 52.dp, height = 10.dp)
            }
        }
    }
}

// ---------------- genre tiles (3 columns, 52dp tall, 14dp corners) ----------------

@Composable
private fun GenreGridSkeleton() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        repeat(2) {
            Row(Modifier.fillMaxWidth()) {
                repeat(3) {
                    ShimmerBox(
                        Modifier.weight(1f).padding(4.dp).height(52.dp),
                        Radii.tile,
                        base = AppColors.Surface
                    )
                }
            }
        }
    }
}

// ---------------- explore grid (3 columns, 165dp posters) ----------------

@Composable
private fun ExploreGridSkeleton() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        repeat(2) {
            Row(Modifier.fillMaxWidth()) {
                repeat(3) {
                    Column(Modifier.weight(1f).padding(6.dp)) {
                        ShimmerBox(Modifier.fillMaxWidth().height(165.dp), Radii.poster)
                        Spacer(Modifier.height(8.dp))
                        Bar(width = null, height = 12.dp, modifier = Modifier.padding(end = 12.dp))
                        Spacer(Modifier.height(6.dp))
                        Bar(width = 48.dp, height = 10.dp)
                    }
                }
            }
        }
    }
}
