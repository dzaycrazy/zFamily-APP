package org.dzaycrazy.zfamily;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;

import org.json.JSONObject;

/**
 * Cổng Rust → Java. `MainActivity.bridge(op, arg)` gọi vào đây (xem src/native.rs để biết danh sách op).
 * Trả chuỗi kết quả; ném RuntimeException(message) → MainActivity đổi thành "ERR:message" cho Rust.
 */
public final class ZfBridge {
    private ZfBridge() {}

    private static final int REQ_MIC = 4720;
    private static final int REQ_CALL = 4721;

    public static String handle(Activity act, String op, String arg) throws Exception {
        switch (op) {
            case "audio_play": {
                JSONObject j = new JSONObject(arg);
                ZfAudio.play(act, j.getString("url"), j.optString("cookie", ""));
                return "ok";
            }
            case "audio_toggle":
                return ZfAudio.toggle();
            case "audio_stop":
                ZfAudio.stop();
                return "ok";
            case "video_play": {
                JSONObject j = new JSONObject(arg);
                Intent i = new Intent(act, VideoActivity.class);
                i.putExtra("url", j.getString("url"));
                i.putExtra("cookie", j.optString("cookie", ""));
                act.startActivity(i);
                return "ok";
            }
            case "rec_start":
                if (!has(act, Manifest.permission.RECORD_AUDIO)) {
                    ask(act, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    throw new RuntimeException("Hãy cấp quyền micro rồi bấm ghi âm lại");
                }
                ZfAudio.recStart(act);
                return "ok";
            case "rec_stop":
                return ZfAudio.recStop();
            case "rec_cancel":
                ZfAudio.recCancel();
                return "ok";
            case "call_open": {
                JSONObject j = new JSONObject(arg);
                boolean video = j.optBoolean("video", false);
                boolean mic = has(act, Manifest.permission.RECORD_AUDIO);
                boolean cam = !video || has(act, Manifest.permission.CAMERA);
                if (!mic || !cam) {
                    ask(act, video ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}
                            : new String[]{Manifest.permission.RECORD_AUDIO}, REQ_CALL);
                    throw new RuntimeException("Hãy cấp quyền micro" + (video ? " và camera" : "") + " rồi gọi lại");
                }
                ZfAudio.stop();
                CallActivity.arm(act, arg);
                return "ok";
            }
            case "call_event":
                CallActivity.deliver(arg);
                return "ok";
            case "call_ring": {
                JSONObject j = new JSONObject(arg);
                ZfNotify.ring(act, j.optString("name", ""), j.optBoolean("video", false));
                return "ok";
            }
            case "call_ring_stop":
                ZfNotify.stopRing(act);
                return "ok";
            case "notify": {
                JSONObject j = new JSONObject(arg);
                // đang mở app thì không cần báo hệ thống (Rust đã hiện trong app)
                if (!MainActivity.getForeground()) {
                    ZfNotify.post(act, j.optString("title", "zFamily"), j.optString("body", ""), j.optString("tag", "n"));
                }
                return "ok";
            }
            case "open_file": {
                // v43: mở tệp đã tải bằng ứng dụng khác (chỉ tệp trong zfamily/downloads)
                JSONObject j = new JSONObject(arg);
                ZfFiles.open(act, j.getString("path"), j.optString("mime", ""));
                return "ok";
            }
            case "export_download": {
                // v43: chép tệp đã tải ra Download/zFamily của máy → trả đường hiển thị
                JSONObject j = new JSONObject(arg);
                return ZfFiles.export(act, j.getString("path"), j.getString("name"), j.optString("mime", ""));
            }
            case "net_type":
                // v44: loại mạng đang dùng cho cài đặt "chỉ tải bằng Wi-Fi" — không cần quyền ngoài ACCESS_NETWORK_STATE
                return netType(act);
            default:
                throw new RuntimeException("Lệnh native không có: " + op);
        }
    }

    /** "wifi" | "ethernet" | "cellular" | "offline" | "other". Lỗi hệ thống → "other" (Rust coi là không biết, KHÔNG chặn tải). */
    @SuppressWarnings("deprecation")
    static String netType(Activity a) {
        try {
            ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "other";
            if (Build.VERSION.SDK_INT >= 23) {
                Network n = cm.getActiveNetwork();
                if (n == null) return "offline";
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c == null) return "offline";
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "wifi";
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ethernet";
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "cellular";
                return "other";
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return "offline";
            int t = ni.getType();
            if (t == ConnectivityManager.TYPE_WIFI) return "wifi";
            if (t == ConnectivityManager.TYPE_ETHERNET) return "ethernet";
            if (t == ConnectivityManager.TYPE_MOBILE) return "cellular";
            return "other";
        } catch (Throwable t) {
            return "other";
        }
    }

    static boolean has(Activity a, String perm) {
        return Build.VERSION.SDK_INT < 23 || a.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    static void askPublic(Activity a, String[] perms, int code) { ask(a, perms, code); }

    private static void ask(final Activity a, final String[] perms, final int code) {
        if (Build.VERSION.SDK_INT >= 23) a.runOnUiThread(() -> a.requestPermissions(perms, code));
    }
}
