package com.example.manhwanest.ui.sheets

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.manhwanest.ui.theme.MangaNestTheme
import java.util.concurrent.atomic.AtomicLong

/**
 * App-wide bottom sheets (replace AlertDialog pickers and confirmations).
 *
 *   Sheets.pick(ctx, "Sort by", Sheets.labels(LABELS), selected, which -> ...);
 *   Sheets.pickChips(ctx, "All genres", genres, -1, which -> ...);
 *   Sheets.confirm(ctx, "Sign out?", "You'll need to log in again.", "Sign Out", true, () -> ...);
 *   Sheets.alert(ctx, "Couldn't load", "Try again?", "Retry", retry, "Back", back, false);
 *   Sheets.input(ctx, "Search by title", initial, "Title", "Search", "Reset", reset, text -> ...);
 *
 * One sheet at a time. If the screen can't host Compose (plain Activity, not AndroidX) each call
 * falls back to the old AlertDialog look, so every call site always works.
 */
object Sheets {

    private val ids = AtomicLong(0)
    private val main = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------------ helpers for Java

    @JvmStatic fun labels(items: Array<String>): List<SheetOption> = items.map { SheetOption(it) }
    @JvmStatic fun labels(items: List<String>): List<SheetOption> = items.map { SheetOption(it) }

    // ------------------------------------------------------------------ public API

    @JvmStatic
    fun pick(context: Context, title: String, options: List<SheetOption>, selectedIndex: Int, onPick: SheetPick) =
        present(context) { PickSpec(it, title, options, selectedIndex, false, onPick) }

    /** Like [pick], but rows can be changed afterwards through the returned [LiveOptions]. */
    @JvmStatic
    fun pickLive(
        context: Context, title: String, options: List<SheetOption>, selectedIndex: Int, onPick: SheetPick
    ): LiveOptions {
        val state = androidx.compose.runtime.mutableStateListOf<SheetOption>()
        state.addAll(options)
        present(context) { PickSpec(it, title, state, selectedIndex, false, onPick) }
        return LiveOptions(state)
    }

    @JvmStatic
    fun pickChips(context: Context, title: String, options: List<String>, selectedIndex: Int, onPick: SheetPick) =
        present(context) { PickSpec(it, title, labels(options), selectedIndex, true, onPick) }

    @JvmStatic
    fun confirm(context: Context, title: String, message: String?, confirmLabel: String, onConfirm: Runnable) =
        confirm(context, title, message, confirmLabel, false, onConfirm)

    @JvmStatic
    fun confirm(
        context: Context, title: String, message: String?, confirmLabel: String,
        destructive: Boolean, onConfirm: Runnable
    ) = present(context) {
        AlertSpec(it, title, message, confirmLabel, { onConfirm.run() }, "Cancel", null, true, destructive)
    }

    @JvmStatic
    fun alert(
        context: Context, title: String, message: String?,
        primaryLabel: String, onPrimary: Runnable?,
        secondaryLabel: String?, onSecondary: Runnable?,
        cancelable: Boolean
    ) = present(context) {
        AlertSpec(
            it, title, message, primaryLabel, onPrimary?.let { r -> { r.run() } },
            secondaryLabel, onSecondary?.let { r -> { r.run() } }, cancelable, false
        )
    }

    @JvmStatic
    fun input(
        context: Context, title: String, initial: String?, hint: String,
        primaryLabel: String, neutralLabel: String?, onNeutral: Runnable?, onSubmit: SheetText
    ) = present(context) {
        InputSpec(
            it, title, initial.orEmpty(), hint, primaryLabel, neutralLabel,
            onNeutral?.let { r -> { r.run() } }, onSubmit
        )
    }

    /**
     * The list-entry editor (status, progress, score) as a popup card. [onSave] receives the same
     * strings the old editor produced: the status label, the progress number and "" or 1-10.
     */
    @JvmStatic
    fun listEditor(
        context: Context, anime: Boolean, mediaTitle: String?, status: String,
        progress: Int, total: Int, score: Int, onSave: ListEditorSave
    ) = present(context) { EditorSpec(it, anime, mediaTitle, status, progress, total, score, onSave) }

    /**
     * A small branded loading card (bouncing egg over a nest) while something is built or fetched.
     * Call [LoadingHandle.dismiss] when done. If [onCancel] is given, back / tapping outside closes
     * it and runs [onCancel]; otherwise the card cannot be dismissed by the user.
     */
    @JvmStatic
    fun showLoading(context: Context, message: String, onCancel: Runnable?): LoadingHandle {
        val id = ids.incrementAndGet()
        val host = composeActivity(context)?.let { hostFor(it) }
        if (host != null) {
            val spec = LoadingSpec(id, message, onCancel?.let { r -> { r.run() } })
            onMain { host.show(spec) }
            return LoadingHandle { onMain { host.dismiss(id) } }
        }
        // screens that cannot host Compose: plain dialog
        var dialog: AlertDialog? = null
        anyActivity(context)?.let { a ->
            val b = AlertDialog.Builder(a).setMessage(message).setCancelable(onCancel != null)
            if (onCancel != null) b.setOnCancelListener { onCancel.run() }
            dialog = b.show()
        }
        return LoadingHandle { onMain { dialog?.dismiss() } }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    // ------------------------------------------------------------------ plumbing

    private fun present(context: Context, build: (Long) -> SheetSpec) {
        val run = {
            val spec = build(ids.incrementAndGet())
            val host = composeActivity(context)?.let { hostFor(it) }
            if (host != null) host.show(spec) else fallback(context, spec)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run() else main.post { run() }
    }

    private fun anyActivity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return if (c.isFinishing || c.isDestroyed) null else c
            c = c.baseContext
        }
        return null
    }

    private fun composeActivity(context: Context): Activity? {
        val a = anyActivity(context) ?: return null
        return if (a is LifecycleOwner && a.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) a else null
    }

    private fun hostFor(activity: Activity): Host? {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return null
        for (i in 0 until content.childCount) {
            val tagged = content.getChildAt(i).tag
            if (tagged is Host) return tagged
        }
        val host = Host(activity)
        // 0x0 view: the sheet itself lives in its own window, this only owns the composition
        content.addView(
            host.view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return host
    }

    private class Host(activity: Activity) {
        private val current = mutableStateOf<SheetSpec?>(null)
        private val dismissRequested = mutableStateOf(-1L)
        val view = ComposeView(activity)

        init {
            view.tag = this
            view.setContent {
                MangaNestTheme {
                    current.value?.let { spec ->
                        key(spec.id) {
                            SheetRoot(spec, dismissRequested.value == spec.id) {
                                if (current.value?.id == spec.id) current.value = null
                            }
                        }
                    }
                }
            }
        }

        fun show(spec: SheetSpec) { current.value = spec }

        /** Closes the card with this id (with its exit animation) if it is still the one showing. */
        fun dismiss(id: Long) { if (current.value?.id == id) dismissRequested.value = id }
    }

    // ------------------------------------------------------------------ AlertDialog fallback

    private fun fallback(context: Context, spec: SheetSpec) {
        val activity = anyActivity(context) ?: return
        when (spec) {
            is PickSpec -> AlertDialog.Builder(activity)
                .setTitle(spec.title)
                .setItems(spec.options.map { it.label }.toTypedArray()) { _, which -> spec.onPick.onPick(which) }
                .show()

            is AlertSpec -> {
                val b = AlertDialog.Builder(activity).setTitle(spec.title).setCancelable(spec.cancelable)
                spec.message?.let { b.setMessage(it) }
                b.setPositiveButton(spec.primaryLabel) { _, _ -> spec.onPrimary?.invoke() }
                spec.secondaryLabel?.let { l -> b.setNegativeButton(l) { _, _ -> spec.onSecondary?.invoke() } }
                b.show()
            }

            is LoadingSpec -> Unit   // handled by showLoading() itself
            is EditorSpec -> Unit    // the editor needs a Compose-capable screen

            is InputSpec -> {
                val input = EditText(activity)
                input.setSingleLine(true)
                input.inputType = InputType.TYPE_CLASS_TEXT
                input.setText(spec.initial)
                input.setSelection(input.text.length)
                val b = AlertDialog.Builder(activity)
                    .setTitle(spec.title)
                    .setView(input)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(spec.primaryLabel) { _, _ -> spec.onSubmit.onText(input.text.toString()) }
                spec.neutralLabel?.let { l -> b.setNeutralButton(l) { _, _ -> spec.onNeutral?.invoke() } }
                b.show()
            }
        }
    }
}
