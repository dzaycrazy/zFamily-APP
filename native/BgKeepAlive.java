package org.dzaycrazy.zfamily;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.webkit.CookieManager;

import java.lang.ref.WeakReference;

/**
 * zFamily — CHẠY NỀN 5 PHÚT sau khi thoát app (Home / Back 2 lần / tắt màn hình), để mở lại không phải tải lại.
 *
 *   thoát app  →  begin():  bật dịch vụ nền (KeepAliveService, thông báo im lặng) + đặt giờ hẹn 5 phút
 *   mở lại     →  cancel(): tắt dịch vụ, huỷ giờ hẹn, trang web còn nguyên như lúc thoát
 *   hết 5 phút →  expire(): đóng Activity (huỷ WebView → trả RAM của tiến trình render), lưu cookie, rồi tắt hẳn tiến trình
 *   vuốt app khỏi danh sách gần đây → KeepAliveService.onTaskRemoved → expire() ngay
 *
 * Mọi hàm chạy trên luồng giao diện (Activity / Service / BroadcastReceiver đều gọi từ đó) nên không cần khoá.
 * Giờ hẹn dùng cả Handler (chính xác khi màn hình sáng) lẫn AlarmManager (đánh thức máy lúc màn hình tắt, vì
 * Handler dừng đếm khi CPU ngủ); cái nào tới trước thì chạy expire(), cái sau bị bỏ qua (cờ `active`).
 *
 * Chỉnh ở đây:  WINDOW_MS (thời gian giữ nền) · USE_SERVICE (false = không dùng dịch vụ nền / không có thông báo,
 * app vẫn đếm 5 phút nhưng Android có thể thu hồi tiến trình sớm hơn khi máy thiếu RAM).
 */
final class BgKeepAlive {
    static final long WINDOW_MS = 5L * 60 * 1000;
    static final boolean USE_SERVICE = true;
    static final String ACTION_EXPIRE = "org.dzaycrazy.zfamily.BG_EXPIRE";
    private static final int ALARM_REQ = 7802;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE_TASK = new Runnable() {
        @Override public void run() { if (app != null) expire(app, false); }
    };

    private static boolean active;               // đang trong cửa sổ 5 phút
    private static boolean visible;              // có Activity đang hiện trên màn hình
    private static long leftAt;                  // elapsedRealtime lúc thoát app
    private static Context app;
    private static WeakReference<MainActivity> act = new WeakReference<>(null);

    private BgKeepAlive() {}

    static void attach(MainActivity a) {
        app = a.getApplicationContext();
        act = new WeakReference<>(a);
    }

    static boolean isVisible() { return visible; }

    /** Activity vừa hiện (onStart): coi như người dùng đã quay lại. */
    static void onShown(MainActivity a) {
        attach(a);
        visible = true;
        cancel(a);
    }

    /** Activity vừa ẩn (onStop) hoặc người dùng chủ động thoát: bắt đầu đếm 5 phút. Gọi nhiều lần vẫn chỉ đếm 1 lần. */
    static void begin(MainActivity a) {
        visible = false;
        if (active) return;
        attach(a);
        active = true;
        leftAt = SystemClock.elapsedRealtime();
        H.removeCallbacks(EXPIRE_TASK);
        H.postDelayed(EXPIRE_TASK, WINDOW_MS);
        setAlarm(app, leftAt + WINDOW_MS);
        if (USE_SERVICE) KeepAliveService.start(app);
    }

    /** Người dùng quay lại: tắt dịch vụ nền + huỷ giờ hẹn. */
    static void cancel(Context c) {
        if (!active) return;
        active = false;
        H.removeCallbacks(EXPIRE_TASK);
        cancelAlarm(c);
        if (USE_SERVICE) KeepAliveService.stop(c);
    }

    /** Đang gọi thoại / phát nhạc → chưa phải lúc đóng app. */
    private static boolean isBusy(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            int m = am.getMode();
            return m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_IN_CALL || am.isMusicActive();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Hết giờ (hoặc bị vuốt khỏi danh sách gần đây): đóng hẳn app, trả toàn bộ RAM.
     * force = false (hết giờ): nếu đang gọi / phát nhạc thì hẹn lại sau 1 phút thay vì ngắt giữa chừng.
     * force = true (người dùng vuốt app đi): đóng ngay.
     */
    static void expire(Context c, boolean force) {
        if (!active) return;
        if (!force && isBusy(c)) {
            H.removeCallbacks(EXPIRE_TASK);
            H.postDelayed(EXPIRE_TASK, 60_000L);
            setAlarm(c, SystemClock.elapsedRealtime() + 60_000L);
            return;
        }
        active = false;
        H.removeCallbacks(EXPIRE_TASK);
        cancelAlarm(c);
        if (USE_SERVICE) KeepAliveService.stop(c);
        MainActivity a = act.get();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            try { a.closeForReal(); } catch (Throwable ignored) {}   // finish() → huỷ WebView → tiến trình render của WebView tắt theo
        }
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}   // lưu cookie đăng nhập xuống đĩa trước khi tắt
        // Chờ Activity huỷ xong rồi tắt tiến trình để trả hết RAM. Nếu giữa chừng người dùng mở lại app (visible) thì thôi.
        H.postDelayed(new Runnable() {
            @Override public void run() {
                if (!visible && !active) Process.killProcess(Process.myPid());
            }
        }, 1500);
    }

    /** Activity bị huỷ thật sự (finish) — dọn giờ hẹn, KHÔNG tắt tiến trình (việc đó của expire()). */
    static void onActivityDestroyed(MainActivity a) {
        if (act.get() == a) {
            visible = false;
            act = new WeakReference<>(null);
        }
    }

    // ───────── AlarmManager ─────────
    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, KeepAliveReceiver.class).setAction(ACTION_EXPIRE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, ALARM_REQ, i, flags);
    }

    private static void setAlarm(Context c, long atElapsed) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            // Không dùng báo thức chính xác (cần quyền đặc biệt): trễ vài chục giây khi máy đang ngủ sâu là chấp nhận được.
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, alarmIntent(c));
            else am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, alarmIntent(c));
        } catch (Throwable ignored) {}
    }

    private static void cancelAlarm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(alarmIntent(c));
        } catch (Throwable ignored) {}
    }
}
