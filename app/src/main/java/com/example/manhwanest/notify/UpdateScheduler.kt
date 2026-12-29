package com.example.manhwanest.notify

import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Schedules the background check for new episodes and chapters. */
object UpdateScheduler {
    private const val UNIQUE = "update-check"

    private fun online() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Every 3 hours while online. Safe to call on every launch: an existing schedule is kept. */
    @JvmStatic
    fun schedule(context: Context) {
        UpdateNotifier.ensureChannel(context)
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(3, TimeUnit.HOURS)
            .setConstraints(online())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** One immediate check ("Check now"); returns its id so the caller can wait for it. */
    @JvmStatic
    fun runNow(context: Context): UUID {
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(online())
            .setInputData(Data.Builder().putBoolean("force", true).build()).build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
        return request.id
    }

    /** On app launch: check right away; the 3-hour floor still applies. */
    @JvmStatic
    fun checkOnLaunch(context: Context) = refresh(context)

    /** A minute after the AniList list changes. Repeated changes collapse into one run. */
    @JvmStatic
    fun refreshSoon(context: Context) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "update-after-list-change", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(online())
                .setInitialDelay(1, TimeUnit.MINUTES)
                .setInputData(Data.Builder().putBoolean("force", true).build()).build()
        )
    }

    /** A run for after an alarm; the 3-hour floor still applies. */
    fun refresh(context: Context) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "update-after-alarm", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(online()).build()
        )
    }

    /** A run at the moment an episode airs. No network needed to post it. */
    fun enqueueAt(context: Context, mediaId: Int, airingAtSeconds: Long) {
        val delay = airingAtSeconds - System.currentTimeMillis() / 1000 + 2
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "airing-$mediaId", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateCheckWorker>()
                .setInitialDelay(delay.coerceAtLeast(0), TimeUnit.SECONDS).build()
        )
    }
}
