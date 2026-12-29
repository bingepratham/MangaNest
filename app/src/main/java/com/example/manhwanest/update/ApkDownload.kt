package com.example.manhwanest.update

import android.content.Context
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Downloads a release APK into the cache. A finished file is kept, so a retry can reuse it. */
internal class ApkDownload(context: Context, version: String, private val url: String) {

    private val app = context.applicationContext
    private val folder = File(app.cacheDir, "updates")
    val target = File(folder, "MangaNest-" + version.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")

    @Volatile private var call: Call? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    /** Blocking. [onProgress] gets 0..1, or -1 while the size is unknown. */
    @Throws(IOException::class)
    fun run(onProgress: (Float) -> Unit) {
        if (isThisApp(target)) return
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Couldn't create the download folder")
        folder.listFiles()?.forEach { it.delete() }

        val part = File(folder, "${System.nanoTime()}.part")
        try {
            val request = Request.Builder().url(url).header("User-Agent", "MangaNest").build()
            val current = client.newCall(request).also { call = it }
            if (cancelled) throw IOException("Cancelled")
            current.execute().use { response ->
                if (!response.isSuccessful) throw IOException("Download failed (${response.code})")
                val body = response.body ?: throw IOException("The download was empty")
                val total = body.contentLength()
                var done = 0L
                var shown = -1
                part.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            val percent = if (total > 0) (done * 100 / total).toInt() else -1
                            if (percent != shown || total <= 0) {
                                shown = percent
                                onProgress(if (total > 0) done.toFloat() / total else -1f)
                            }
                        }
                    }
                }
                if (total > 0 && done != total) throw IOException("The download stopped early")
            }
            if (!isThisApp(part)) throw IOException("That file isn't a MangaNest app")
            if (!part.renameTo(target)) throw IOException("Couldn't save the update")
        } finally {
            part.delete()
        }
    }

    private fun isThisApp(file: File): Boolean =
        file.isFile && app.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName == app.packageName

    private companion object {
        val client: OkHttpClient = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
