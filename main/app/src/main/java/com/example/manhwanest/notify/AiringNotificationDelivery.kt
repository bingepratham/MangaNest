package com.example.manhwanest.notify

import android.content.Context

object AiringNotificationDelivery {
    fun deliverDue(context: Context) {
        if (!NotifyPrefs.animeAlerts(context) || !UpdateNotifier.canPost(context)) return
        val now = System.currentTimeMillis()/1000
        AiringScheduleStore.ready(context, now).sortedBy { it.airingAt }.forEach { row ->
            val item = InboxItem("ANIME-${row.mediaId}-${row.episode}", row.mediaId, "ANIME", row.title,
                null, "Episode ${row.episode} has released!", System.currentTimeMillis(), false)
            // Only mark the airing delivered after Android accepted the notification.
            // If permission is unavailable/revoked, the row remains eligible for a later retry.
            if (UpdateNotifier.publish(context, item)) {
                AiringScheduleStore.markNotified(context, row.mediaId, row.airingAt)
            }
        }
    }
}
