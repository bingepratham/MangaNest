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
}
