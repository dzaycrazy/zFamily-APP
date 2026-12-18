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
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.MainActivity
import org.dzaycrazy.zfamily.next.R
import org.dzaycrazy.zfamily.next.domain.usecase.ObserveConnectionUseCase
import javax.inject.Inject

/**
 * Dịch vụ foreground giữ tiến trình app sống để luồng SSE (SyncManager) tiếp tục nhận tin và cuộc gọi khi app ở nền.
 * Chính nó không tải gì; chỉ làm cho Android không thu hồi tiến trình. Thông báo của nó (kênh "Kết nối nền", mức thấp,
 * không âm) là bắt buộc của Android và cho biết đang nối hay đang nối lại.
 * Giới hạn đã biết: ở chế độ Doze Android vẫn cắt mạng của app trừ khi app được miễn tối ưu pin (Cài đặt → Bỏ tối ưu pin),
 * và vài hãng máy (Xiaomi, Oppo, Huawei...) tự giết dịch vụ nền. Chỉ push của hệ thống (FCM) tránh được hết; xem Docs/ARCHITECTURE.md.
 */
@AndroidEntryPoint
class KeepAliveService : Service() {
    @Inject lateinit var connection: ObserveConnectionUseCase
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Channels.ensure(this)
        try {
            enterForeground(build(connected = false))
        } catch (_: Exception) {
            stopSelf() // không được phép bật từ nền: thôi, lần mở app sau sẽ bật lại
            return
        }
        scope.launch {
            connection().collect { ok ->
                runCatching { NotificationManagerCompat.from(this@KeepAliveService).notify(Actions.ID_SERVICE, build(ok)) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun enterForeground(n: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Actions.ID_SERVICE, n, type)
    }

    private fun build(connected: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Actions.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setContentTitle("zFamily")
            .setContentText(if (connected) "Đã kết nối" else "Đang kết nối lại")
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val ACTION_STOP = "org.dzaycrazy.zfamily.next.STOP_KEEPALIVE"

        /** Bắt đầu dịch vụ. Android 12+ cấm bật dịch vụ foreground từ nền (trừ vài ngoại lệ như BOOT_COMPLETED): lỗi thì bỏ qua. */
        fun start(ctx: Context) {
            runCatching { androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java)) }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.startService(Intent(ctx, KeepAliveService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
