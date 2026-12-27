package com.example.manhwanest.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One alarm for the next episode due, exact when Android allows it. */
object AiringAlarms {
    const val ACTION = "com.example.manhwanest.AIRING_ALARM"

    fun schedule(context: Context, mediaId: Int, airingAtSeconds: Long) {
        val at = airingAtSeconds * 1000 + 1000
        if (at <= System.currentTimeMillis()) return
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, AiringAlarmReceiver::class.java)
            .setAction(ACTION)
            .setData(Uri.parse("manganest://airing/next"))
        // One shared PendingIntent, so a new "next episode" replaces the old alarm.
        val pending = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
        try {
            if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } catch (e: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
}

/** Fires for the airing alarm, and after reboot, app update or a clock change. */
class AiringAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val result = goAsync()
        val lock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MangaNest:airing")
        lock.acquire(15_000)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Subscription.notifyDue(app)
                Subscription.armUpcoming(app)
                UpdateScheduler.refresh(app)
            } catch (e: Exception) {
                android.util.Log.e("Airing", "Alarm handling failed", e)
            } finally {
                if (lock.isHeld) lock.release()
                result.finish()
            }
        }
    }
}
