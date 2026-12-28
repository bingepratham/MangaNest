package com.example.manhwanest.scrapers

import android.content.Context
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Cache
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/** Shared HTTP client used by migrated Kotlin source parsers. */
object ParserNetwork {
    private val defaultHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Mobile Safari/537.36",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private lateinit var cache: Cache
    /** Keeps site session cookies between the watch-page and AJAX requests. */
    private val sessionCookieJar = object : CookieJar {
        private val cookies = ConcurrentHashMap<String, List<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) {
            if (newCookies.isEmpty()) return
            val now = System.currentTimeMillis()
            val current = cookies[url.host].orEmpty().filter { it.expiresAt > now }
                .associateBy { it.name }.toMutableMap()
            newCookies.forEach { cookie -> current[cookie.name] = cookie }
            cookies[url.host] = current.values.toList()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val current = cookies[url.host].orEmpty().filter { it.expiresAt > now && it.matches(url) }
            if (current.isEmpty()) cookies.remove(url.host)
            else cookies[url.host] = current
            return current
        }
    }
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var client: Requests
        private set

    @Synchronized
    fun initialize(context: Context) {
        if (::client.isInitialized) return
        cache = Cache(File(context.applicationContext.cacheDir, "scraper_http_cache"), 5L * 1024L * 1024L)
        okHttpClient = OkHttpClient.Builder()
            .cookieJar(sessionCookieJar)
            .followRedirects(true)
            .followSslRedirects(true)
            .cache(cache)
            .dns(PrivateDns.resolver(context.applicationContext))
            .addInterceptor(CloudflareInterceptor(context, sessionCookieJar))
            .build()
        client = Requests(
            okHttpClient,
            defaultHeaders,
            defaultCacheTime = 6,
            defaultCacheTimeUnit = TimeUnit.HOURS,
            responseParser = ParserJsonResponseParser
        )
    }

    fun requireInitialized(): Requests {
        check(::client.isInitialized) {
            "ParserNetwork is not initialized. Call ParserNetwork.initialize(applicationContext) first."
        }
        return client
    }
}

private object ParserJsonResponseParser : ResponseParser {
    @OptIn(InternalSerializationApi::class)
    override fun <T : Any> parse(text: String, kClass: KClass<T>): T =
        ParserNetwork.json.decodeFromString(kClass.serializer(), text)

    override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? =
        runCatching { parse(text, kClass) }.getOrNull()

    override fun writeValueAsString(obj: Any): String = ParserNetwork.json.encodeToString(obj)
}
