package com.example.manhwanest.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AiringAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AiringNotificationDelivery.deliverDue(app)
                AiringAlarms.scheduleNext(app)
                UpdateScheduler.runNow(app)
            } finally { pending.finish() }
        }
    }
}
