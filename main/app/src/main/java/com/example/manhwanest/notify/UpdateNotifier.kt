package com.example.manhwanest.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.example.manhwanest.DetailActivity
import com.example.manhwanest.R
import java.util.concurrent.TimeUnit

/** Puts an update into the inbox and, when allowed, shows it as an Android notification. */
object UpdateNotifier {
    const val CHANNEL = "updates"

    @JvmStatic
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL, "New episodes & chapters", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Tells you when anime you are watching or manga you are reading gets something new"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Runs on a background thread (the cover is downloaded synchronously). */
    fun publish(context: Context, item: InboxItem): Boolean {
        InboxStore.add(context, item)                       // deduplicated in the inbox
        if (!canPost(context)) return false                 // keep it in the inbox; retry Android delivery later
        ensureChannel(context)

        val open = Intent(context, DetailActivity::class.java)
            .putExtra("id", item.mediaId)
            .putExtra("type", item.type)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, item.key.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(item.title)
            .setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setGroup(CHANNEL)
            .setColor(0xFFFF6A00.toInt())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        cover(context, item.cover)?.let { builder.setLargeIcon(it) }

        try {
            NotificationManagerCompat.from(context).notify(item.key.hashCode(), builder.build())
            return true
        } catch (_: SecurityException) {
            // permission revoked between the check and the call: the inbox still has it
            return false
        }
    }

    private fun cover(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return try {
            Glide.with(context).asBitmap().load(url).submit(256, 256).get(8, TimeUnit.SECONDS)
        } catch (e: Exception) {
            null
        }
    }
}
