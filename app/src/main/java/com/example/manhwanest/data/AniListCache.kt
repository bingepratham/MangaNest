package com.example.manhwanest.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Two-level cache (memory + files in cacheDir) for AniList's public, user-independent queries.
 * It is what makes tabs open instantly on a cold start and keeps them usable on a bad network.
 * Entries are never trusted forever: see [FRESH_MS] and [MAX_AGE_MS].
 */
object AniListCache {
    /** Younger than this: served as-is, no network. */
    const val FRESH_MS = 15 * 60 * 1000L
    /** Older than this: ignored and deleted. */
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_FILES = 120

    class Entry(val json: String, val time: Long)

    private val memory = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 60
    }
    private val io = Executors.newSingleThreadExecutor()

    @JvmStatic
    fun keyFor(query: String, variables: String?): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest("$query|${variables.orEmpty()}".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    @JvmStatic
    @Synchronized
    fun get(context: Context, key: String): Entry? {
        val now = System.currentTimeMillis()
        memory[key]?.let {
            if (now - it.time <= MAX_AGE_MS) return it
            memory.remove(key)
        }
        val file = File(dir(context), key)
        if (!file.isFile) return null
        return try {
            val text = file.readText()
            val split = text.indexOf('\n')
            val time = text.substring(0, split).toLong()
            if (now - time > MAX_AGE_MS) {
                file.delete()
                null
            } else {
                Entry(text.substring(split + 1), time).also { memory[key] = it }
            }
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    @JvmStatic
    @Synchronized
    fun put(context: Context, key: String, json: String) {
        val entry = Entry(json, System.currentTimeMillis())
        memory[key] = entry
        val folder = dir(context)
        io.execute {
            try {
                File(folder, key).writeText("${entry.time}\n$json")
                prune(folder)
            } catch (_: Exception) {
                // the cache is an optimisation, never a failure
            }
        }
    }

    @JvmStatic
    @Synchronized
    fun clear(context: Context) {
        memory.clear()
        val folder = dir(context)
        io.execute { folder.listFiles()?.forEach { it.delete() } }
    }

    private fun dir(context: Context): File =
        File(context.applicationContext.cacheDir, "anilist").also { it.mkdirs() }

    private fun prune(folder: File) {
        val files = folder.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }
}
