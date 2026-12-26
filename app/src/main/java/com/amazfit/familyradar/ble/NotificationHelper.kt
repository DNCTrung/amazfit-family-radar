package com.amazfit.familyradar.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.amazfit.familyradar.R
import com.amazfit.familyradar.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Manages two separate notification channels:
 * 1) CHANNEL_STATUS (IMPORTANCE_LOW + ongoing=true): keeps foreground service alive WITHOUT
 *    spamming Amazfit T-Rex 2 (Zepp App ignores ongoing notifications).
 * 2) CHANNEL_ALERTS (IMPORTANCE_HIGH + ongoing=false): high-priority alerts with unique IDs
 *    so Zepp App immediately forwards them to Amazfit T-Rex 2 with strong watch vibration.
 */
object NotificationHelper {

    const val CHANNEL_STATUS = "radar_foreground_status"
    const val CHANNEL_ALERTS = "family_proximity_alerts"
    const val FOREGROUND_NOTIFICATION_ID = 1001

    private val alertIdCounter = AtomicInteger(2000)

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "Trạng thái Radar chạy ngầm",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Giữ dịch vụ quét Bluetooth hoạt động ngầm (không đẩy sang đồng hồ)"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val alertSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Cảnh báo Gia đình (Đẩy sang T-Rex 2)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Cảnh báo khi người thân đến gần hoặc đi xa, tự đồng bộ sang đồng hồ Amazfit"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 150, 350, 150, 500)
            setSound(alertSound, audioAttr)
        }

        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(alertChannel)
    }

    fun buildForegroundNotification(context: Context, trackedCount: Int, detail: String): Notification {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, BleProximityService::class.java).apply {
                action = BleProximityService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("Radar Gia Đình đang bật ($trackedCount đồng hồ)")
            .setContentText(detail)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Tắt Radar", stopIntent)
            .build()
    }

    /**
     * Posts a high-priority, non-ongoing notification designed to be forwarded by Zepp App
     * straight to the Amazfit T-Rex 2 screen and vibration motor.
     */
    fun postWatchAlert(
        context: Context,
        title: String,
        body: String
    ): Int {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val id = alertIdCounter.incrementAndGet()
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setOngoing(false)
            .setVibrate(longArrayOf(0, 350, 150, 350, 150, 500))
            .setContentIntent(openIntent)
            .build()

        nm.notify(id, notification)
        return id
    }

    fun formatTime(nowMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(nowMs))
    }
}
