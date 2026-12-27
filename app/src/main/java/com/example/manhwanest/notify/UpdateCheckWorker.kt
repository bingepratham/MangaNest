package com.example.manhwanest.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.manhwanest.AniListApi
import com.example.manhwanest.KotlinMangaSourceAdapter
import com.example.manhwanest.MediaParser
import com.example.manhwanest.Settings
import com.example.manhwanest.data.LibraryEntry
import com.example.manhwanest.data.LibraryParser
import com.example.manhwanest.scrapers.ParserNetwork
import com.example.manhwanest.sources.Chapter
import com.example.manhwanest.sources.MangaKatanaSource
import com.example.manhwanest.sources.MangaPillSource
import com.example.manhwanest.sources.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The 3-hour safety net, and the delayed job for each upcoming episode. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Subscription.perform(applicationContext, inputData.getBoolean("force", false))
        Result.success()
    }
}
