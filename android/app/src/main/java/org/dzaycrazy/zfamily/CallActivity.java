package org.dzaycrazy.zfamily;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Màn gọi thoại/video 1-1 (WebRTC). Vì sao dùng WebView ở RIÊNG màn này: WebRTC có sẵn, ổn định và có AEC/NS của Chromium;
 * viết lại bằng Rust cần kéo libwebrtc (~15 MB, build NDK rất dễ vỡ). Phần còn lại của app vẫn 100% native.
 *
 * Luồng: Rust (SSE) → `deliver(json)` → JS `window.__zfEvent` · JS (call.ts) → `Zf.api(...)` → ZfHttp (HTTPS tới máy chủ zFamily).
 * WebView chỉ tải `file:///android_asset/call/index.html` — KHÔNG mở trang web nào từ Internet.
 */
public class CallActivity extends Activity {
    private static CallActivity current;
    private static String armedArgs = "";
    private static final ArrayList<String> queue = new ArrayList<>();
    private static boolean jsReady = false;

    private WebView web;
    private JSONObject args;
    private int oldAudioMode = AudioManager.MODE_NORMAL;
    private boolean oldSpeaker = false;
    private boolean closed = false;

    /** Rust gọi trước khi mở màn gọi: xoá hàng đợi cũ, mở Activity */
    static void arm(Activity from, String argsJson) {
        synchronized (queue) {
            queue.clear();
            jsReady = false;
            armedArgs = argsJson;
        }
        from.runOnUiThread(() -> from.startActivity(new Intent(from, CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    /** Sự kiện SSE call_* từ Rust. Màn gọi chưa sẵn sàng → xếp hàng (tối đa 300) */
    static void deliver(final String eventJson) {
        final CallActivity a;
        synchronized (queue) {
            a = current;
            if (a == null || !jsReady) {
                if (armedArgs.isEmpty()) return; // không có cuộc gọi nào đang mở
                if (queue.size() < 300) queue.add(eventJson);
                return;
            }
        }
        a.push(eventJson);
    }

    private void push(final String eventJson) {
        runOnUiThread(() -> {
            if (web != null && !closed) web.evaluateJavascript("window.__zfEvent&&window.__zfEvent(" + JSONObject.quote(eventJson) + ")", null);
        });
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { args = new JSONObject(armedArgs); } catch (Exception e) { finish(); return; }
        current = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        oldAudioMode = am.getMode();
        oldSpeaker = am.isSpeakerphoneOn();
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        am.setSpeakerphoneOn(args.optBoolean("video", false)); // gọi video mặc định loa ngoài, thoại thì loa trong
        setVolumeControlStream(AudioManager.STREAM_VOICE_CALL);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setAllowFileAccess(true);          // chỉ đọc asset của chính app
        st.setAllowFileAccessFromFileURLs(false);
        st.setAllowUniversalAccessFromFileURLs(false);
        st.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient()); // không điều hướng ra ngoài
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                // quyền micro/camera đã được xin ở mức hệ điều hành trước khi mở màn này (ZfBridge.call_open)
                runOnUiThread(() -> req.grant(req.getResources()));
            }
        });
        web.addJavascriptInterface(new Js(), "Zf");
        setContentView(web);
        web.loadUrl("file:///android_asset/call/index.html");
    }

    /** Các hàm JS gọi được (chạy ở luồng riêng của WebView) */
    private final class Js {
        @JavascriptInterface public String init() { return args.toString(); }

        @JavascriptInterface public void ready() {
            final ArrayList<String> pending;
            synchronized (queue) {
                jsReady = true;
                pending = new ArrayList<>(queue);
                queue.clear();
            }
            for (String e : pending) push(e);
        }

        /** HTTPS tới máy chủ — kết quả trả về JS qua window.__zfApi(id, status, text) */
        @JavascriptInterface public void api(final String id, final String method, final String path, final String body) {
            new Thread(() -> {
                int status = 0;
                String text = "";
                try {
                    Object[] r = ZfHttp.request(args.optString("base"), args.optString("cookie"), args.optString("appKey"), method, path, body);
                    status = (Integer) r[0];
                    text = (String) r[1];
                } catch (Exception e) {
                    text = "{\"ok\":false,\"message\":" + JSONObject.quote(String.valueOf(e.getMessage())) + "}";
                }
                final int st2 = status;
                final String tx = text;
                runOnUiThread(() -> {
                    if (web != null && !closed) web.evaluateJavascript("window.__zfApi&&window.__zfApi(" + JSONObject.quote(id) + "," + st2 + "," + JSONObject.quote(tx) + ")", null);
                });
            }).start();
        }

        @JavascriptInterface public void speaker(final boolean on) {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            am.setSpeakerphoneOn(on);
        }

        @JavascriptInterface public void finishCall() { runOnUiThread(CallActivity.this::finish); }
    }

    @Override
    public void onBackPressed() {
        // để JS báo máy chủ "end" cho gọn; nếu JS không phản hồi trong 1,5 giây thì đóng luôn
        if (web == null) { finish(); return; }
        web.evaluateJavascript("window.__zfHangup&&window.__zfHangup()", null);
        web.postDelayed(this::finish, 1500);
    }

    @Override
    protected void onDestroy() {
        if (!closed) {
            closed = true;
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            am.setSpeakerphoneOn(oldSpeaker);
            am.setMode(oldAudioMode);
            synchronized (queue) {
                if (current == this) current = null;
                armedArgs = "";
                jsReady = false;
                queue.clear();
            }
            if (web != null) { web.removeJavascriptInterface("Zf"); web.destroy(); web = null; }
            MainActivity.emit("call_closed", args == null ? "" : args.optString("callId"));
        }
        super.onDestroy();
    }
}
