package com.example.manhwanest.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Live in-memory download progress, keyed by "title|chapter". The service writes to it, screens
 * observe [state]. Value -1 = queued (waiting), 0..1 = downloading. Absent = not in the queue.
 * Completed chapters are NOT tracked here: they are read from DownloadStorage on disk.
 */
object DownloadTracker {
    const val QUEUED = -1f

    private val _state = MutableStateFlow<Map<String, Float>>(emptyMap())
    val state: StateFlow<Map<String, Float>> = _state

    @JvmStatic
    fun key(title: String, chapter: String): String = "$title|$chapter"

    /** Marks a chapter as waiting. Never downgrades a chapter that is already downloading. */
    @JvmStatic
    fun queued(title: String, chapter: String) {
        val k = key(title, chapter)
        _state.update { it + (k to (it[k] ?: QUEUED)) }
    }

    @JvmStatic
    fun progress(title: String, chapter: String, fraction: Float) {
        val k = key(title, chapter)
        _state.update { it + (k to fraction.coerceIn(0f, 1f)) }
    }

    @JvmStatic
    fun clear(title: String, chapter: String) {
        val k = key(title, chapter)
        _state.update { it - k }
    }

    @JvmStatic
    fun clearAll() {
        _state.value = emptyMap()
    }

    @JvmStatic
    fun isActive(title: String, chapter: String): Boolean = _state.value.containsKey(key(title, chapter))
}
