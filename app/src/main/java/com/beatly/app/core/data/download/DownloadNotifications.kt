package com.beatly.app.core.data.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.beatly.app.MainActivity
import com.beatly.app.R
import com.beatly.app.core.domain.model.Track

/** Manual downloads remain visible even when the user leaves the player. */
internal class DownloadNotifications(private val context: Context) {
    private val system = context.getSystemService(NotificationManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)

    init {
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.app_download_notification, context.getString(R.string.app_name)),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    fun progress(track: Track, state: TrackDownloadUi.Downloading) {
        post(track, state.label, ongoing = true, percent = state.percent)
    }

    fun finished(track: Track, message: String) {
        post(track, message, ongoing = false, percent = null)
    }

    fun cancel(trackId: String) = notifications.cancel(trackId, NOTIFICATION_ID)

    private fun post(track: Track, message: String, ongoing: Boolean, percent: Int?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!notifications.areNotificationsEnabled()) return
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_beatly)
            .setContentTitle(track.title)
            .setContentText(message)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .apply { if (ongoing) setProgress(100, percent ?: 0, percent == null) }
            .build()
        try {
            notifications.notify(track.id, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission can change while a download is running.
        }
    }

    private companion object {
        const val CHANNEL = "beatly.downloads"
        const val NOTIFICATION_ID = 1
    }
}
