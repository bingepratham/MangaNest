package com.example.manhwanest.ui.detail

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.widget.NestedScrollView
import com.example.manhwanest.R
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.MangaNestTheme

/**
 * The Detail screen's scroll behaviour, shared by manga and anime:
 *  - the banner moves slower than the page (parallax) and fades;
 *  - a compact top bar with the title fades in once the header scrolls away.
 */
class DetailChrome(
    private val activity: Activity,
    private val scroll: NestedScrollView,
    private val banner: ImageView,
    private val title: TextView
) {
    private val density = activity.resources.displayMetrics.density
    private val collapse = mutableFloatStateOf(0f)
    private val titleState = mutableStateOf("")

    init {
        val host = scroll.parent as ViewGroup          // holds the scroller, back button, loader
        val back = host.findViewById<android.view.View>(R.id.btnDetailBack)

        // the top bar sits UNDER the back button
        val bar = ComposeView(activity)
        bar.isClickable = false
        bar.setContent {
            MangaNestTheme { CollapsedBar(collapse.floatValue, titleState.value) }
        }
        host.addView(
            bar,
            host.indexOfChild(back).coerceAtLeast(0),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
            )
        )

        scroll.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { _, _, y, _, _ -> onScroll(y) }
        )
        onScroll(scroll.scrollY)
    }

    /** Call after anything that can change the title. */
    fun refresh() {
        titleState.value = title.text?.toString().orEmpty()
    }

    private fun onScroll(y: Int) {
        val start = 200 * density
        val range = 90 * density
        collapse.floatValue = ((y - start) / range).coerceIn(0f, 1f)
        banner.translationY = y * 0.45f
        banner.alpha = 1f - 0.45f * collapse.floatValue
    }
}

@Composable
private fun CollapsedBar(progress: Float, title: String) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        Modifier
            .fillMaxWidth()
            .height(statusTop + 56.dp)
            .graphicsLayer { alpha = progress }
            .background(AppColors.Bg.copy(alpha = 0.96f))
    ) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(AppColors.Divider)
        )
        Text(
            title,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 68.dp, end = 16.dp, bottom = 17.dp),
            color = AppColors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
