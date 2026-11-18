package org.dzaycrazy.zfamily;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.provider.Settings;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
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
import com.getcapacitor.WebViewListener;

/**
 * zFamily — ẩn thanh trạng thái (giờ, pin, sóng) + cho nội dung tràn vào vùng tai thỏ.
 * Web (Cài đặt → Điện thoại) gọi qua cầu nối:  window.ZFNative.setFullscreen(bool)  và  window.ZFNative.setStatusBarColor("#rrggbb" | "").
 * Chạy nền 5 phút sau khi thoát app (BgKeepAlive / KeepAliveService), tự lưu ảnh / video vào thư viện máy (ZFMediaSaver).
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
                // Chỉ chèn JS khi trang còn thiếu (trước đây chèn lại SHIM mỗi 1,2 giây → giật lúc gõ phím)
                wv.evaluateJavascript("(function(){return (window.__zfShim&&window.__zfIme)?'1':'0';})()", new ValueCallback<String>() {
                    @Override public void onReceiveValue(String v2) {
                        if ("\"1\"".equals(v2)) return;
                        wv.evaluateJavascript(SHIM, null);
                        wv.evaluateJavascript(IME_SHIM, null);
                    }
                });
            } catch (Exception ignored) { }
            handler.postDelayed(this, 1200);
        }
    };
    private boolean reloadedOnce = false;
    private boolean webAuthnOn = false;         // WebView đã được bật WebAuthn (vân tay / passkey)
    private SplashOverlay splash;               // màn hình mở app có hiệu ứng (logo reveal)
    private ZFMediaSaver saver;                 // ghi ảnh / video web gửi sang vào thư viện máy
    private ZFGallery gallery;                  // đọc ảnh trong máy cho khay ảnh của web (web v50.96+)
    private boolean forceFinish = false;        // true = finish() là đóng thật (hết 5 phút chạy nền); false = "thoát app" chỉ đưa về nền
    private volatile boolean rendererGone = false;   // tiến trình render của WebView đã chết (hệ thống thu hồi / sập) → phải dựng lại Activity
    private final Runnable trimTask = new Runnable() {
        @Override public void run() { if (!BgKeepAlive.isVisible()) clearWebCache(); }
    };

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
        // Quyền theo nhu cầu: lấy vị trí lỗi → nhắc bật GPS; mic chạy → xin Bluetooth nếu có tai nghe BT; bật thông báo → xin quyền thông báo
        "try{var g=navigator.geolocation;if(g&&!g.__zf){g.__zf=1;" +
        "  ['getCurrentPosition','watchPosition'].forEach(function(k){var o=g[k];if(!o)return;" +
        "    g[k]=function(ok,er,op){return o.call(g,ok,function(e){try{if(e&&(e.code===1||e.code===2))N.ensureGps();}catch(x){}if(er)er(e);},op);};});}}catch(e){}" +
        "try{var md=navigator.mediaDevices;if(md&&md.getUserMedia&&!md.__zf){md.__zf=1;var gu=md.getUserMedia.bind(md);" +
        "  md.getUserMedia=function(c){var p=gu(c);if(c&&c.audio){p.then(function(){try{N.ensureBluetooth();}catch(x){}},function(){});}return p;};}}catch(e){}" +
        "try{if(window.Notification&&Notification.requestPermission&&!Notification.__zf){Notification.__zf=1;var rp=Notification.requestPermission.bind(Notification);" +
        "  Notification.requestPermission=function(){try{N.requestNotifications();}catch(x){}return rp.apply(null,arguments);};}}catch(e){}" +
        "})();";

    // Lưới an toàn cho bộ gõ có "vùng đang soạn" (Telex/VNI tiếng Việt, tiếng Hàn, Nhật, Trung, Pháp, Đức… cần dấu):
    // trong lúc đang soạn chữ, nếu script của trang gán lại input.value / textarea.value (lọc ký tự, tự định dạng, render lại…)
    // thì vùng soạn bị phá → không ra dấu. Ở đây chặn các lệnh gán đó CHỈ khi ô đang được soạn chữ (gán rỗng để xoá/gửi vẫn chạy).
    private static final String IME_SHIM =
        "(function(){" +
        "if(window.__zfIme)return;window.__zfIme=1;" +
        "var cur=null;" +
        "document.addEventListener('compositionstart',function(e){cur=e.target;},true);" +
        "document.addEventListener('compositionend',function(){cur=null;},true);" +
        "document.addEventListener('blur',function(){cur=null;},true);" +
        "function patch(P){try{" +
        "  var d=Object.getOwnPropertyDescriptor(P,'value');" +
        "  if(!d||!d.set||!d.get)return;" +
        "  Object.defineProperty(P,'value',{configurable:true,enumerable:d.enumerable,get:d.get," +
        "    set:function(v){" +
        "      if(cur===this&&document.activeElement===this&&v!=null&&String(v)!=='')return;" +
        "      d.set.call(this,v);" +
        "    }});" +
        "}catch(e){}}" +
        "patch(HTMLInputElement.prototype);patch(HTMLTextAreaElement.prototype);" +
        "})();";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // KHÔNG xin quyền lúc mở app. Quyền chỉ hiện khi tính năng cần tới:
        //  - camera / mic / vị trí: BridgeWebChromeClient của Capacitor tự hỏi khi trang gọi getUserMedia / geolocation
        //  - GPS đang tắt: shim bên dưới gọi ZFNative.ensureGps() khi lấy vị trí lỗi
        //  - thông báo: web gọi ZFNative.requestNotifications() (hoặc Notification.requestPermission) khi người dùng bật thông báo
        //  - Bluetooth: ZFNative.ensureBluetooth() sau khi mic chạy mà đang cắm tai nghe/loa Bluetooth
        //  - lưu tệp (Android 9 trở xuống): hỏi lúc bấm tải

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
        // GIF / hình dán từ bàn phím (Gboard…): ZFWebView khai báo loại ảnh nhận được + gắn cầu nối ZFKeyboard (cùng lúc với ZFNative → cùng 1 lần tải lại nếu trễ)
        if (wv instanceof ZFWebView) ((ZFWebView) wv).install();
        saver = new ZFMediaSaver(getApplicationContext());
        gallery = new ZFGallery(getApplicationContext());

        // Tiến trình render của WebView bị hệ thống thu hồi (hết RAM lúc chạy nền) hoặc sập: nếu không xử lý, Android tắt luôn cả app.
        // Ở đây đánh dấu rồi dựng lại Activity (có splash, tải lại trang) — người dùng chỉ thấy app mở lại, không thấy báo lỗi.
        try {
            getBridge().addWebViewListener(new WebViewListener() {
                @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                    rendererGone = true;
                    runOnUiThread(new Runnable() {
                        @Override public void run() { if (BgKeepAlive.isVisible() && !isFinishing()) { rendererGone = false; recreate(); } }
                    });
                    return true;
                }
            });
        } catch (Throwable ignored) {}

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
        handler.removeCallbacks(trimTask);
        if (saver != null) saver.abortAll();
        BgKeepAlive.onActivityDestroyed(this);
        super.onDestroy();
    }

    // ───────── Chạy nền 5 phút ─────────
    /** Đóng thật (BgKeepAlive gọi khi hết 5 phút): bỏ chặn finish() rồi finish. */
    void closeForReal() {
        forceFinish = true;
        finish();
    }

    /**
     * "Thoát app" (web gọi App.exitApp() khi bấm Back 2 lần → Capacitor gọi finish()) KHÔNG đóng thật mà đưa app về nền,
     * để mở lại không phải tải lại. BgKeepAlive đếm 5 phút rồi tự đóng thật (closeForReal).
     */
    @Override
    public void finish() {
        if (!forceFinish && !isChangingConfigurations() && BgKeepAlive.isVisible()) {
            BgKeepAlive.begin(this);          // bật dịch vụ nền khi app còn ở trước màn hình (Android 12+ mới cho bật)
            if (moveTaskToBack(true)) return;
        }
        super.finish();
    }

    /** Về nền → bắt đầu đếm 5 phút + dọn RAM; mở lại → huỷ đếm. Xem BgKeepAlive. */
    @Override
    public void onStart() {
        super.onStart();
        BgKeepAlive.onShown(this);
        handler.removeCallbacks(trimTask);
        if (rendererGone && !isFinishing()) { rendererGone = false; recreate(); }
    }

    @Override
    public void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && !isFinishing()) {
            BgKeepAlive.begin(this);
            handler.removeCallbacks(trimTask);
            handler.postDelayed(trimTask, 3000);   // sau 3 giây ở nền: xả bộ nhớ đệm trong RAM của trang
        }
    }

    /** Hệ thống báo thiếu RAM: đang ở nền thì xả bộ nhớ đệm của WebView ngay (phần còn lại WebView tự thu nhỏ theo onTrimMemory). */
    @Override
    @SuppressWarnings("deprecation")
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (!BgKeepAlive.isVisible() && level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) clearWebCache();
    }

    /** Xả bộ nhớ đệm tài nguyên nằm trong RAM của WebView (false = không đụng bộ nhớ đệm trên đĩa → mở lại vẫn nhanh). */
    private void clearWebCache() {
        try { getBridge().getWebView().clearCache(false); } catch (Throwable ignored) {}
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
            // Android 9 trở xuống mới cần quyền ghi bộ nhớ để lưu vào Tải xuống → hỏi đúng lúc bấm tải, xong tự tải tiếp
            if (Build.VERSION.SDK_INT <= 28 && !has("android.permission.WRITE_EXTERNAL_STORAGE")) {
                dlUrl = url; dlAgent = userAgent; dlDisp = contentDisposition; dlMime = mimeType;
                ask("android.permission.WRITE_EXTERNAL_STORAGE", REQ_STORAGE);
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

    // ───────── Quyền: chỉ xin khi dùng tới ─────────
    private static final int REQ_NOTIF = 7791;
    private static final int REQ_BT = 7792;
    private static final int REQ_STORAGE = 7793;
    private static final int REQ_GALLERY = 7795;    // quyền xem ảnh trong máy cho khay ảnh của web
    private static final int REQ_SAVE = 7794;       // quyền ghi thư viện ảnh (Android 9 trở xuống) cho tính năng tự lưu của tab Camera
    private boolean gpsAsked = false;
    private boolean btAsked = false;
    private String dlUrl, dlAgent, dlDisp, dlMime;   // tải tệp đang chờ quyền lưu (Android 9 trở xuống)

    private boolean has(String perm) {
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void ask(String perm, int code) {
        try { ActivityCompat.requestPermissions(this, new String[]{perm}, code); } catch (Throwable ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE) {
            boolean ok = grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            String u = dlUrl, ag = dlAgent, di = dlDisp, mi = dlMime;
            dlUrl = dlAgent = dlDisp = dlMime = null;
            if (ok && u != null) startDownload(u, ag, di, mi);
            else Toast.makeText(this, "Cần quyền lưu tệp để tải xuống", Toast.LENGTH_SHORT).show();
        } else if (requestCode == REQ_GALLERY) {
            notifyGalleryChanged();     // cấp / từ chối / cấp một phần đều báo web để vẽ lại khay
        } else if (requestCode == REQ_SAVE) {
            boolean ok = grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, ok ? "Đã cấp quyền — bấm Lưu lại để lưu vào máy" : "Cần quyền lưu tệp để lưu vào máy", Toast.LENGTH_SHORT).show();
        }
    }

    // ───────── Khay ảnh của web: đọc ảnh trong máy (ZFGallery) ─────────
    private volatile long trustAt = 0;
    private volatile boolean trustVal = false;

    /** Gọi từ luồng cầu nối của WebView: getUrl() chỉ được gọi trên luồng giao diện → nhờ luồng giao diện hỏi hộ, nhớ kết quả 5 giây (mỗi ô ảnh gọi 1 lần). */
    private boolean trustedFromBridge() {
        long now = SystemClock.elapsedRealtime();
        if (now - trustAt < 5000) return trustVal;
        boolean v;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            v = isTrustedOrigin();
        } else {
            final java.util.concurrent.FutureTask<Boolean> t = new java.util.concurrent.FutureTask<>(new java.util.concurrent.Callable<Boolean>() {
                @Override public Boolean call() { return isTrustedOrigin(); }
            });
            runOnUiThread(t);
            try { v = t.get(1500, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Throwable e) { return false; }
        }
        trustVal = v;
        trustAt = now;
        return v;
    }

    private void requestGallery() {
        if (isFinishing()) return;
        try {
            String[] perms = Build.VERSION.SDK_INT >= 34
                ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"}   // Android 14+: hộp "Chọn ảnh / Cho phép tất cả"
                : Build.VERSION.SDK_INT >= 33
                    ? new String[]{"android.permission.READ_MEDIA_IMAGES"}
                    : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
            ActivityCompat.requestPermissions(this, perms, REQ_GALLERY);
        } catch (Throwable ignored) {}
    }

    /** Báo cho khay ảnh trong trang: quyền vừa đổi → đọc lại trạng thái + danh sách. */
    private void notifyGalleryChanged() {
        try {
            getBridge().getWebView().evaluateJavascript("try{window.ChatPhotoTray&&ChatPhotoTray.nativeChanged&&ChatPhotoTray.nativeChanged();}catch(e){}", null);
        } catch (Throwable ignored) {}
    }

    /** Thông báo (Android 13+): chỉ hỏi khi web gọi. */
    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || isFinishing()) return;
        if (!has("android.permission.POST_NOTIFICATIONS")) ask("android.permission.POST_NOTIFICATIONS", REQ_NOTIF);
    }

    /** Bluetooth (Android 12+): chỉ hỏi khi đang có tai nghe/loa Bluetooth được cắm VÀ mic vừa được dùng. Mỗi lần mở app hỏi tối đa 1 lần. */
    private void askBluetoothIfNeeded() {
        if (Build.VERSION.SDK_INT < 31 || btAsked || isFinishing()) return;
        if (has("android.permission.BLUETOOTH_CONNECT")) return;
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            boolean bt = false;
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == AudioDeviceInfo.TYPE_BLE_HEADSET) { bt = true; break; }
            }
            if (!bt) return;
            btAsked = true;
            ask("android.permission.BLUETOOTH_CONNECT", REQ_BT);
        } catch (Throwable ignored) {}
    }

    /** GPS (dịch vụ vị trí) của máy đang tắt → WebView không lấy được toạ độ (nó không tự hiện hộp thoại bật như Chrome). Chỉ nhắc khi web thật sự lấy vị trí mà lỗi. */
    private void askGpsOn() {
        if (gpsAsked || isFinishing()) return;
        try {
            boolean hasLoc = has("android.permission.ACCESS_FINE_LOCATION") || has("android.permission.ACCESS_COARSE_LOCATION");
            if (!hasLoc) return;   // chưa cấp quyền vị trí thì chưa nhắc GPS (Capacitor đang hỏi quyền)
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return;
            boolean on = Build.VERSION.SDK_INT >= 28
                ? lm.isLocationEnabled()
                : (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
            if (on) return;
            gpsAsked = true;   // mỗi lần mở app nhắc 1 lần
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
        if (hasFocus && wantHidden) applyBars(); // bàn phím / kéo thanh thông báo xong thì ẩn lại (đang hiện thanh thì khỏi đụng cửa sổ)
    }

    private int barsState = -1;   // -1 chưa biết, 0 đang hiện, 1 đang ẩn — chỉ đụng vào cửa sổ khi đổi trạng thái (đụng liên tục làm bộ gõ khởi động lại)

    private void applyBars() {
        Window w = getWindow();
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        if (c == null) return;
        if (wantHidden) {
            if (barsState != 1) w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); // vuốt mép trên để xem lại
            c.hide(WindowInsetsCompat.Type.statusBars());   // ẩn lại sau khi bàn phím / thanh thông báo làm nó hiện
            barsState = 1;
        } else if (barsState != 0) {
            w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            c.show(WindowInsetsCompat.Type.statusBars());
            barsState = 0;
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

        /** Web gọi khi lấy vị trí lỗi → nếu GPS máy đang tắt thì mới hiện hộp thoại bật. */
        @JavascriptInterface
        public void ensureGps() {
            runOnUiThread(new Runnable() { @Override public void run() { askGpsOn(); } });
        }

        /** Web gọi khi người dùng bật thông báo → lúc đó mới hiện hộp xin quyền thông báo (Android 13+). */
        @JavascriptInterface
        public void requestNotifications() {
            runOnUiThread(new Runnable() { @Override public void run() { askNotifications(); } });
        }

        @JavascriptInterface
        public boolean hasNotifications() {
            return Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS");
        }

        /** Web gọi sau khi mic chạy → chỉ xin quyền Bluetooth nếu đang cắm tai nghe/loa Bluetooth. */
        @JavascriptInterface
        public void ensureBluetooth() {
            runOnUiThread(new Runnable() { @Override public void run() { askBluetoothIfNeeded(); } });
        }

        // ── Tự lưu ảnh / video vào thư viện máy (tab Camera, web v50.88+) ──
        // Web gọi: saveMediaBegin(tên, mime) → id · saveMediaChunk(id, base64) × N · saveMediaEnd(id) · lỗi: saveMediaAbort(id).
        // Chạy trên luồng riêng của WebView → ZFMediaSaver tự đồng bộ; riêng việc xin quyền phải đưa về luồng giao diện.
        @JavascriptInterface
        public String saveMediaBegin(String name, String mime) {
            if (ZFMediaSaver.needsStoragePermission() && !has("android.permission.WRITE_EXTERNAL_STORAGE")) {
                runOnUiThread(new Runnable() { @Override public void run() { if (!isFinishing()) ask("android.permission.WRITE_EXTERNAL_STORAGE", REQ_SAVE); } });
                return "";   // lần này chưa lưu được; web báo "Không lưu được vào máy", cấp quyền xong bấm Lưu lại
            }
            return saver == null ? "" : saver.begin(name, mime);
        }

        @JavascriptInterface
        public boolean saveMediaChunk(String id, String base64) {
            return saver != null && saver.chunk(id, base64);
        }

        @JavascriptInterface
        public boolean saveMediaEnd(String id) {
            return saver != null && saver.end(id);
        }

        @JavascriptInterface
        public void saveMediaAbort(String id) {
            if (saver != null) saver.abort(id);
        }

        // ── Khay ảnh: đọc ảnh trong máy (web v50.96+). Mọi hàm chỉ chạy khi trang đang mở ĐÚNG là máy chủ thật; còn lại trả "off" / rỗng. ──
        @JavascriptInterface
        public String galleryState() {
            return gallery == null || !trustedFromBridge() ? "off" : gallery.state();
        }

        @JavascriptInterface
        public void galleryRequest() {
            if (gallery == null || !trustedFromBridge()) return;
            runOnUiThread(new Runnable() { @Override public void run() { requestGallery(); } });
        }

        @JavascriptInterface
        public String galleryList(int limit, int offset) {
            return gallery == null || !trustedFromBridge() ? "[]" : gallery.list(limit, offset);
        }

        @JavascriptInterface
        public String galleryThumb(String id, int px) {
            return gallery == null || !trustedFromBridge() ? "" : gallery.thumb(id, px);
        }

        @JavascriptInterface
        public String galleryInfo(String id) {
            return gallery == null || !trustedFromBridge() ? "" : gallery.info(id);
        }

        @JavascriptInterface
        public String galleryChunk(String id, int index, int size) {
            return gallery == null || !trustedFromBridge() ? "" : gallery.chunk(id, index, size);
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
