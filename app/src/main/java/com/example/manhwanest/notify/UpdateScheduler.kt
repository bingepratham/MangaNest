package com.example.manhwanest.notify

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
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(online()).build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
        return request.id
    }
}
