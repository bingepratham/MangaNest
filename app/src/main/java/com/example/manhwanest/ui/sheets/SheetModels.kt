package com.example.manhwanest.ui.sheets

enum class SheetOptionState { NORMAL, DIM, CURRENT }

/** A small status mark drawn before an option's label (used for live source health). */
enum class SheetIndicator { NONE, CHECKING, OK, WARN, ERROR }

/** One row in a picker sheet. [state] colors it (CURRENT = orange, DIM = muted, e.g. already read). */
class SheetOption @JvmOverloads constructor(
    val label: String,
    val subtitle: String? = null,
    val state: SheetOptionState = SheetOptionState.NORMAL,
    val badge: String? = null,
    val indicator: SheetIndicator = SheetIndicator.NONE
)

/** Handle returned by Sheets.pickLive(): change a row while the picker is open. Main thread only. */
class LiveOptions internal constructor(
    internal val list: androidx.compose.runtime.snapshots.SnapshotStateList<SheetOption>
) {
    fun set(index: Int, option: SheetOption) {
        if (index in list.indices) list[index] = option
    }
}

fun interface SheetPick { fun onPick(index: Int) }
fun interface SheetText { fun onText(text: String) }

internal sealed interface SheetSpec { val id: Long }

internal class PickSpec(
    override val id: Long,
    val title: String,
    val options: List<SheetOption>,
    val selectedIndex: Int,
    val chips: Boolean,
    val onPick: SheetPick
) : SheetSpec

internal class AlertSpec(
    override val id: Long,
    val title: String,
    val message: String?,
    val primaryLabel: String,
    val onPrimary: (() -> Unit)?,
    val secondaryLabel: String?,
    val onSecondary: (() -> Unit)?,
    val cancelable: Boolean,
    val destructive: Boolean
) : SheetSpec

internal class InputSpec(
    override val id: Long,
    val title: String,
    val initial: String,
    val hint: String,
    val primaryLabel: String,
    val neutralLabel: String?,
    val onNeutral: (() -> Unit)?,
    val onSubmit: SheetText
) : SheetSpec

fun interface ListEditorSave { fun onSave(status: String, progress: String, score: String) }

internal class EditorSpec(
    override val id: Long,
    val anime: Boolean,
    val mediaTitle: String?,
    val status: String,
    val progress: Int,
    val total: Int,            // 0 = unknown
    val score: Int,            // 0 = not scored
    val onSave: ListEditorSave
) : SheetSpec

internal class LoadingSpec(
    override val id: Long,
    val message: String,
    val onCancel: (() -> Unit)?
) : SheetSpec

/** Returned by Sheets.showLoading(); call dismiss() when the work is done. Safe to call twice. */
class LoadingHandle internal constructor(private val onDismiss: () -> Unit) {
    fun dismiss() = onDismiss()
}
