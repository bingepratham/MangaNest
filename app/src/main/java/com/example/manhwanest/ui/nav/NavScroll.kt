package com.example.manhwanest.ui.nav

import android.view.View
import android.view.ViewGroup
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView

/** Finds a tab's main scrolling container and scrolls it to the top. */
object NavScroll {

    @JvmStatic
    fun toTop(root: View?) {
        when (val target = findScrollable(root)) {
            is NestedScrollView -> target.smoothScrollTo(0, 0)
            is RecyclerView -> target.smoothScrollToPosition(0)
        }
    }

    internal fun findScrollable(v: View?): View? {
        if (v is NestedScrollView || v is RecyclerView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findScrollable(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
