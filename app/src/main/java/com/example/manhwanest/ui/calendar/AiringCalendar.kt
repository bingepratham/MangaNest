package com.example.manhwanest.ui.calendar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AiringItem(
    val mediaId: Int, val title: String, val cover: String,
    val episode: Int, val time: Long, val status: String
)

/** Airing episodes of the anime on the user's AniList lists. */
object AiringCalendar {
    private var lists: Map<Int, String>? = null
    private val ranges = HashMap<String, List<AiringItem>>()

    fun clear() {
        lists = null
        ranges.clear()
    }

    /** Blocking; call on a background thread. Times are epoch milliseconds. */
    @Synchronized
    fun load(context: Context, from: Long, to: Long): List<AiringItem> {
        val token = context.getSharedPreferences("user", Context.MODE_PRIVATE).getString("token", null)
        if (token.isNullOrBlank()) error("Log in with AniList to see your calendar.")
        ranges["$from-$to"]?.let { return it }

        val mine = lists ?: myList(token).also { lists = it }
        if (mine.isEmpty()) return emptyList()

        val result = ArrayList<AiringItem>()
        var page = 1
        do {
            val data = query(
                token,
                "query(\$ids: [Int], \$from: Int, \$to: Int, \$page: Int) { Page(page: \$page, perPage: 50) { " +
                    "pageInfo { hasNextPage } airingSchedules(mediaId_in: \$ids, airingAt_greater: \$from, " +
                    "airingAt_lesser: \$to, sort: TIME) { episode airingAt media { id " +
                    "title { userPreferred } coverImage { medium } } } } }",
                JSONObject().put("ids", JSONArray(mine.keys))
                    .put("from", from / 1000 - 1).put("to", to / 1000).put("page", page)
            ).getJSONObject("Page")
            val rows = data.getJSONArray("airingSchedules")
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val media = row.getJSONObject("media")
                val id = media.getInt("id")
                result.add(
                    AiringItem(
                        id, media.getJSONObject("title").optString("userPreferred"),
                        media.optJSONObject("coverImage")?.optString("medium").orEmpty(),
                        row.getInt("episode"), row.getLong("airingAt") * 1000, mine[id].orEmpty()
                    )
                )
            }
            page++
        } while (data.getJSONObject("pageInfo").getBoolean("hasNextPage") && page <= 20)

        ranges["$from-$to"] = result
        return result
    }

    private fun myList(token: String): Map<Int, String> {
        val user = query(token, "query { Viewer { id } }", JSONObject())
            .getJSONObject("Viewer").getInt("id")
        val groups = query(
            token,
            "query(\$u: Int) { MediaListCollection(userId: \$u, type: ANIME, " +
                "status_in: [CURRENT, REPEATING, PLANNING]) { lists { entries { mediaId status } } } }",
            JSONObject().put("u", user)
        ).getJSONObject("MediaListCollection").getJSONArray("lists")
        val result = HashMap<Int, String>()
        for (i in 0 until groups.length()) {
            val entries = groups.getJSONObject(i).getJSONArray("entries")
            for (j in 0 until entries.length()) {
                val entry = entries.getJSONObject(j)
                result[entry.getInt("mediaId")] = entry.optString("status")
            }
        }
        return result
    }

    private fun query(token: String, text: String, variables: JSONObject): JSONObject {
        val connection = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")
            val body = JSONObject().put("query", text).put("variables", variables).toString()
            connection.outputStream.use { it.write(body.toByteArray()) }
            if (connection.responseCode != 200) error("AniList error ${connection.responseCode}")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .getJSONObject("data")
        } finally {
            connection.disconnect()
        }
    }
}
