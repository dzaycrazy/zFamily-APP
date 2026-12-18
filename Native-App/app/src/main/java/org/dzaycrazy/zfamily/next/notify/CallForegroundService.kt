package org.dzaycrazy.zfamily.next.notify

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.dzaycrazy.zfamily.next.MainActivity
import org.dzaycrazy.zfamily.next.R

/**
 * Giữ micro (và camera khi gọi video) hoạt động khi người dùng thoát ra màn hình khác trong lúc gọi.
 * Android 11+ chặn ghi âm/quay từ app ở nền nếu không có dịch vụ foreground đúng loại, nên không có cái này thì ra khỏi app là mất tiếng.
 * Phải bật lúc app còn ở trước (người dùng vừa bấm Gọi / Trả lời) và đã được cấp quyền micro/camera.
 */
class CallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Channels.ensure(this)
        val peer = intent?.getStringExtra(Actions.EXTRA_PEER).orEmpty()
        val video = intent?.getBooleanExtra(Actions.EXTRA_VIDEO, false) == true
        val open = PendingIntent.getActivity(
            this, 30, Intent(this, MainActivity::class.java).setAction(Actions.SHOW_CALL).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hangUp = PendingIntent.getBroadcast(
            this, 31, Intent(this, CallActionReceiver::class.java).setAction(Actions.HANG_UP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(this, Actions.CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setContentTitle(peer)
            .setContentText(if (video) "Đang gọi video" else "Đang gọi")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(open)
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(androidx.core.app.Person.Builder().setName(peer.ifEmpty { "zFamily" }).build(), hangUp))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 30) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or (if (video) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        } else 0
        return try {
            ServiceCompat.startForeground(this, Actions.ID_CALL_ONGOING, n, type)
            START_NOT_STICKY
        } catch (_: Exception) {
            // không được phép bật (đang ở nền / thiếu quyền): cuộc gọi vẫn chạy khi app còn ở trước
            stopSelf(); START_NOT_STICKY
        }
    }

    companion object {
        fun start(ctx: Context, peer: String, video: Boolean) {
            runCatching {
                ContextCompat.startForegroundService(
                    ctx, Intent(ctx, CallForegroundService::class.java).putExtra(Actions.EXTRA_PEER, peer).putExtra(Actions.EXTRA_VIDEO, video),
                )
            }
        }
        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, CallForegroundService::class.java)) } }
    }
}
