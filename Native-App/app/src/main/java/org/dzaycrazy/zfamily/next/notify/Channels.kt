package org.dzaycrazy.zfamily.next.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.provider.Settings

/** Tạo kênh thông báo (Android 8+). Người dùng chỉnh âm/rung từng kênh trong cài đặt hệ thống. */
object Channels {
    fun ensure(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(Actions.CH_MESSAGES, "Tin nhắn", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 150, 250)
                setSound(
                    Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            },
        )
        // Cuộc gọi đến: app tự đổ chuông và rung theo chế độ chuông (CallAlert), nên kênh không phát âm riêng để khỏi kêu đôi.
        nm.createNotificationChannel(
            NotificationChannel(Actions.CH_CALLS, "Cuộc gọi đến", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(Actions.CH_ONGOING, "Đang gọi", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null); enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(Actions.CH_SERVICE, "Kết nối nền", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null); enableVibration(false); setShowBadge(false)
            },
        )
    }
}
