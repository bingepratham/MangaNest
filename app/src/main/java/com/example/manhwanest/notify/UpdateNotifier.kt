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
    const val CHANNEL = "releases"
    const val MANGA_CHANNEL = "chapters"

    @JvmStatic
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        listOf(CHANNEL to "New episodes", MANGA_CHANNEL to "New chapters").forEach { (id, name) ->
            val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
            channel.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Runs on a background thread (the cover is downloaded synchronously). */
    fun publish(context: Context, item: InboxItem): Boolean {
        InboxStore.add(context, item)                       // ignores a repeat of the same key
        if (!canPost(context)) return false                 // caller keeps it pending
        ensureChannel(context)
        val channel = if (item.type == com.example.manhwanest.MediaParser.MANGA) MANGA_CHANNEL else CHANNEL

        val open = Intent(context, DetailActivity::class.java)
            .putExtra("id", item.mediaId)
            .putExtra("type", item.type)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, item.key.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(item.title)
            .setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(com.example.manhwanest.ui.theme.AppArgb.ORANGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        cover(context, item.cover)?.let { builder.setLargeIcon(it) }

        return try {
            NotificationManagerCompat.from(context).notify(item.key.hashCode(), builder.build())
            true
        } catch (_: SecurityException) {
            false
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
