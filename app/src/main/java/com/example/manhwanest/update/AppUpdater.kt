package com.example.manhwanest.update

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.example.manhwanest.BuildConfig
import com.example.manhwanest.Links
import com.example.manhwanest.ui.feedback.Feedback
import com.example.manhwanest.ui.sheets.Sheets
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Checks the latest GitHub release of BuildConfig.UPDATE_REPO ("owner/name"). */
object AppUpdater {

    private const val PREFS = "app_update"
    private const val MAX_NOTES = 600

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private class Release(val version: String, val notes: String, val url: String)

    /** Screens where a pop-up would get in the way; it waits for the next screen. */
    private val quietScreens = setOf(
        "SplashActivity", "LoginActivity", "ReaderActivity", "AnimePlayerActivity"
    )

    /** Offers a waiting update every time the app is opened or brought back. */
    @JvmStatic
    fun watch(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0
            private var rotating = false
            private var due = false

            override fun onActivityStarted(activity: Activity) {
                if (started++ == 0 && !rotating) due = true
                rotating = false
            }

            override fun onActivityStopped(activity: Activity) {
                started--
                rotating = activity.isChangingConfigurations
            }

            override fun onActivityResumed(activity: Activity) {
                if (!due || activity.javaClass.simpleName in quietScreens) return
                due = false
                onOpen(activity)
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private fun onOpen(activity: Activity) {
        // Coming back from the installer or its permission screen must not cover the download.
        if (BuildConfig.UPDATE_REPO.isBlank() || UpdateSheet.isOpen) return
        // Even if this check fails, a release found earlier is still offered.
        fetch(activity) { activityNow, _ ->
            if (!UpdateSheet.isOpen) cached(activityNow)?.let { prompt(activityNow, it) }
        }
    }

    /** The user asked, so every outcome gets an answer. */
    @JvmStatic
    fun checkNow(activity: Activity, onDone: Runnable) {
        if (BuildConfig.UPDATE_REPO.isBlank()) {
            Feedback.info(activity, "Update checks aren't set up in this build")
            return
        }
        Feedback.info(activity, "Checking for updates")
        fetch(activity) { activityNow, result ->
            onDone.run()
            val release = cached(activityNow)
            when {
                result.isFailure -> Feedback.error(
                    activityNow, result.exceptionOrNull()?.message ?: "Couldn't check for updates"
                )
                release != null -> prompt(activityNow, release)
                else -> Feedback.info(activityNow, "You're on the latest version (${BuildConfig.VERSION_NAME})")
            }
        }
    }

    /** Text for the settings row. */
    @JvmStatic
    fun summary(context: Context): String {
        val release = cached(context)
        return if (release != null) "Update available: ${release.version}"
        else "Version ${BuildConfig.VERSION_NAME}. Tap to check"
    }

    private fun fetch(activity: Activity, done: (Activity, Result<Unit>) -> Unit) {
        val app = activity.applicationContext
        val screen = WeakReference(activity)
        io.execute {
            val result = runCatching { download(app) }
            main.post {
                val a = screen.get()
                if (a != null && !a.isFinishing && !a.isDestroyed) done(a, result)
            }
        }
    }

    private fun download(context: Context) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MangaNest")
            .build()
        val body = try {
            client.newCall(request).execute().use { response ->
                if (response.code == 404) throw IOException("No published release found")
                if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}. Try again later")
                response.body?.string().orEmpty()
            }
        } catch (e: java.net.UnknownHostException) {
            throw IOException("No connection to GitHub")
        } catch (e: java.io.InterruptedIOException) {
            throw IOException("GitHub took too long to answer")
        }

        val json = JSONObject(body)
        val assets = json.optJSONArray("assets")
        var apk: String? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apk = asset.optString("browser_download_url")
                    break
                }
            }
        }
        prefs(context).edit()
            .putString("version", json.getString("tag_name").removePrefix("v").removePrefix("V"))
            .putString("notes", if (json.isNull("body")) "" else json.optString("body"))
            .putString("url", apk ?: json.getString("html_url"))
            .apply()
    }

    /** The stored release, only while it is newer than the installed app. */
    private fun cached(context: Context): Release? {
        val prefs = prefs(context)
        val version = prefs.getString("version", null) ?: return null
        val url = prefs.getString("url", null) ?: return null
        if (!VersionCompare.isNewer(version, BuildConfig.VERSION_NAME)) return null
        return Release(version, prefs.getString("notes", "").orEmpty(), url)
    }

    private fun prompt(activity: Activity, release: Release) {
        val notes = release.notes.trim().let {
            if (it.length > MAX_NOTES) it.take(MAX_NOTES).trimEnd() + "…" else it
        }
        Sheets.alert(
            activity, "Version ${release.version} is available",
            notes.ifEmpty { "You have ${BuildConfig.VERSION_NAME}." },
            "Update", Runnable {
                // A release with no APK attached only has its web page to offer.
                val inApp = release.url.endsWith(".apk", ignoreCase = true) &&
                    UpdateSheet.show(activity, release.version, release.url)
                if (!inApp) Links.open(activity, release.url)
            },
            "Later", null, true
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
