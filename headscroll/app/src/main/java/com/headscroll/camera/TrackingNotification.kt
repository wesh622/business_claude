package com.headscroll.camera

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.headscroll.MainActivity
import com.headscroll.R

/** Notification permanente du service : indicateur visible d'utilisation de la caméra (§8). */
object TrackingNotification {
    const val ID = 1001
    private const val CHANNEL = "tracking"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.notification_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(context: Context, state: TrackingServiceState): android.app.Notification {
        val (title, text) = when {
            state.paused -> context.getString(R.string.notification_title_paused) to context.getString(R.string.notification_text_paused)
            state.limitReached -> context.getString(R.string.notification_title_limit) to context.getString(R.string.notification_text_limit)
            state.cameraActive -> context.getString(R.string.notification_title_active, state.foregroundApp ?: "") to
                context.getString(R.string.notification_text_active)
            else -> context.getString(R.string.notification_title_waiting) to context.getString(R.string.notification_text_waiting)
        }
        val openApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pauseAction = if (state.paused) {
            NotificationCompat.Action(0, context.getString(R.string.notification_action_resume), serviceIntent(context, TrackingService.ACTION_RESUME, 1))
        } else {
            NotificationCompat.Action(0, context.getString(R.string.notification_action_pause), serviceIntent(context, TrackingService.ACTION_PAUSE, 2))
        }
        val stopAction = NotificationCompat.Action(0, context.getString(R.string.notification_action_stop), serviceIntent(context, TrackingService.ACTION_STOP, 3))

        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(pauseAction)
            .addAction(stopAction)
            .build()
    }

    @android.annotation.SuppressLint("MissingPermission") // sans permission, la mise à jour est simplement ignorée
    fun update(context: Context, state: TrackingServiceState) {
        if (!state.running) return
        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) manager.notify(ID, build(context, state))
    }

    private fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context, requestCode,
            Intent(context, TrackingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
