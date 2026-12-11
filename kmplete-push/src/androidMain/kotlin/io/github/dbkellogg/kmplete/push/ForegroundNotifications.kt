package io.github.dbkellogg.kmplete.push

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

/**
 * Shows a push that arrived while the app was in front, as the system would have
 * in the background: same channel, same icon, and a tap that opens the app with
 * the push's data, which [PushInitializer] reads back.
 */
internal object ForegroundNotifications {
    /** The channel FCM itself falls back to, so foreground and background pushes share one. */
    private const val FCM_FALLBACK_CHANNEL = "fcm_fallback_notification_channel"
    private const val META_CHANNEL = "com.google.firebase.messaging.default_notification_channel_id"
    private const val META_ICON = "com.google.firebase.messaging.default_notification_icon"

    /** Returns the notification's id, or null when notifications are off for the app. */
    fun show(
        context: Context,
        message: PushMessage,
        channelId: String?,
    ): Int? {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return null
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val meta =
            context.packageManager
                .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData
        val channel = channelId ?: meta?.getString(META_CHANNEL) ?: FCM_FALLBACK_CHANNEL
        ensureChannel(context, channel)

        val requestCode = (message.id ?: message.toString()).hashCode()
        // An app without a launcher activity (a test APK, say) gets a notification that opens nothing.
        val tap =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                AndroidMessages.tapExtras(message).forEach { (k, v) -> launch.putExtra(k, v) }
                PendingIntent.getActivity(context, requestCode, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }

        val icon = smallIcon(context, meta?.getInt(META_ICON, 0)?.takeIf { it != 0 } ?: context.applicationInfo.icon)
        val notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(icon)
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build()
        return try {
            manager.notify(requestCode, notification)
            requestCode
        } catch (_: SecurityException) {
            null // The permission was taken away between the check and here.
        }
    }

    /** Android 8.0 crashes on an adaptive icon as a notification's small icon; FCM checks the same. */
    private fun smallIcon(
        context: Context,
        icon: Int,
    ): Int {
        if (icon == 0) return android.R.drawable.sym_def_app_icon
        if (Build.VERSION.SDK_INT != 26) return icon
        val drawable = runCatching { ContextCompat.getDrawable(context, icon) }.getOrNull()
        return if (drawable == null || drawable is android.graphics.drawable.AdaptiveIconDrawable) android.R.drawable.sym_def_app_icon else icon
    }

    private fun ensureChannel(
        context: Context,
        id: String,
    ) {
        if (Build.VERSION.SDK_INT < 26) return
        val system = context.getSystemService(NotificationManager::class.java)
        if (system.getNotificationChannel(id) != null) return
        // FCM's own name for its fallback channel.
        system.createNotificationChannel(NotificationChannel(id, "Miscellaneous", NotificationManager.IMPORTANCE_DEFAULT))
    }
}
