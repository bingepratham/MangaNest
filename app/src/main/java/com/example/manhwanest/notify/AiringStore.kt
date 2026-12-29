package com.example.manhwanest.notify

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Airing(
    val mediaId: Int, val title: String, val cover: String, val episode: Int,
    val airingAt: Long, val scheduledAt: Long = 0, val notifiedAt: Long = 0
)

data class MangaSub(
    val mediaId: Int, val source: String = "", val known: Set<String> = emptySet(),
    val highest: Double = 0.0, val link: String = "", val searchTitle: String = "",
    val lastChecked: Long = 0, val pending: Double = 0.0, val fails: Int = 0,
    val name: String = "", val cover: String = ""
)

/** The local database behind both kinds of alert. */
class AiringStore private constructor(context: Context) :
    SQLiteOpenHelper(context, "subscriptions.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE airing(mediaId INTEGER PRIMARY KEY, title TEXT, cover TEXT, " +
            "episode INTEGER, airingAt INTEGER, scheduledAt INTEGER, notifiedAt INTEGER)")
        db.execSQL("CREATE TABLE manga(mediaId INTEGER PRIMARY KEY, source TEXT, known TEXT, highest REAL)")
        addColumns(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) addColumns(db)
        // earlier rows may point at the wrong series: match every title again
        if (oldVersion < 3) db.execSQL("DELETE FROM manga")
    }

    private fun addColumns(db: SQLiteDatabase) {
        listOf(
            "link TEXT DEFAULT ''", "searchTitle TEXT DEFAULT ''", "lastChecked INTEGER DEFAULT 0",
            "pending REAL DEFAULT 0", "fails INTEGER DEFAULT 0", "name TEXT DEFAULT ''",
            "cover TEXT DEFAULT ''"
        ).forEach { db.execSQL("ALTER TABLE manga ADD COLUMN $it") }
    }

    fun airing(): List<Airing> = readableDatabase.rawQuery("SELECT * FROM airing", null).use { c ->
        buildList {
            while (c.moveToNext()) add(Airing(c.getInt(0), c.getString(1), c.getString(2),
                c.getInt(3), c.getLong(4), c.getLong(5), c.getLong(6)))
        }
    }

    fun put(a: Airing) {
        writableDatabase.replace("airing", null, ContentValues().apply {
            put("mediaId", a.mediaId); put("title", a.title); put("cover", a.cover)
            put("episode", a.episode); put("airingAt", a.airingAt)
            put("scheduledAt", a.scheduledAt); put("notifiedAt", a.notifiedAt)
        })
    }

    fun manga(): Map<Int, MangaSub> = readableDatabase.rawQuery(
        "SELECT mediaId, source, known, highest, link, searchTitle, lastChecked, pending, " +
            "fails, name, cover FROM manga", null
    ).use { c ->
        buildMap {
            while (c.moveToNext()) put(c.getInt(0), MangaSub(
                c.getInt(0), c.getString(1).orEmpty(),
                c.getString(2).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet(),
                c.getDouble(3), c.getString(4).orEmpty(), c.getString(5).orEmpty(),
                c.getLong(6), c.getDouble(7), c.getInt(8),
                c.getString(9).orEmpty(), c.getString(10).orEmpty()
            ))
        }
    }

    fun put(m: MangaSub) {
        writableDatabase.replace("manga", null, ContentValues().apply {
            put("mediaId", m.mediaId); put("source", m.source)
            put("known", m.known.joinToString("\n")); put("highest", m.highest)
            put("link", m.link); put("searchTitle", m.searchTitle)
            put("lastChecked", m.lastChecked); put("pending", m.pending)
            put("fails", m.fails); put("name", m.name); put("cover", m.cover)
        })
    }

    /** Drops titles that are no longer on the list. */
    fun prune(table: String, keep: Collection<Int>) {
        val condition = if (keep.isEmpty()) null else "mediaId NOT IN (${keep.joinToString()})"
        writableDatabase.delete(table, condition, null)
    }

    companion object {
        @Volatile private var instance: AiringStore? = null
        fun get(context: Context): AiringStore = instance ?: synchronized(this) {
            instance ?: AiringStore(context.applicationContext).also { instance = it }
        }
    }
}
