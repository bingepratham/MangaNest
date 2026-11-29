package com.example.manhwanest.ui.nav

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.manhwanest.R
import java.util.function.BooleanSupplier

/** Pull-to-refresh for a tab. */
object PullToRefresh {

    /** For a tab whose root contains a NestedScrollView. */
    @JvmStatic
    fun wrap(context: Context, content: View, onRefresh: Runnable): SwipeRefreshLayout =
        wrap(context, content, BooleanSupplier {
            NavScroll.findScrollable(content)?.canScrollVertically(-1) ?: false
        }, onRefresh)

    /**
     * Wraps [content] in a themed SwipeRefreshLayout and returns the wrapper to use as the
     * fragment's view. [canScrollUp] says whether the page is scrolled away from the top (pulling
     * is only allowed at the top). The spinner shows for about a second: tabs reload several
     * independent sections, so there is no single "done" moment to wait for.
     */
    @JvmStatic
    fun wrap(context: Context, content: View, canScrollUp: BooleanSupplier, onRefresh: Runnable): SwipeRefreshLayout {
        val layout = SwipeRefreshLayout(context)
        layout.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        layout.setColorSchemeResources(R.color.orange)
        layout.setProgressBackgroundColorSchemeResource(R.color.surface_alt)
        layout.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        layout.setOnChildScrollUpCallback { _, _ -> canScrollUp.asBoolean }
        layout.setOnRefreshListener {
            onRefresh.run()
            layout.postDelayed({ layout.isRefreshing = false }, 1100)
        }
        return layout
    }
}
