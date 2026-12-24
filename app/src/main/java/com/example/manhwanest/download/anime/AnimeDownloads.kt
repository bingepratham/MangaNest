@file:Suppress("UnsafeOptInUsageError")

package com.example.manhwanest.download.anime

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** Process-wide owner of the anime download cache and manager. */
object AnimeDownloads {
    private const val FOLDER = "anime_downloads"
    private const val PARALLEL_EPISODES = 1
    private const val PARALLEL_SEGMENTS = 3

    private const val STABLE_MARKER = "x-manganest-stable-cache"
    private val VOLATILE_PARAMS = setOf(
        "token", "expires", "expiry", "exp", "e", "s", "st", "sig", "signature",
        "hash", "key", "policy", "key-pair-id"
    )

    private var database: StandaloneDatabaseProvider? = null
    private var cache: Cache? = null
    private var manager: DownloadManager? = null
    private val segmentExecutor by lazy { Executors.newFixedThreadPool(PARALLEL_SEGMENTS) }

    private fun database(context: Context): StandaloneDatabaseProvider =
        database ?: StandaloneDatabaseProvider(context.applicationContext).also { database = it }

    /** Only one SimpleCache may exist per folder, so every caller must use this one. */
    @JvmStatic
    @Synchronized
    fun cache(context: Context): Cache = cache ?: run {
        val app = context.applicationContext
        val folder = File(app.getExternalFilesDir(null) ?: app.filesDir, FOLDER)
        SimpleCache(folder, NoOpCacheEvictor(), database(app)).also { cache = it }
    }

    /** Call from the main thread. */
    @JvmStatic
    @Synchronized
    fun manager(context: Context): DownloadManager = manager ?: run {
        val app = context.applicationContext
        DownloadManager(app, DefaultDownloadIndex(database(app)), HeaderDownloaderFactory(cache(app)))
            .also {
                it.maxParallelDownloads = PARALLEL_EPISODES
                manager = it
            }
    }

    /** Headers travel inside DownloadRequest.data, so they survive an app restart. */
    @JvmStatic
    fun encodeHeaders(headers: Map<String, String>): ByteArray =
        JSONObject(headers + (STABLE_MARKER to "1")).toString().toByteArray(Charsets.UTF_8)

    /**
     * Cache keys that survive a new link: media files are keyed by episode and file name.
     * Playlists (loaded with FLAG_ALLOW_GZIP) keep the full URL so fresh ones are fetched.
     * Downloads made before this change keep Media3's default keys.
     */
    fun keyFactory(request: DownloadRequest): CacheKeyFactory {
        if (!decode(request.data).containsKey(STABLE_MARKER)) return CacheKeyFactory.DEFAULT
        return CacheKeyFactory { spec ->
            if (spec.key != null || spec.flags and DataSpec.FLAG_ALLOW_GZIP != 0) {
                CacheKeyFactory.DEFAULT.buildCacheKey(spec)
            } else {
                val uri = spec.uri
                val path = uri.pathSegments.takeLast(2).joinToString("/")
                val query = uri.queryParameterNames
                    .filter { it.lowercase() !in VOLATILE_PARAMS }
                    .sorted()
                    .joinToString("&") { "$it=${uri.getQueryParameter(it)}" }
                "${request.id}|$path?$query"
            }
        }
    }

    private fun decodeHeaders(data: ByteArray): Map<String, String> = decode(data) - STABLE_MARKER

    private fun decode(data: ByteArray): Map<String, String> = runCatching {
        val json = JSONObject(String(data, Charsets.UTF_8))
        json.keys().asSequence().associateWith { json.getString(it) }
    }.getOrDefault(emptyMap())

    /** Builds each downloader with that episode's own Referer / Origin headers. */
    private class HeaderDownloaderFactory(private val cache: Cache) : DownloaderFactory {
        override fun createDownloader(request: DownloadRequest): Downloader {
            val http = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(decodeHeaders(request.data))
            val cached = CacheDataSource.Factory()
                .setCache(cache)
                .setCacheKeyFactory(keyFactory(request))
                .setUpstreamDataSourceFactory(RateLimitDataSource.Factory(http))
            return DefaultDownloaderFactory(cached, segmentExecutor).createDownloader(request)
        }
    }
}
