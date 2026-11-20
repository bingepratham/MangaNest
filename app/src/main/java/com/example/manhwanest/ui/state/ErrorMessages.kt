package com.example.manhwanest.ui.state

/** Turns raw network error strings (Volley/OkHttp toString()) into something a person can read. */
object ErrorMessages {

    @JvmStatic
    fun friendly(raw: String?): String {
        val e = raw.orEmpty()
        return when {
            e.contains("NoConnection", true) || e.contains("UnknownHost", true) ||
                e.contains("Unable to resolve", true) -> "No internet connection."
            e.contains("Timeout", true) -> "The request timed out. Please try again."
            e.contains("429") || e.contains("TooMany", true) ->
                "Too many requests right now. Wait a moment and retry."
            e.contains("ServerError", true) ->
                "The server is having trouble. Try again soon."
            else -> "Something went wrong. Please try again."
        }
    }

    /**
     * For messages that may already be human-written (e.g. "No results for X"): keep short readable
     * text as-is, but map raw network/exception strings to a friendly sentence.
     */
    @JvmStatic
    fun friendlyOrSelf(raw: String?): String {
        val e = raw?.trim().orEmpty()
        if (e.isEmpty()) return friendly(null)
        val techy = e.contains("Exception", true) || e.contains("com.android", true) ||
            e.contains("java.", true) || e.contains("Error:", true) || e.length > 140
        val network = e.contains("NoConnection", true) || e.contains("UnknownHost", true) ||
            e.contains("Timeout", true) || e.contains("ServerError", true) || e.contains("429")
        return if (techy || network) friendly(e) else e
    }
}
