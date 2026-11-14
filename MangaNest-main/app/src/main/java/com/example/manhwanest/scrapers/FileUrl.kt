package com.example.manhwanest.scrapers

import java.io.Serializable

/** A URL plus request headers required by some image/video hosts. */
data class FileUrl(
    val url: String,
    val headers: Map<String, String> = emptyMap()
) : Serializable {
    companion object {
        operator fun get(url: String?, headers: Map<String, String> = emptyMap()): FileUrl? =
            url?.takeIf { it.isNotBlank() }?.let { FileUrl(it, headers) }
    }
}
