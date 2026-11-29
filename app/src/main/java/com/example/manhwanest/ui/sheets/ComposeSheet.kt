@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.manhwanest.ui.sheets

import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.MangaNestTheme
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * A general bottom sheet for any Compose content (the list editor has its own because it was
 * first). [content] receives `close`, which slides the sheet away and then runs a follow-up.
 */
object ComposeSheet {

    private val ids = AtomicLong(0)

    private class Request(val content: @Composable (close: (() -> Unit) -> Unit) -> Unit) {
        val id: Long = ids.incrementAndGet()
    }

    private class Host(activity: Activity) {
        val current = mutableStateOf<Request?>(null)
        val view = ComposeView(activity)

        init {
            view.tag = this
            view.setContent {
                MangaNestTheme {
                    current.value?.let { req ->
                        key(req.id) { SheetFrame(req) { if (current.value?.id == req.id) current.value = null } }
                    }
                }
            }
        }
    }

    /** @return false when the screen cannot host Compose (nothing is shown) */
    @JvmStatic
    fun show(activity: Activity, content: @Composable (close: (() -> Unit) -> Unit) -> Unit): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (activity !is LifecycleOwner || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return false
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        var host: Host? = null
        for (i in 0 until root.childCount) {
            val tag = root.childAt(i).tag
            if (tag is Host) host = tag
        }
        if (host == null) {
            host = Host(activity)
            root.addView(
                host.view,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        host.current.value = Request(content)
        return true
    }

    private fun ViewGroup.childAt(i: Int) = getChildAt(i)

    @Composable
    private fun SheetFrame(req: Request, onClosed: () -> Unit) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val close: (() -> Unit) -> Unit = { after ->
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                onClosed()
                after()
            }
        }
        ModalBottomSheet(
            onDismissRequest = onClosed,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = AppColors.Surface,
            contentColor = AppColors.TextPrimary,
            scrimColor = Color.Black.copy(alpha = 0.6f),
            dragHandle = {
                Box(
                    Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3A3A))
                )
            }
        ) {
            req.content(close)
        }
    }
}
