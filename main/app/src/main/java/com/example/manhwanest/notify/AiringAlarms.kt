package com.example.manhwanest.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object AiringAlarms {
    private const val ACTION = "com.example.manhwanest.action.AIRING_ALARM"
    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(c, 7612,
        Intent(c, AiringAlarmReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun scheduleNext(c: Context) {
        val next = AiringScheduleStore.all(c).filter { it.airingAt > System.currentTimeMillis()/1000 }.minByOrNull { it.airingAt } ?: run {
            val manager = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            manager.cancel(pending(c))
            return
        }
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = next.airingAt * 1000L + 1000L
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
                else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
            } else am.setExact(AlarmManager.RTC_WAKEUP, at, pending(c))
            AiringScheduleStore.markScheduled(c, next.mediaId, next.airingAt)
        } catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c)) }
    }
}
