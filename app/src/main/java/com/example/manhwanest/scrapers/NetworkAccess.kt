package com.example.manhwanest.scrapers

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Optional DNS over HTTPS for scraper requests. A change applies after an app restart. */
object PrivateDns {
    @JvmField val OPTIONS = arrayOf("Off (system DNS)", "Google", "Cloudflare", "AdGuard")

    private fun prefs(context: Context) = context.getSharedPreferences("network", Context.MODE_PRIVATE)

    @JvmStatic fun selected(context: Context): Int = prefs(context).getInt("dns", 0).coerceIn(0, 3)

    @JvmStatic fun select(context: Context, value: Int) = prefs(context).edit().putInt("dns", value).apply()

    fun resolver(context: Context): Dns {
        val (url, addresses) = when (selected(context)) {
            1 -> "https://dns.google/dns-query" to listOf("8.8.8.8", "8.8.4.4")
            2 -> "https://cloudflare-dns.com/dns-query" to listOf("1.1.1.1", "1.0.0.1")
            3 -> "https://dns.adguard.com/dns-query" to listOf("94.140.14.140", "94.140.14.141")
            else -> return Dns.SYSTEM
        }
        return DnsOverHttps.Builder()
            .client(OkHttpClient())
            .url(url.toHttpUrl())
            .bootstrapDnsHosts(addresses.map { InetAddress.getByName(it) })
            .build()
    }
}

/**
 * When Cloudflare answers with a challenge, loads the page in a hidden WebView until it
 * hands out a clearance cookie, then repeats the request. Interactive captchas still fail.
 */
class CloudflareInterceptor(context: Context, private val jar: CookieJar) : Interceptor {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val challenged = response.code in listOf(403, 503) &&
            (response.header("cf-mitigated") == "challenge" ||
                response.header("Server").orEmpty().contains("cloudflare", ignoreCase = true))
        if (!challenged || Looper.myLooper() == Looper.getMainLooper()) return response

        val url = request.url
        val clearance = solve(url.toString(), request.header("User-Agent")) ?: return response
        val cookie = Cookie.parse(url, "cf_clearance=$clearance") ?: return response
        jar.saveFromResponse(url, listOf(cookie))
        response.close()
        return chain.proceed(request)
    }

    private fun clearanceFor(url: String): String? =
        CookieManager.getInstance().getCookie(url)?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("cf_clearance=") }?.substringAfter('=')

    @SuppressLint("SetJavaScriptEnabled")
    @Synchronized
    private fun solve(url: String, userAgent: String?): String? {
        val done = CountDownLatch(1)
        var view: WebView? = null
        var result: String? = null
        var before: String? = null
        val poll = object : Runnable {
            override fun run() {
                val now = clearanceFor(url)
                if (now != null && now != before) {
                    result = now
                    done.countDown()
                } else main.postDelayed(this, 500)
            }
        }
        main.post {
            try {
                before = clearanceFor(url)   // an old cookie that was just refused
                view = WebView(app).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    if (!userAgent.isNullOrBlank()) settings.userAgentString = userAgent
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
                main.postDelayed(poll, 500)
            } catch (e: Exception) {
                Log.e("Cloudflare", "WebView unavailable", e)
                done.countDown()
            }
        }
        val solved = done.await(25, TimeUnit.SECONDS)
        main.post {
            main.removeCallbacks(poll)
            view?.destroy()
        }
        Log.i("Cloudflare", "Challenge for $url solved=$solved")
        return result
    }
}
