package com.example.manhwanest.ui.feedback

enum class FeedbackKind { INFO, SUCCESS, ERROR }

internal data class FeedbackMessage(
    val id: Long,
    val text: String,
    val kind: FeedbackKind,
    val actionLabel: String?,
    val action: (() -> Unit)?,
    val durationMs: Long
)
