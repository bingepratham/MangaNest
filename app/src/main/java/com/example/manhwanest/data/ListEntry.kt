package com.example.manhwanest.data

import org.json.JSONObject

/** A calendar date as AniList stores it (all three parts together, or no date). */
data class FuzzyDate(val year: Int, val month: Int, val day: Int) {
    fun toJson(): JSONObject = JSONObject()
        .put("year", year).put("month", month).put("day", day)

    companion object {
        /** All three fields null: this is how AniList is told to CLEAR a date. */
        @JvmStatic
        fun clearedJson(): JSONObject = JSONObject()
            .put("year", JSONObject.NULL).put("month", JSONObject.NULL).put("day", JSONObject.NULL)

        @JvmStatic
        fun from(obj: JSONObject?): FuzzyDate? {
            if (obj == null) return null
            if (obj.isNull("year") || obj.isNull("month") || obj.isNull("day")) return null
            return FuzzyDate(obj.optInt("year"), obj.optInt("month"), obj.optInt("day"))
        }
    }
}

/**
 * One entry of the user's AniList list. [scoreRaw] is always 0-100 (AniList converts it to
 * whatever scoring style the user picked), so the app can show a plain 0-10 score for everyone.
 */
data class ListEntry(
    val id: Int?,
    val status: String,              // AniList enum: CURRENT, PLANNING, COMPLETED, ...
    val progress: Int,
    val scoreRaw: Int,
    val startedAt: FuzzyDate?,
    val completedAt: FuzzyDate?,
    val repeat: Int,
    val notes: String,
    val isPrivate: Boolean
) {
    fun toVariables(mediaId: Int): JSONObject = JSONObject().apply {
        put("mediaId", mediaId)
        put("status", status)
        put("progress", progress)
        put("scoreRaw", scoreRaw)
        put("repeat", repeat)
        put("notes", notes)
        put("private", isPrivate)
        put("startedAt", startedAt?.toJson() ?: FuzzyDate.clearedJson())
        put("completedAt", completedAt?.toJson() ?: FuzzyDate.clearedJson())
    }

    companion object {
        const val FIELDS = "id status progress score(format: POINT_100) repeat notes private " +
            "startedAt { year month day } completedAt { year month day }"

        @JvmStatic
        fun from(obj: JSONObject?): ListEntry? {
            if (obj == null) return null
            return ListEntry(
                id = if (obj.isNull("id")) null else obj.optInt("id"),
                status = obj.optString("status", "PLANNING"),
                progress = obj.optInt("progress", 0),
                scoreRaw = obj.optInt("score", 0),
                startedAt = FuzzyDate.from(obj.optJSONObject("startedAt")),
                completedAt = FuzzyDate.from(obj.optJSONObject("completedAt")),
                repeat = obj.optInt("repeat", 0),
                notes = if (obj.isNull("notes")) "" else obj.optString("notes", ""),
                isPrivate = obj.optBoolean("private", false)
            )
        }

        /** From a `Media { mediaListEntry { ... } }` response (null when not on the list). */
        @JvmStatic
        fun fromMediaResponse(response: JSONObject): ListEntry? {
            val media = response.optJSONObject("data")?.optJSONObject("Media") ?: return null
            return from(media.optJSONObject("mediaListEntry"))
        }

        /** From a `SaveMediaListEntry { ... }` response. */
        @JvmStatic
        fun fromSaveResponse(response: JSONObject): ListEntry? =
            from(response.optJSONObject("data")?.optJSONObject("SaveMediaListEntry"))
    }
}
