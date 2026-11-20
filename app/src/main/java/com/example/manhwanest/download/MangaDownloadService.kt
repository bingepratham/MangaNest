package com.example.manhwanest.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.manhwanest.R
import com.example.manhwanest.scrapers.ParserNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Dantotsu-inspired chapter downloader adapted to MangaNest's scraper contract.
 * Scrapers remain responsible for resolving chapter pages; this service only fetches
 * the resolved page URLs and stores them in app-private storage.
 */
class MangaDownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workerJob: Job? = null
    private val pendingQueue = ArrayDeque<DownloadRequest>()
    private lateinit var notificationManager: NotificationManager

    private data class DownloadRequest(
        val title: String,
        val chapter: String,
        val source: String,
        val pages: List<DownloadPage>,
        val startId: Int
    )

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        ParserNetwork.initialize(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            workerJob?.cancel()
            pendingQueue.clear()
            DownloadTracker.clearAll()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val chapter = intent?.getStringExtra(EXTRA_CHAPTER).orEmpty()
        val source = intent?.getStringExtra(EXTRA_SOURCE).orEmpty()
        val pageData = intent?.getStringExtra(EXTRA_PAGE_DATA).orEmpty()
        val pages = parsePages(pageData)
        if (title.isBlank() || chapter.isBlank() || pages.isEmpty()) {
            if (workerJob == null) stopSelf(startId)
            return START_NOT_STICKY
        }

        pendingQueue.addLast(DownloadRequest(title, chapter, source, pages, startId))
        startForeground(NOTIFICATION_ID, notification("Queued ${pendingQueue.size} chapter(s)", 0, 0))
        if (workerJob?.isActive != true) {
            workerJob = serviceScope.launch {
                while (pendingQueue.isNotEmpty()) {
                    val task = pendingQueue.removeFirst()
                    try {
                        downloadChapter(task.title, task.chapter, task.source, task.pages)
                        notificationManager.notify(NOTIFICATION_ID, notification("Downloaded ${task.title} · ${task.chapter}", task.pages.size, task.pages.size, ongoing = false))
                    } catch (_: CancellationException) {
                        pendingQueue.clear()
                        DownloadTracker.clearAll()
                        notificationManager.notify(NOTIFICATION_ID, notification("Downloads cancelled", 0, 0, ongoing = false))
                        break
                    } catch (error: Exception) {
                        DownloadTracker.clear(task.title, task.chapter)
                        notificationManager.notify(NOTIFICATION_ID, notification("Failed ${task.chapter}: ${error.message ?: "network error"}", 0, 0, ongoing = false))
                        // Let visible screens clear any queued state and rescan completed items.
                        sendBroadcast(
                            Intent(ACTION_DOWNLOADS_CHANGED)
                                .setPackage(packageName)
                                .putExtra(EXTRA_TITLE, task.title)
                                .putExtra(EXTRA_CHAPTER, task.chapter)
                        )
                    }
                }
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun downloadChapter(title: String, chapter: String, source: String, pages: List<DownloadPage>) {
        val urls = pages.map { it.url }
        val output = chapterDirectory(this, title, chapter)
        if (!output.exists() && !output.mkdirs()) error("Cannot create download folder")
        // A partial previous attempt is not treated as a completed chapter.
        output.listFiles()?.filter { it.name.matches(Regex("page_\\d{4}\\.jpg")) }?.forEach { it.delete() }
        val completed = AtomicInteger(0)
        DownloadTracker.progress(title, chapter, 0f)
        val semaphore = Semaphore(MAX_PARALLEL)
        coroutineScope {
            pages.mapIndexed { index, page ->
                async {
                    semaphore.withPermit {
                    val target = File(output, "page_${String.format(Locale.US, "%04d", index + 1)}.jpg")
                    downloadWithRetry(page.url, target, page.headers)
                    val count = completed.incrementAndGet()
                    DownloadTracker.progress(title, chapter, count.toFloat() / urls.size)
                    notificationManager.notify(NOTIFICATION_ID, notification("$title · $chapter", count, urls.size))
                    }
                }
            }.awaitAll()
        }

        val metadata = JSONObject().apply {
            put("title", title)
            put("chapter", chapter)
            put("source", source)
            put("pageCount", urls.size)
            put("completedAt", System.currentTimeMillis())
        }
        // Publish metadata atomically so readers never see a half-written index entry.
        val metadataFile = File(output, METADATA_FILE)
        val pendingMetadata = File(output, "$METADATA_FILE.tmp")
        pendingMetadata.writeText(metadata.toString(2))
        if (metadataFile.exists() && !metadataFile.delete()) error("Cannot replace download metadata")
        if (!pendingMetadata.renameTo(metadataFile)) {
            pendingMetadata.delete()
            error("Cannot commit download metadata")
        }

        // Notify visible download screens that a complete chapter is now available.
        sendBroadcast(
            Intent(ACTION_DOWNLOADS_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_CHAPTER, chapter)
        )
        DownloadTracker.clear(title, chapter)
    }

    private suspend fun downloadWithRetry(url: String, target: File, headers: Map<String, String>) {
        var lastError: Exception? = null
        repeat(RETRY_COUNT) { attempt ->
            try {
                withContext(Dispatchers.IO) {
                    val requestBuilder = Request.Builder()
                        .url(url)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    headers.forEach { (name, value) -> requestBuilder.header(name, value) }
                    if (headers.keys.none { it.equals("Referer", true) }) {
                        val origin = runCatching { java.net.URL(url).let { "${it.protocol}://${it.host}/" } }.getOrNull()
                        if (origin != null) requestBuilder.header("Referer", origin)
                    }
                    ParserNetwork.okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) error("HTTP ${response.code}")
                        val body = response.body ?: error("Empty image response")
                        body.byteStream().use { input ->
                            FileOutputStream(target).use { output -> input.copyTo(output) }
                        }
                    }
                    if (target.length() <= 0L) error("Empty image response")
                }
                return
            } catch (error: Exception) {
                target.delete()
                lastError = error
                if (attempt < RETRY_COUNT - 1) kotlinx.coroutines.delay(700L * (attempt + 1))
            }
        }
        error("Unable to download page: ${lastError?.message ?: "unknown error"}")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Manga downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(
        text: String,
        progress: Int,
        total: Int,
        ongoing: Boolean = true
    ): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("MangaNest downloads")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(total, progress.coerceAtMost(total), total <= 0)
            .build()

    override fun onDestroy() {
        workerJob?.cancel()
        pendingQueue.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "manganest_manga_downloads"
        private const val NOTIFICATION_ID = 8401
        private const val MAX_PARALLEL = 3
        private const val RETRY_COUNT = 3
        private const val METADATA_FILE = ".manganest_download.json"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
        private const val ACTION_CANCEL = "com.example.manhwanest.download.CANCEL"
        const val ACTION_DOWNLOADS_CHANGED = "com.example.manhwanest.download.DOWNLOADS_CHANGED"
        private const val EXTRA_TITLE = "download_title"
        private const val EXTRA_CHAPTER = "download_chapter"
        private const val EXTRA_SOURCE = "download_source"
        private const val EXTRA_PAGE_DATA = "download_page_data"

        @JvmStatic
        fun enqueue(context: Context, title: String, chapter: String, source: String, pages: List<DownloadPage>) {
            require(pages.isNotEmpty()) { "No chapter pages to download" }
            DownloadTracker.queued(title, chapter)
            val pageData = org.json.JSONArray().apply {
                pages.forEach { page ->
                    put(JSONObject().apply {
                        put("url", page.url)
                        put("headers", JSONObject(page.headers))
                    })
                }
            }
            val intent = Intent(context, MangaDownloadService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CHAPTER, chapter)
                putExtra(EXTRA_SOURCE, source)
                putExtra(EXTRA_PAGE_DATA, pageData.toString())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        private fun parsePages(raw: String): List<DownloadPage> = runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val headersJson = item.optJSONObject("headers") ?: JSONObject()
                val headers = buildMap {
                    val keys = headersJson.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, headersJson.optString(key))
                    }
                }
                item.optString("url").takeIf { it.isNotBlank() }?.let { DownloadPage(it, headers) }
            }
        }.getOrDefault(emptyList())

        @JvmStatic
        fun chapterDirectory(context: Context, title: String, chapter: String): File {
            val base = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "MangaNest/Manga")
            return File(File(base, safeName(title)), safeName("Chapter $chapter"))
        }

        @JvmStatic
        fun isChapterDownloaded(context: Context, title: String, chapter: String): Boolean {
            val directory = chapterDirectory(context, title, chapter)
            val metadata = File(directory, METADATA_FILE)
            if (!metadata.isFile) return false
            val expected = runCatching { JSONObject(metadata.readText()).optInt("pageCount", 0) }.getOrDefault(0)
            val actual = directory.listFiles()?.count { it.name.matches(Regex("page_\\d{4}\\.jpg")) } ?: 0
            return expected > 0 && actual == expected
        }

        @JvmStatic
        fun localPageUris(context: Context, title: String, chapter: String): List<String> {
            if (!isChapterDownloaded(context, title, chapter)) return emptyList()
            return chapterDirectory(context, title, chapter).listFiles()
                ?.filter { it.name.matches(Regex("page_\\d{4}\\.jpg")) }
                ?.sortedBy { it.name }
                ?.map { it.toURI().toString() }
                ?: emptyList()
        }

        private fun safeName(value: String): String = value
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim().take(100).ifBlank { "Unknown" }
    }
}

/** Resolved image URL plus the exact request headers supplied by its scraper. */
data class DownloadPage @JvmOverloads constructor(val url: String, val headers: Map<String, String> = emptyMap())
