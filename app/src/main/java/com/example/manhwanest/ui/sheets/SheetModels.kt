package com.example.manhwanest.ui.sheets

enum class SheetOptionState { NORMAL, DIM, CURRENT }

/** One row in a picker sheet. [state] colors it (CURRENT = orange, DIM = muted, e.g. already read). */
class SheetOption @JvmOverloads constructor(
    val label: String,
    val subtitle: String? = null,
    val state: SheetOptionState = SheetOptionState.NORMAL,
    val badge: String? = null
)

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

internal class LoadingSpec(
    override val id: Long,
    val message: String,
    val onCancel: (() -> Unit)?
) : SheetSpec

/** Returned by Sheets.showLoading(); call dismiss() when the work is done. Safe to call twice. */
class LoadingHandle internal constructor(private val onDismiss: () -> Unit) {
    fun dismiss() = onDismiss()
}
