package org.dzaycrazy.zfamily;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.Base64;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.widget.Toast;

import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.core.view.inputmethod.InputConnectionCompat;
import androidx.core.view.inputmethod.InputContentInfoCompat;

import com.getcapacitor.CapacitorWebView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * zFamily — WebView cho phép bàn phím (Gboard…) gửi GIF / HÌNH DÁN / ảnh vào ô nhập.
 *
 * Vì sao cần: nút GIF / Hình dán của Gboard chỉ sáng khi ô đang gõ KHAI BÁO loại ảnh nó nhận (EditorInfo.contentMimeTypes).
 * WebView mặc định không khai báo → Gboard báo "Ứng dụng này không hỗ trợ Hình dán ở đây". Web không tự sửa được, phải làm ở app.
 *
 * Lớp này kế thừa CapacitorWebView (giữ nguyên hành vi của Capacitor) và được gắn vào app bằng layout
 * native/bridge_layout_main.xml (CI chép đè lên res/layout/ — xem .github/workflows/android.yml).
 * MainActivity gọi install() trước khi trang tải để web biết app đã hỗ trợ (cầu nối window.ZFKeyboard).
 *
 * Chuyển ảnh sang web (tối đa 100 MB):
 *   1) ảnh bàn phím đưa vào được chép ra TỆP TẠM trong cache của app (không nạp cả ảnh vào RAM);
 *   2) báo web: ChatKb.fromNativeFile(id, mime, size);
 *   3) web TỰ KÉO từng mảnh 1,5 MiB qua ZFKeyboard.chunk(id, i, size) rồi gọi ZFKeyboard.release(id) → app xoá tệp tạm.
 * Server cũ (chưa có fromNativeFile) thì dùng đường cũ: ảnh ≤ 12 MB đẩy 1 lần dạng base64 qua ChatKb.fromNative(mime, tên, base64).
 */
public class ZFWebView extends CapacitorWebView {

    // "image/*" + "image/webp.wasticker" (bộ hình dán kiểu WhatsApp) để bàn phím KHÔNG lọc mất hình dán lạ; web tự nhận dạng lại bằng byte đầu.
    private static final String[] MIMES = {"image/gif", "image/png", "image/webp", "image/webp.wasticker", "image/jpeg", "image/avif", "image/bmp", "image/heic", "image/*"};
    private static final long MAX_BYTES = 100L * 1024 * 1024;        // khớp NATIVE_FILE_MAX ở chat-keyboard.js
    private static final long LEGACY_MAX = 12L * 1024 * 1024;         // đường cũ (1 chuỗi base64) — khớp NATIVE_MAX
    private static final long STALE_MS = 15 * 60 * 1000L;             // tệp tạm bị bỏ quên quá 15 phút thì xoá
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<String, File> staged = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();
    private final File dir;

    public ZFWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dir = new File(context.getCacheDir(), "zfkb");
    }

    /** Cầu nối window.ZFKeyboard mà trang gọi được. Chạy trên luồng riêng của WebView (không phải luồng giao diện). */
    private final class Bridge {
        @JavascriptInterface
        public boolean acceptsKeyboardContent() { return true; }

        /** Mảnh số `index` (mỗi mảnh `size` byte) của ảnh `id`, dạng base64. Chuỗi rỗng = hết / không có. */
        @JavascriptInterface
        public String chunk(String id, int index, int size) {
            File f = id == null ? null : staged.get(id);
            if (f == null || index < 0 || size < 1024 || size > 4 * 1024 * 1024) return "";
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                long off = (long) index * size;
                if (off >= r.length()) return "";
                byte[] b = new byte[(int) Math.min((long) size, r.length() - off)];
                r.seek(off);
                r.readFully(b);
                return Base64.encodeToString(b, Base64.NO_WRAP);
            } catch (Throwable t) {
                return "";
            }
        }

        /** Web đã kéo xong (hoặc bỏ) ảnh `id` → xoá tệp tạm. */
        @JavascriptInterface
        public void release(String id) { drop(id); }
    }

    @Override
    public void destroy() {
        try { io.shutdown(); } catch (Throwable ignored) {}    // không để luồng nền mồ côi sau khi WebView bị huỷ
        super.destroy();
    }

    /** Gọi 1 lần sau khi tạo WebView, TRƯỚC khi trang tải: đăng ký cầu nối ZFKeyboard để web biết app đã hỗ trợ. */
    public void install() {
        addJavascriptInterface(new Bridge(), "ZFKeyboard");
        io.execute(new Runnable() { @Override public void run() { cleanup(true); } });   // dọn tệp tạm còn sót từ lần chạy trước
    }

    private void drop(String id) {
        File f = id == null ? null : staged.remove(id);
        if (f != null) { try { f.delete(); } catch (Throwable ignored) {} }
    }

    /** Xoá tệp tạm mồ côi (all = mọi tệp, chỉ dùng lúc khởi động) hoặc bị bỏ quên quá STALE_MS. */
    private void cleanup(boolean all) {
        try {
            File[] fs = dir.listFiles();
            if (fs == null) return;
            long now = System.currentTimeMillis();
            for (File f : fs) {
                if (staged.containsValue(f) && !all) { if (now - f.lastModified() < STALE_MS) continue; }
                try { f.delete(); } catch (Throwable ignored) {}
            }
            if (all) staged.clear();
        } catch (Throwable ignored) {}
    }

    /** Thông báo của APP (Toast Android) — hiện được dù trang web lỗi / chưa sẵn sàng. */
    private void toast(final String msg) {
        post(new Runnable() { @Override public void run() {
            try { Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        }});
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection ic = super.onCreateInputConnection(outAttrs);   // null = đang không focus ô nhập nào
        if (ic == null) return null;
        // Khai báo loại ảnh nhận được cho MỌI ô nhập trong trang (ô soạn tin thật lẫn ô ẩn của cầu nối)
        EditorInfoCompat.setContentMimeTypes(outAttrs, MIMES);
        return InputConnectionCompat.createWrapper(ic, outAttrs, new InputConnectionCompat.OnCommitContentListener() {
            @Override
            public boolean onCommitContent(InputContentInfoCompat info, int flags, Bundle opts) {
                return onKeyboardContent(info, flags);
            }
        });
    }

    private boolean onKeyboardContent(final InputContentInfoCompat info, int flags) {
        boolean needRelease = false;
        if (Build.VERSION.SDK_INT >= 25 && (flags & InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0) {
            try { info.requestPermission(); needRelease = true; }
            catch (Exception e) { fail("perm"); return false; }
        }
        String m = null;
        try { m = info.getDescription().getMimeType(0); } catch (Exception ignored) {}
        final String mime = m != null ? m : "image/gif";
        final boolean release = needRelease;
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    cleanup(false);
                    if (!dir.isDirectory() && !dir.mkdirs()) { fail("read"); return; }
                    final File f = new File(dir, "kb_" + System.nanoTime());
                    long size = copyLimited(info, f);
                    if (size < 0) { f.delete(); fail("big"); return; }
                    if (size == 0) { f.delete(); fail("empty"); return; }
                    final String id = "k" + seq.incrementAndGet();
                    staged.put(id, f);
                    handOver(id, mime, size);
                } catch (Throwable t) {
                    fail("read");
                } finally {
                    if (release) { try { info.releasePermission(); } catch (Throwable ignored) {} }
                }
            }
        });
        return true;
    }

    /** Báo web có ảnh mới. Web mới → tự kéo từng mảnh (fromNativeFile); web cũ → đường base64 một lần (≤ 12 MB). */
    private void handOver(final String id, final String mime, final long size) {
        final String js = "(function(){try{var K=window.ChatKb;if(!K)return 'noKb';"
                + "if(K.fromNativeFile){K.fromNativeFile(" + JSONObject.quote(id) + "," + JSONObject.quote(mime) + "," + size + ");return 'file';}"
                + "return 'old';}catch(e){return 'err:'+e;}})()";
        post(new Runnable() { @Override public void run() {
            evaluateJavascript(js, new ValueCallback<String>() {
                @Override public void onReceiveValue(String v) {
                    if (v != null && v.contains("file")) return;     // web tự release(id) khi xong
                    if (v != null && v.contains("old")) {
                        if (size > LEGACY_MAX) { drop(id); toast("Ảnh lớn hơn 12 MB — cần cập nhật máy chủ zFamily để nhận."); return; }
                        io.execute(new Runnable() { @Override public void run() { sendLegacy(id, mime); } });
                        return;
                    }
                    drop(id);
                    toast("Web chưa nhận được hình dán (" + v + "). Thử mở lại đoạn chat.");
                }
            });
        }});
    }

    /** Đường cũ cho máy chủ chưa có fromNativeFile: cả ảnh (≤ 12 MB) thành 1 chuỗi base64. */
    private void sendLegacy(String id, final String mime) {
        File f = staged.get(id);
        try {
            if (f == null) return;
            byte[] bytes = new byte[(int) f.length()];
            try (InputStream in = new FileInputStream(f)) {
                int off = 0, n;
                while (off < bytes.length && (n = in.read(bytes, off, bytes.length - off)) > 0) off += n;
            }
            final String js = "(function(){try{if(!window.ChatKb||!window.ChatKb.fromNative)return 'noKb';"
                    + "window.ChatKb.fromNative(" + JSONObject.quote(mime) + ",\"\"," + JSONObject.quote(Base64.encodeToString(bytes, Base64.NO_WRAP)) + ");return 'ok';}catch(e){return 'err:'+e;}})()";
            post(new Runnable() { @Override public void run() {
                evaluateJavascript(js, new ValueCallback<String>() {
                    @Override public void onReceiveValue(String v) {
                        if (v == null || !v.contains("ok")) toast("Web chưa nhận được hình dán (" + v + "). Thử mở lại đoạn chat.");
                    }
                });
            }});
        } catch (Throwable t) {
            fail("read");
        } finally {
            drop(id);
        }
    }

    /** Lỗi đường hình dán → báo bằng Toast của APP (chắc chắn hiện, kể cả khi trang web chưa sẵn sàng). */
    private void fail(final String code) {
        String m;
        if ("big".equals(code)) m = "Hình từ bàn phím quá lớn (tối đa 100 MB)";
        else if ("perm".equals(code)) m = "Bàn phím không cấp quyền đọc hình dán này";
        else if ("empty".equals(code)) m = "Hình dán rỗng — thử chọn hình khác";
        else m = "Không đọc được hình dán từ bàn phím";
        toast(m);
    }

    /** Chép nội dung bàn phím đưa vào ra tệp. Trả số byte; -1 nếu vượt MAX_BYTES (không nạp cả ảnh vào RAM). */
    private long copyLimited(InputContentInfoCompat info, File dest) throws Exception {
        InputStream in = getContext().getContentResolver().openInputStream(info.getContentUri());
        if (in == null) return 0;
        try (OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) return -1;
                out.write(buf, 0, n);
            }
            return total;
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }
}
