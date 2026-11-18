package org.dzaycrazy.zfamily;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Dịch vụ nền (foreground) chỉ sống tối đa 5 phút sau khi người dùng thoát app: giữ tiến trình + trang web để mở lại ngay.
 * Do BgKeepAlive bật / tắt — không tự làm gì khác. Thông báo ở mức IMPORTANCE_MIN (không kêu, không hiện biểu tượng trên thanh trạng thái).
 *
 * Android bắt buộc dịch vụ nền phải gọi startForeground() ngay sau khi được bật; nếu bị tắt trước lúc đó thì app sập
 * ("did not then call startForeground"). Vì vậy stop() gặp lúc dịch vụ chưa kịp lên foreground thì chỉ ghi nhớ (stopWanted),
 * dịch vụ tự tắt sau khi đã lên foreground. Mọi biến tĩnh dưới đây chỉ đụng từ luồng giao diện.
 */
public class KeepAliveService extends Service {
    private static final String CHANNEL = "zf_bg";
    private static final int NOTIF_ID = 7801;

    private static boolean starting;     // đã gọi bật, chưa lên foreground
    private static boolean stopWanted;   // có lệnh tắt khi đang chờ lên foreground

    static void start(Context c) {
        starting = true;
        stopWanted = false;
        try {
            ContextCompat.startForegroundService(c, new Intent(c, KeepAliveService.class));
        } catch (Throwable ignored) {
            // Android 12+ có thể từ chối bật dịch vụ nền khi app đã ở nền → vẫn đếm 5 phút, chỉ không được "ghim" tiến trình.
            starting = false;
        }
    }

    static void stop(Context c) {
        if (starting) { stopWanted = true; return; }
        try { c.stopService(new Intent(c, KeepAliveService.class)); } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NOTIF_ID, n);
        } catch (Throwable t) {
            starting = false;
            stopWanted = false;
            stopSelf();      // không lên được chế độ foreground → thôi, không để dịch vụ treo
            return START_NOT_STICKY;
        }
        starting = false;
        if (stopWanted) { stopWanted = false; stopSelf(); }
        return START_NOT_STICKY;   // tiến trình bị hệ thống thu hồi thì KHÔNG tự bật lại
    }

    /** Người dùng vuốt app khỏi danh sách gần đây = muốn đóng hẳn → đóng ngay, không chờ hết 5 phút. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        BgKeepAlive.expire(getApplicationContext(), true);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "zFamily chạy nền", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Giữ zFamily trong nền tối đa 5 phút sau khi thoát để mở lại nhanh");
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(getApplicationInfo().icon)
            .setContentTitle("zFamily đang chạy nền")
            .setContentText("Tự đóng sau 5 phút không dùng")
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build();
    }
}
