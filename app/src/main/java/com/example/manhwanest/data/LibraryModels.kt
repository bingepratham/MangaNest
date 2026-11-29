package com.example.manhwanest.data

import com.example.manhwanest.Manga
import com.example.manhwanest.MediaParser
import org.json.JSONObject

/** One title on the user's AniList, with the list information around it. */
class LibraryEntry(
    val manga: Manga,
    val status: String,        // AniList enum: CURRENT, PLANNING, COMPLETED, PAUSED, DROPPED, REPEATING
    val updatedAt: Long,       // when the user last touched the entry (epoch seconds)
    val userScore: Int,        // 0-100, 0 = not scored
    val behind: Int,           // anime only: aired episodes you have not watched yet
    val aired: Int = 0         // anime only: how many episodes have aired so far
) {
    val id: Int get() = manga.id
    val isAnime: Boolean get() = MediaParser.ANIME == manga.type

    /** Re-reading / re-watching counts as "in progress". */
    val bucket: String get() = if (status == "REPEATING") "CURRENT" else status
}

object LibraryParser {

    /** All non-custom lists of a MediaListCollection response (custom lists only repeat entries). */
    @JvmStatic
    fun parse(response: JSONObject, type: String): List<LibraryEntry> {
        val out = ArrayList<LibraryEntry>()
        val seen = HashSet<Int>()
        val lists = response.optJSONObject("data")
            ?.optJSONObject("MediaListCollection")?.optJSONArray("lists") ?: return out
        for (i in 0 until lists.length()) {
            val list = lists.optJSONObject(i) ?: continue
            if (list.optBoolean("isCustomList", false)) continue
            val entries = list.optJSONArray("entries") ?: continue
            for (k in 0 until entries.length()) {
                val e = entries.optJSONObject(k) ?: continue
                val media = e.optJSONObject("media") ?: continue
                val progress = e.optInt("progress", 0)
                val manga = MediaParser.parseMedia(media, type, progress) ?: continue
                if (!seen.add(manga.id)) continue
                val next = media.optJSONObject("nextAiringEpisode")?.optInt("episode", 0) ?: 0
                val behind = if (next > 1) (next - 1 - progress).coerceAtLeast(0) else 0
                out.add(
                    LibraryEntry(
                        manga = manga,
                        status = e.optString("status", "PLANNING"),
                        updatedAt = e.optLong("updatedAt", 0L),
                        userScore = e.optInt("score", 0),
                        behind = behind,
                        aired = if (next > 1) next - 1 else 0
                    )
                )
            }
        }
        return out
    }
}
