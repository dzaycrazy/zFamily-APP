package org.dzaycrazy.zfamily;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.provider.Settings;
import java.util.ArrayList;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import com.getcapacitor.BridgeActivity;

/**
 * zFamily — ẩn thanh trạng thái (giờ, pin, sóng) + cho nội dung tràn vào vùng tai thỏ.
 * Web (Cài đặt → Điện thoại) gọi qua cầu nối:  window.ZFNative.setFullscreen(bool)  và  window.ZFNative.setStatusBarColor("#rrggbb" | "").
 * File này được CI chép đè lên android/app/src/main/java/org/dzaycrazy/zfamily/MainActivity.java (xem .github/workflows/android.yml).
 */
public class MainActivity extends BridgeActivity {

    private boolean wantHidden = false;     // web đang yêu cầu ẩn thanh trạng thái
    private static final int DEFAULT_STATUS_COLOR = Color.parseColor("#0f0f12"); // màu nền app (hết dải xám)
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable injector = new Runnable() {
        @Override public void run() {
            try {
                final WebView wv = getBridge().getWebView();
                // Cầu nối ZFNative chỉ có trong trang nếu được gắn TRƯỚC khi trang tải. Nếu trang https đã tải xong mà thiếu → tải lại 1 lần cho nó nhận cầu nối.
                // Thêm typeof PublicKeyCredential: bật WebAuthn sau khi trang đã bắt đầu tải thì trang đó chưa thấy → tải lại 1 lần.
                String probe = webAuthnOn
                    ? "(function(){return typeof window.ZFNative+'|'+location.protocol+'|'+typeof window.PublicKeyCredential;})()"
                    : "(function(){return typeof window.ZFNative+'|'+location.protocol;})()";
                wv.evaluateJavascript(probe, new ValueCallback<String>() {
                    @Override public void onReceiveValue(String v) {
                        if (v == null || !v.contains("https:") || !v.contains("undefined")) return;
                        if (!reloadedOnce) {
                            reloadedOnce = true;
                            wv.reload();
                        }
                    }
                });
                wv.evaluateJavascript(SHIM, null);
            } catch (Exception ignored) { }
            handler.postDelayed(this, 1200);
        }
    };
    private boolean reloadedOnce = false;
    private boolean webAuthnOn = false;         // WebView đã được bật WebAuthn (vân tay / passkey)
    private SplashOverlay splash;               // màn hình mở app có hiệu ứng (logo reveal)

    // JS chèn vào trang web (chạy lặp, có cờ chống chèn trùng): bắt requestFullscreen + theme-color → gọi ZFNative
    private static final String SHIM =
        "(function(){" +
        "if(window.__zfShim)return;" +
        "var N=window.ZFNative;if(!N)return;" +
        "window.__zfShim=1;" +
        "var R=document.documentElement,fs=false;" +
        "function isRoot(e){return e===R||e===document.body;}" +
        "function setFs(on){" +
        "  fs=on;" +
        "  try{N.setFullscreen(on);}catch(e){}" +
        "  try{document.dispatchEvent(new Event('fullscreenchange'));}catch(e){}" +
        "}" +
        "var oReq=Element.prototype.requestFullscreen||Element.prototype.webkitRequestFullscreen;" +
        "function req(){" +
        "  if(isRoot(this)){setFs(true);return Promise.resolve();}" +
        "  return oReq?oReq.apply(this,arguments):Promise.reject(new Error('no fullscreen'));" +
        "}" +
        "Element.prototype.requestFullscreen=req;" +
        "Element.prototype.webkitRequestFullscreen=req;" +
        "var oExit=document.exitFullscreen||document.webkitExitFullscreen;" +
        "function ex(){" +
        "  if(fs){setFs(false);return Promise.resolve();}" +
        "  return oExit?oExit.apply(document,arguments):Promise.resolve();" +
        "}" +
        "document.exitFullscreen=ex;document.webkitExitFullscreen=ex;" +
        "var oFE=Object.getOwnPropertyDescriptor(Document.prototype,'fullscreenElement');" +
        "function def(k,g){try{Object.defineProperty(document,k,{get:g,configurable:true});}catch(e){}}" +
        "def('fullscreenElement',function(){return fs?R:(oFE&&oFE.get?oFE.get.call(document):null);});" +
        "def('webkitFullscreenElement',function(){return document.fullscreenElement;});" +
        "def('fullscreenEnabled',function(){return true;});" +
        "def('webkitFullscreenEnabled',function(){return true;});" +
        "function hex(c){" +
        "  if(!c)return '';" +
        "  var d=document.createElement('div');d.style.color=c;R.appendChild(d);" +
        "  var v=getComputedStyle(d).color;R.removeChild(d);" +
        "  var m=String(v).replace(/[^0-9,.]/g,'').split(',');" +
        "  if(m.length<3)return '';" +
        "  var o='#';" +
        "  for(var i=0;i<3;i++){o+=('0'+Math.round(+m[i]).toString(16)).slice(-2);}" +
        "  return o;" +
        "}" +
        "function pick(){" +
        "  var ms=document.querySelectorAll('meta[name=theme-color]');" +
        "  for(var i=0;i<ms.length;i++){" +
        "    var md=ms[i].getAttribute('media');" +
        "    if(!md||(window.matchMedia&&window.matchMedia(md).matches))return ms[i].getAttribute('content')||'';" +
        "  }" +
        "  return '';" +
        "}" +
        "var last=null;" +
        "function sync(){" +
        "  var c=hex(pick());" +
        "  if(c!==last){last=c;try{N.setStatusBarColor(c);}catch(e){}}" +
        "}" +
        "sync();" +
        "try{new MutationObserver(sync).observe(document.head,{childList:true,subtree:true,attributes:true,attributeFilter:['content','media']});}catch(e){}" +
        "document.addEventListener('visibilitychange',sync);" +
        "})();";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Xin MỌI quyền một lượt (vị trí, camera, mic, thông báo, ảnh/video, Bluetooth…) rồi nhắc bật GPS nếu đang tắt.
        handler.postDelayed(new Runnable() { @Override public void run() { requestAllPermissions(); } }, 700);

        Window w = getWindow();
        w.setStatusBarColor(DEFAULT_STATUS_COLOR);

        // Vẽ tràn mép (edge-to-edge): khi ẩn thanh trạng thái, trang web kéo lên sát đỉnh màn hình — hết dải trắng.
        // Khi thanh trạng thái / thanh điều hướng / bàn phím đang hiện thì chừa đúng chỗ cho chúng (padding), nên chat không bị bàn phím che.
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.setBackgroundDrawable(new ColorDrawable(DEFAULT_STATUS_COLOR)); // nền cửa sổ = màu thanh trạng thái (không còn trắng)
        View content = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(content, new OnApplyWindowInsetsListener() {
            @Override public WindowInsetsCompat onApplyWindowInsets(View v, WindowInsetsCompat insets) {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                return insets;
            }
        });
        WindowInsetsControllerCompat c0 = WindowCompat.getInsetsController(w, w.getDecorView());
        if (c0 != null) c0.setAppearanceLightStatusBars(false);

        // Tai thỏ: cho nội dung vẽ vào vùng cutout ở cạnh ngắn (nếu không, ẩn status bar xong vẫn còn dải đen ở chỗ tai thỏ)
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }

        // Cầu nối cho trang web (chỉ 2 hàm giao diện, không lộ gì khác)
        WebView wv = getBridge().getWebView();
        wv.addJavascriptInterface(new ZFNative(), "ZFNative");

        // Vân tay / passkey (WebAuthn): WebView Android MẶC ĐỊNH TẮT → trang không thấy window.PublicKeyCredential nên web báo
        // "cần HTTPS hoặc localhost" dù đang là HTTPS. Bật bằng androidx.webkit (≥1.12) + Credential Manager.
        // Điều kiện đủ: (1) dependency androidx.webkit / androidx.credentials (xem android.yml), (2) máy chủ phục vụ
        // /.well-known/assetlinks.json khớp package + SHA-256 chữ ký APK (Server/Passkey/passkey.js), (3) WebView đủ mới.
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
                WebSettingsCompat.setWebAuthenticationSupport(wv.getSettings(), WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP);
                webAuthnOn = true;
            }
        } catch (Throwable ignored) { /* WebView cũ / thiếu thư viện → app vẫn chạy bình thường, chỉ không có vân tay */ }

        // Tải tệp (ảnh, file AI gửi, tệp trong chat…): WebView mặc định KHÔNG tự tải → chuyển cho DownloadManager, lưu vào thư mục Tải xuống
        wv.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimeType, long contentLength) {
                startDownload(url, userAgent, contentDisposition, mimeType);
            }
        });

        // Splash có hiệu ứng: phủ lên WebView cho tới khi trang web tải xong (lỗi gì cũng bỏ qua — app vẫn mở bình thường)
        try {
            splash = new SplashOverlay(this, DEFAULT_STATUS_COLOR);
            splash.show((ViewGroup) findViewById(android.R.id.content), wv);
        } catch (Throwable ignored) {
            splash = null;
        }
    }

    @Override
    public void onDestroy() {
        if (splash != null) splash.destroy();
        super.onDestroy();
    }

    /** Trang WebView đang mở có đúng là máy chủ thật không (Endpoint.java) — xem ghi chú trong file đó. */
    private boolean isTrustedOrigin() {
        try {
            String cur = getBridge().getWebView().getUrl();
            if (cur == null) return false;
            String host = Uri.parse(cur).getHost();
            if (host == null) return false;
            String real = Endpoint.host();
            return host.equalsIgnoreCase(real) || host.toLowerCase().endsWith("." + real.toLowerCase());
        } catch (Exception e) {
            return false;
        }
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
            // Chỉ đính kèm cookie phiên đăng nhập nếu trang ĐANG MỞ đúng là máy chủ thật (Endpoint.java).
            // Phòng trường hợp ai đó sửa server.url trong capacitor.config.json trỏ app sang máy chủ khác
            // rồi cài đè — lúc đó app vẫn mở được nhưng không tự gửi cookie của m sang nơi lạ nữa.
            String cookie = isTrustedOrigin() ? CookieManager.getInstance().getCookie(url) : null;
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

    // ───────── Quyền: xin hết một lượt + bật GPS ─────────
    private static final int REQ_ALL = 7788;
    private boolean gpsAsked = false;

    private void requestAllPermissions() {
        if (isFinishing()) return;
        ArrayList<String> want = new ArrayList<String>();
        want.add("android.permission.ACCESS_FINE_LOCATION");
        want.add("android.permission.ACCESS_COARSE_LOCATION");
        want.add("android.permission.CAMERA");
        want.add("android.permission.RECORD_AUDIO");
        if (Build.VERSION.SDK_INT >= 33) {
            want.add("android.permission.POST_NOTIFICATIONS");
            want.add("android.permission.READ_MEDIA_IMAGES");
            want.add("android.permission.READ_MEDIA_VIDEO");
            want.add("android.permission.READ_MEDIA_AUDIO");
        } else {
            want.add("android.permission.READ_EXTERNAL_STORAGE");
            if (Build.VERSION.SDK_INT <= 28) want.add("android.permission.WRITE_EXTERNAL_STORAGE");
        }
        if (Build.VERSION.SDK_INT >= 31) want.add("android.permission.BLUETOOTH_CONNECT");

        ArrayList<String> need = new ArrayList<String>();
        for (String perm : want) {
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) need.add(perm);
        }
        if (need.isEmpty()) { askGpsOn(); return; }
        try {
            ActivityCompat.requestPermissions(this, need.toArray(new String[0]), REQ_ALL);
        } catch (Throwable t) { askGpsOn(); }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_ALL) askGpsOn();
    }

    /** GPS (dịch vụ vị trí) của máy đang tắt → WebView không lấy được toạ độ (nó không tự hiện hộp thoại bật như Chrome). Mở thẳng màn hình bật vị trí. */
    private void askGpsOn() {
        if (gpsAsked || isFinishing()) return;
        gpsAsked = true;   // mỗi lần mở app chỉ nhắc 1 lần
        try {
            boolean hasLoc = ContextCompat.checkSelfPermission(this, "android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED
                          || ContextCompat.checkSelfPermission(this, "android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED;
            if (!hasLoc) return;   // chưa có quyền vị trí thì bật GPS cũng vô ích
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return;
            boolean on = Build.VERSION.SDK_INT >= 28
                ? lm.isLocationEnabled()
                : (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
            if (on) return;
            new AlertDialog.Builder(this)
                .setTitle("Bật GPS")
                .setMessage("zFamily cần vị trí của máy. Bấm \"Bật GPS\" rồi bật vị trí ở màn hình tiếp theo.")
                .setPositiveButton("Bật GPS", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        try { startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); } catch (Throwable ignored) {}
                    }
                })
                .setNegativeButton("Để sau", null)
                .show();
        } catch (Throwable ignored) { /* không để lỗi phụ làm sập app */ }
    }

    @Override
    public void onResume() {
        super.onResume();
        applyBars();
        handler.removeCallbacks(injector);
        handler.post(injector);
    }

    @Override
    public void onPause() {
        handler.removeCallbacks(injector);
        super.onPause();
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
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); // vuốt mép trên để xem lại
            c.hide(WindowInsetsCompat.Type.statusBars());
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            c.show(WindowInsetsCompat.Type.statusBars());
        }
    }

    public class ZFNative {
        @JavascriptInterface
        public void setFullscreen(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    wantHidden = on;
                    applyBars();
                }
            });
        }

        /** Phiên bản APK, ví dụ "1.0.5 (21)" — Cài đặt → Phiên & thiết bị hiện ở dòng "Chạy trên". */
        @JavascriptInterface
        public String getAppVersion() {
            try {
                PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                return pi.versionName + " (" + code + ")";
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void setStatusBarColor(final String hex) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    Window w = getWindow();
                    try {
                        if (hex == null || hex.trim().isEmpty()) {
                            w.setStatusBarColor(DEFAULT_STATUS_COLOR);
                            w.setBackgroundDrawable(new ColorDrawable(DEFAULT_STATUS_COLOR));
                            WindowInsetsControllerCompat cd = WindowCompat.getInsetsController(w, w.getDecorView());
                            if (cd != null) cd.setAppearanceLightStatusBars(false);
                            return;
                        }
                        int color = Color.parseColor(hex.trim());
                        w.setStatusBarColor(color);
                        w.setBackgroundDrawable(new ColorDrawable(color)); // nền cửa sổ theo màu hòa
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
