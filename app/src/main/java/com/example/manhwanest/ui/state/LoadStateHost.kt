package com.example.manhwanest.ui.state

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import com.example.manhwanest.ui.skeleton.Skeleton
import com.example.manhwanest.ui.skeleton.SectionError
import com.example.manhwanest.ui.skeleton.SkeletonKind
import com.example.manhwanest.ui.theme.MangaNestTheme

/**
 * Adds a loading skeleton / retry state in front of an existing View (RecyclerView, ViewPager2...)
 * WITHOUT touching any XML: it inserts a ComposeView right before [content] in the same parent,
 * with the same size and margins, and swaps between the two.
 *
 *   host.showLoading()            skeleton visible, content hidden
 *   host.showContent()            skeleton gone, content fades in
 *   host.showError(msg, retry)    error card with a Retry button
 *
 * Starts idle (nothing visible, no animation running), so tabs that load lazily cost nothing
 * until they actually start loading.
 */
class LoadStateHost private constructor(
    private val content: View,
    private val kind: SkeletonKind
) {
    private sealed interface UiState {
        data object Idle : UiState
        data object Loading : UiState
        data class Error(val message: String, val onRetry: () -> Unit) : UiState
    }

    private val state = mutableStateOf<UiState>(UiState.Idle)
    private val host = ComposeView(content.context)
    private var placeholderShowing = false

    init {
        val parent = content.parent as ViewGroup
        val index = parent.indexOfChild(content)
        host.layoutParams = copyParams(content.layoutParams)
        host.visibility = View.GONE
        parent.addView(host, index)
        host.setContent { MangaNestTheme { Body() } }
    }

    @Composable
    private fun Body() {
        val current = state.value
        // Crossfade on the KIND of state, so a new retry lambda never restarts the fade.
        val key = when (current) {
            UiState.Idle -> 0
            UiState.Loading -> 1
            is UiState.Error -> 2
        }
        Crossfade(targetState = key, label = "loadState") { k ->
            when (k) {
                1 -> Skeleton(kind)
                2 -> (state.value as? UiState.Error)?.let {
                    SectionError(
                        message = it.message,
                        onRetry = it.onRetry,
                        fillHeight = kind == SkeletonKind.HERO
                    )
                }
                else -> Unit
            }
        }
    }

    fun showLoading() {
        state.value = UiState.Loading
        placeholderShowing = true
        host.visibility = View.VISIBLE
        content.visibility = View.GONE
    }

    @JvmOverloads
    fun showContent(animate: Boolean = true) {
        val wasPlaceholder = placeholderShowing
        placeholderShowing = false
        state.value = UiState.Idle
        host.visibility = View.GONE
        content.visibility = View.VISIBLE
        if (animate && wasPlaceholder) {
            content.alpha = 0f
            content.animate().alpha(1f).setDuration(240).start()
        } else {
            content.animate().cancel()
            content.alpha = 1f
        }
    }

    fun showError(message: String?, onRetry: Runnable) {
        state.value = UiState.Error(message ?: ErrorMessages.friendly(null)) { onRetry.run() }
        placeholderShowing = true
        host.visibility = View.VISIBLE
        content.visibility = View.GONE
    }

    private fun copyParams(src: ViewGroup.LayoutParams?): ViewGroup.LayoutParams = when (src) {
        is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(src)
        is ViewGroup.MarginLayoutParams -> ViewGroup.MarginLayoutParams(src)
        null -> ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        else -> ViewGroup.LayoutParams(src.width, src.height)
    }

    companion object {
        /** [content] must already be attached to a parent (call after the layout is inflated). */
        @JvmStatic
        fun attach(content: View, kind: SkeletonKind): LoadStateHost = LoadStateHost(content, kind)
    }
}
