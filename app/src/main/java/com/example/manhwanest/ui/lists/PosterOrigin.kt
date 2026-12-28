package com.example.manhwanest.ui.lists

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.Motion

/**
 * Compose has no View to hand to an Activity transition, so a temporary ImageView is laid
 * exactly over the tapped poster and used as the shared element.
 */
internal object PosterOrigin {
    private var pending: Pair<android.graphics.Rect, String>? = null

    class Capture(private val url: String?) {
        var coordinates: LayoutCoordinates? = null
        val modifier: Modifier = Modifier.onGloballyPositioned { coordinates = it }

        fun record() {
            val c = coordinates?.takeIf { it.isAttached }
            pending = if (c == null || url.isNullOrBlank()) null else {
                val r = c.boundsInWindow()
                android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) to url
            }
        }
    }

    @Composable
    fun capture(url: String?): Capture = remember(url) { Capture(url) }

    fun open(activity: Activity, id: Int, type: String) {
        val intent = Intent(activity, DetailActivity::class.java).putExtra("id", id).putExtra("type", type)
        val origin = pending
        pending = null   // used once, so a later menu action never reuses old bounds
        val owner = activity as? ComponentActivity
        if (origin == null || owner == null || origin.first.isEmpty) {
            activity.startActivity(intent)
            return
        }
        val (bounds, url) = origin
        val root = activity.findViewById<FrameLayout>(android.R.id.content)
        val offset = IntArray(2).also { root.getLocationInWindow(it) }
        val ghost = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(ghost, FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left - offset[0]
            topMargin = bounds.top - offset[1]
        })

        var launched = false
        fun launch() {
            if (launched) return
            launched = true
            intent.putExtra(Motion.EXTRA_COVER, url)
            ghost.transitionName = Motion.POSTER
            activity.startActivity(intent, androidx.core.app.ActivityOptionsCompat
                .makeSceneTransitionAnimation(activity, ghost, Motion.POSTER).toBundle())
        }

        // keep the ghost for the return flight, then drop it
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            private var left = false
            override fun onPause(owner: LifecycleOwner) { left = true }
            override fun onResume(owner: LifecycleOwner) {
                if (!left) return
                owner.lifecycle.removeObserver(this)
                ghost.postDelayed({ root.removeView(ghost) }, 400)
            }
        })

        Glide.with(activity).load(url).dontAnimate()
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<Drawable>, first: Boolean): Boolean {
                    ghost.post { launch() }
                    return false
                }
                override fun onResourceReady(resource: Drawable, model: Any, target: Target<Drawable>?, source: DataSource, first: Boolean): Boolean {
                    ghost.post { launch() }
                    return false
                }
            })
            .into(ghost)
        ghost.postDelayed({ launch() }, 250)
    }
}
