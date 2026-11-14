package org.dzaycrazy.zfamily;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Thông báo hệ thống: tin nhắn / thông báo (khi app ở nền) và chuông cuộc gọi đến. */
final class ZfNotify {
    private ZfNotify() {}

    private static final String CH_MSG = "zf_msg";
    private static final String CH_CALL = "zf_call";
    private static final int ID_CALL = 7001;

    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager m = nm(c);
        if (m.getNotificationChannel(CH_MSG) == null) {
            m.createNotificationChannel(new NotificationChannel(CH_MSG, "Tin nhắn & thông báo", NotificationManager.IMPORTANCE_DEFAULT));
        }
        if (m.getNotificationChannel(CH_CALL) == null) {
            NotificationChannel ch = new NotificationChannel(CH_CALL, "Cuộc gọi đến", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
            ch.enableVibration(true);
            m.createNotificationChannel(ch);
        }
    }

    private static PendingIntent open(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(c, 0, i, fl);
    }

    private static Notification.Builder builder(Context c, String channel) {
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, channel) : new Notification.Builder(c);
    }

    static void post(Context c, String title, String body, String tag) {
        try {
            channels(c);
            Notification n = builder(c, CH_MSG)
                    .setSmallIcon(c.getApplicationInfo().icon)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setAutoCancel(true)
                    .setContentIntent(open(c))
                    .build();
            nm(c).notify(tag, 1, n); // cùng tag → thay thông báo cũ của đoạn chat đó (không chồng đống)
        } catch (SecurityException ignored) { // chưa được cấp quyền thông báo
        }
    }

    static void ring(Context c, String name, boolean video) {
        try {
            channels(c);
            Notification.Builder b = builder(c, CH_CALL)
                    .setSmallIcon(c.getApplicationInfo().icon)
                    .setContentTitle(name)
                    .setContentText(video ? "Cuộc gọi video đến" : "Cuộc gọi thoại đến")
                    .setOngoing(true)
                    .setCategory(Notification.CATEGORY_CALL)
                    .setContentIntent(open(c));
            if (Build.VERSION.SDK_INT >= 29) b.setFullScreenIntent(open(c), true);
            nm(c).notify(ID_CALL, b.build());
        } catch (SecurityException ignored) { }
        // rung kiểu chuông (lặp 2 nhịp / giây, dừng ở stopRing)
        Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null && v.hasVibrator()) {
            long[] pat = {0, 700, 900};
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pat, 0));
            else v.vibrate(pat, 0);
        }
    }

    static void stopRing(Context c) {
        nm(c).cancel(ID_CALL);
        Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null) v.cancel();
    }

    /** Mở app → xoá thông báo tin nhắn còn treo (chuông cuộc gọi do stopRing lo) */
    static void clearAll(Activity a) {
        try { nm(a).cancelAll(); } catch (Exception ignored) { }
        Vibrator v = (Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null) v.cancel();
    }
}
