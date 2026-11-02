package org.dzaycrazy.zfamily;

import android.app.DownloadManager;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebView;
import android.widget.Toast;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.getcapacitor.BridgeActivity;

/**
 * zFamily — ẩn thanh trạng thái (giờ, pin, sóng) + cho nội dung tràn vào vùng tai thỏ.
 * Web (Cài đặt → Điện thoại) gọi qua cầu nối:  window.ZFNative.setFullscreen(bool)  và  window.ZFNative.setStatusBarColor("#rrggbb" | "").
 * File này được CI chép đè lên android/app/src/main/java/org/dzaycrazy/zfamily/MainActivity.java (xem .github/workflows/android.yml).
 */
public class MainActivity extends BridgeActivity {

    private boolean wantHidden = false;     // web đang yêu cầu ẩn thanh trạng thái
    private int defaultStatusColor = 0;     // màu mặc định của theme, để trả về khi web gửi ""

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        defaultStatusColor = w.getStatusBarColor();

        // Tai thỏ: cho nội dung vẽ vào vùng cutout ở cạnh ngắn (nếu không, ẩn status bar xong vẫn còn dải đen ở chỗ tai thỏ)
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }

        // Cầu nối cho trang web (chỉ 2 hàm giao diện, không lộ gì khác)
        WebView wv = getBridge().getWebView();
        wv.addJavascriptInterface(new ZFNative(), "ZFNative");

        // Tải tệp (ảnh, file AI gửi, tệp trong chat…): WebView mặc định KHÔNG tự tải → chuyển cho DownloadManager, lưu vào thư mục Tải xuống
        wv.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimeType, long contentLength) {
                startDownload(url, userAgent, contentDisposition, mimeType);
            }
        });
    }

    private void startDownload(String url, String userAgent, String contentDisposition, String mimeType) {
        try {
            if (url == null || url.startsWith("blob:") || url.startsWith("data:")) {
                Toast.makeText(this, "Không tải được kiểu liên kết này", Toast.LENGTH_SHORT).show();
                return;
            }
            String name = URLUtil.guessFileName(url, contentDisposition, mimeType);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            if (mimeType != null && !mimeType.isEmpty()) r.setMimeType(mimeType);
            String cookie = CookieManager.getInstance().getCookie(url); // giữ phiên đăng nhập để tải được tệp riêng tư
            if (cookie != null && !cookie.isEmpty()) r.addRequestHeader("Cookie", cookie);
            if (userAgent != null && !userAgent.isEmpty()) r.addRequestHeader("User-Agent", userAgent);
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) throw new IllegalStateException("no DownloadManager");
            dm.enqueue(r);
            Toast.makeText(this, "Đang tải: " + name, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Tải xuống thất bại", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        applyBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyBars(); // bàn phím / kéo thanh thông báo xong thì ẩn lại
    }

    private void applyBars() {
        Window w = getWindow();
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        if (c == null) return;
        if (wantHidden) {
            c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); // vuốt mép trên để xem lại
            c.hide(WindowInsetsCompat.Type.statusBars());
        } else {
            c.show(WindowInsetsCompat.Type.statusBars());
        }
    }

    public class ZFNative {
        @JavascriptInterface
        public void setFullscreen(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override public void run() { wantHidden = on; applyBars(); }
            });
        }

        @JavascriptInterface
        public void setStatusBarColor(final String hex) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    Window w = getWindow();
                    try {
                        if (hex == null || hex.trim().isEmpty()) {
                            w.setStatusBarColor(defaultStatusColor);
                            return;
                        }
                        int color = Color.parseColor(hex.trim());
                        w.setStatusBarColor(color);
                        // chữ/biểu tượng thanh trạng thái: nền sáng → icon tối, nền tối → icon sáng
                        double luma = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
                        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
                        if (c != null) c.setAppearanceLightStatusBars(luma > 0.6);
                    } catch (IllegalArgumentException ignored) { /* màu không hợp lệ → bỏ qua */ }
                }
            });
        }
    }
}
