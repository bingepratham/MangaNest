package com.example.manhwanest.notify

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Persistent equivalent of Saikou's AiringScheduleEntity/DAO; isolated from app user data. */
object AiringScheduleStore {
    data class Entry(val mediaId: Int, val title: String, val episode: Int, val airingAt: Long,
                     val lastNotifiedAt: Long = 0L, val scheduledAt: Long = 0L)
    private class Db(c: Context) : SQLiteOpenHelper(c, "airing_schedule.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE airing_schedule (mediaId INTEGER PRIMARY KEY, title TEXT NOT NULL, episodeNumber INTEGER NOT NULL, airingAt INTEGER NOT NULL, lastNotifiedAt INTEGER NOT NULL DEFAULT 0, scheduledAt INTEGER NOT NULL DEFAULT 0)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }
    @Volatile private var instance: Db? = null
    private fun db(c: Context): SQLiteDatabase = (instance ?: synchronized(this) { instance ?: Db(c.applicationContext).also { instance = it } }).writableDatabase
    @Synchronized fun all(c: Context): List<Entry> {
        val out = mutableListOf<Entry>()
        db(c).rawQuery("SELECT mediaId,title,episodeNumber,airingAt,lastNotifiedAt,scheduledAt FROM airing_schedule", null).use { cur ->
            while (cur.moveToNext()) out += Entry(cur.getInt(0),cur.getString(1),cur.getInt(2),cur.getLong(3),cur.getLong(4),cur.getLong(5))
        }
        return out
    }
    @Synchronized fun reconcile(c: Context, incoming: List<Entry>) {
        val old = all(c).associateBy { it.mediaId }
        val database = db(c); database.beginTransaction()
        try {
            incoming.forEach { row ->
                val prev = old[row.mediaId]
                val value = if (prev != null && prev.airingAt == row.airingAt) row.copy(lastNotifiedAt=prev.lastNotifiedAt, scheduledAt=prev.scheduledAt)
                    else row.copy(lastNotifiedAt=0L, scheduledAt=0L)
                val cv = ContentValues().apply {
                    put("mediaId",value.mediaId); put("title",value.title); put("episodeNumber",value.episode)
                    put("airingAt",value.airingAt); put("lastNotifiedAt",value.lastNotifiedAt); put("scheduledAt",value.scheduledAt)
                }
                database.insertWithOnConflict("airing_schedule",null,cv,SQLiteDatabase.CONFLICT_REPLACE)
            }
            val ids = incoming.map { it.mediaId }
            if (ids.isEmpty()) database.delete("airing_schedule",null,null)
            else database.delete("airing_schedule", "mediaId NOT IN (${ids.joinToString(",") { "?" }})", ids.map { it.toString() }.toTypedArray())
            database.setTransactionSuccessful()
        } finally { database.endTransaction() }
    }
    @Synchronized fun markNotified(c: Context, id: Int, airingAt: Long) { db(c).execSQL("UPDATE airing_schedule SET lastNotifiedAt=?, scheduledAt=0 WHERE mediaId=? AND airingAt=?", arrayOf(airingAt,id,airingAt)) }
    @Synchronized fun markScheduled(c: Context, id: Int, airingAt: Long) { db(c).execSQL("UPDATE airing_schedule SET scheduledAt=? WHERE mediaId=? AND airingAt=?", arrayOf(airingAt,id,airingAt)) }
    @Synchronized fun ready(c: Context, now: Long) = all(c).filter { it.airingAt <= now + 3 && it.lastNotifiedAt < it.airingAt }
}
