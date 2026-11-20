package com.example.manhwanest.ui.feedback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.manhwanest.R
import com.example.manhwanest.ui.theme.MangaNestTheme
import java.util.concurrent.atomic.AtomicLong

/**
 * App-wide feedback messages (replaces Toasts).
 *
 *   Feedback.success(ctx, "Saved");
 *   Feedback.error(ctx, "Couldn't load", "Retry", () -> reload());
 *   Feedback.info(ctx, "Source set as default");
 *
 * Pass an Activity (or any Context wrapping one). It draws a themed card above the bottom nav,
 * latest message wins. If there is no usable screen (application context, finishing activity, a
 * plain non-AndroidX Activity) it quietly falls back to a Toast, so nothing is ever lost.
 */
object Feedback {

    private val ids = AtomicLong(0)

    /** Bottom bars that messages must sit above. Add the id of any new bottom bar here. */
    private val ANCHOR_IDS = intArrayOf(R.id.bottomNav, R.id.detailBottomBar)
    private val main = Handler(Looper.getMainLooper())

    @JvmStatic fun info(context: Context, message: CharSequence) =
        post(context, message, FeedbackKind.INFO, null, null)

    @JvmStatic fun success(context: Context, message: CharSequence) =
        post(context, message, FeedbackKind.SUCCESS, null, null)

    @JvmStatic fun error(context: Context, message: CharSequence) =
        post(context, message, FeedbackKind.ERROR, null, null)

    @JvmStatic fun info(context: Context, message: CharSequence, actionLabel: String, action: Runnable) =
        post(context, message, FeedbackKind.INFO, actionLabel, action)

    @JvmStatic fun success(context: Context, message: CharSequence, actionLabel: String, action: Runnable) =
        post(context, message, FeedbackKind.SUCCESS, actionLabel, action)

    @JvmStatic fun error(context: Context, message: CharSequence, actionLabel: String, action: Runnable) =
        post(context, message, FeedbackKind.ERROR, actionLabel, action)

    // ------------------------------------------------------------------------------------------

    private fun post(
        context: Context,
        message: CharSequence,
        kind: FeedbackKind,
        actionLabel: String?,
        action: Runnable?
    ) {
        val text = message.toString()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatch(context, text, kind, actionLabel, action)
        } else {
            main.post { dispatch(context, text, kind, actionLabel, action) }
        }
    }

    private fun dispatch(
        context: Context,
        text: String,
        kind: FeedbackKind,
        actionLabel: String?,
        action: Runnable?
    ) {
        val host = usableActivity(context)?.let { hostFor(it) }
        if (host == null) {
            Toast.makeText(
                context.applicationContext, text,
                if (kind == FeedbackKind.ERROR) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            ).show()
            return
        }
        val base = when (kind) {
            FeedbackKind.ERROR -> 4200L
            FeedbackKind.SUCCESS -> 2800L
            FeedbackKind.INFO -> 3000L
        }
        host.show(
            FeedbackMessage(
                id = ids.incrementAndGet(),
                text = text,
                kind = kind,
                actionLabel = actionLabel,
                action = action?.let { { it.run() } },
                durationMs = if (actionLabel != null) maxOf(base, 5500L) else base
            )
        )
    }

    private fun usableActivity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) {
                val ok = !c.isFinishing && !c.isDestroyed &&
                    c is LifecycleOwner &&
                    c.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                return if (ok) c else null
            }
            c = c.baseContext
        }
        return null
    }

    private fun hostFor(activity: Activity): Host? {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return null
        for (i in 0 until content.childCount) {
            val tagged = content.getChildAt(i).tag
            if (tagged is Host) return tagged
        }
        val host = Host(activity)
        content.addView(
            host.view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.BOTTOM
            )
        )
        return host
    }

    /** One overlay per Activity; its view carries this object as its tag so we can find it again. */
    private class Host(activity: Activity) {
        private val current = mutableStateOf<FeedbackMessage?>(null)
        private val bottomOffsetPx = mutableIntStateOf(0)
        val view = ComposeView(activity)

        init {
            view.tag = this
            view.setContent {
                MangaNestTheme {
                    FeedbackLayer(
                        message = current.value,
                        bottomOffsetPx = bottomOffsetPx.intValue,
                        onDismiss = { id -> if (current.value?.id == id) current.value = null }
                    )
                }
            }
        }

        fun show(message: FeedbackMessage) {
            // wait one frame so a freshly added overlay is laid out before measuring offsets
            view.post {
                bottomOffsetPx.intValue = computeBottomOffset()
                current.value = message
            }
        }

        /**
         * Keep the card above whatever bar sits at the bottom of this screen: the main bottom nav,
         * the Detail screen's Info/Read tab bar, or the system navigation bar. The tallest wins.
         */
        private fun computeBottomOffset(): Int {
            val activity = view.context as? Activity
            val hostLoc = IntArray(2)
            view.getLocationInWindow(hostLoc)
            val hostBottom = hostLoc[1] + view.height

            var best = 0
            for (id in ANCHOR_IDS) {
                val bar = activity?.findViewById<View>(id) ?: continue
                if (!bar.isShown || bar.height <= 0) continue
                val barLoc = IntArray(2)
                bar.getLocationInWindow(barLoc)
                best = maxOf(best, hostBottom - barLoc[1])
            }
            if (best > 0) return best

            val insets = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime())
            return insets?.bottom ?: 0
        }
    }
}
