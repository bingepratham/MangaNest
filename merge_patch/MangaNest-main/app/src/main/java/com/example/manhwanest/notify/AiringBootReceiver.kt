package com.example.manhwanest.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android clears AlarmManager alarms on reboot and package replacement; restore the next airing. */
class AiringBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        AiringAlarms.scheduleNext(app)
        UpdateScheduler.schedule(app)
    }
}
