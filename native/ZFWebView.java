package org.dzaycrazy.zfamily;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.Base64;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.JavascriptInterface;

import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.core.view.inputmethod.InputConnectionCompat;
import androidx.core.view.inputmethod.InputContentInfoCompat;

import com.getcapacitor.CapacitorWebView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * zFamily — WebView cho phép bàn phím (Gboard…) gửi GIF / HÌNH DÁN / ảnh vào ô nhập.
 *
 * Vì sao cần: nút GIF / Hình dán của Gboard chỉ sáng khi ô đang gõ KHAI BÁO loại ảnh nó nhận (EditorInfo.contentMimeTypes).
 * WebView mặc định không khai báo → Gboard báo "Ứng dụng này không hỗ trợ Hình dán ở đây". Web không tự sửa được, phải làm ở app.
 *
 * Lớp này kế thừa CapacitorWebView (giữ nguyên hành vi của Capacitor) và được gắn vào app bằng layout
 * native/bridge_layout_main.xml (CI chép đè lên res/layout/ — xem .github/workflows/android.yml).
 * MainActivity gọi install() trước khi trang tải để web biết app đã hỗ trợ (cầu nối window.ZFKeyboard).
 * Ảnh nhận được gửi sang web qua ChatKb.fromNative(mime, tên, base64) (Server/Chat/public/chat-keyboard.js).
 */
public class ZFWebView extends CapacitorWebView {

    // "image/*" + "image/webp.wasticker" (bộ hình dán kiểu WhatsApp) để bàn phím KHÔNG lọc mất hình dán lạ; web tự nhận dạng lại bằng byte đầu.
    private static final String[] MIMES = {"image/gif", "image/png", "image/webp", "image/webp.wasticker", "image/jpeg", "image/avif", "image/bmp", "image/heic", "image/*"};
    private static final String TAG = "ZFKeyboard";
    private static final int MAX_BYTES = 12 * 1024 * 1024;   // khớp NATIVE_MAX ở chat-keyboard.js
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    public ZFWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** Gọi 1 lần sau khi tạo WebView, TRƯỚC khi trang tải: đăng ký cầu nối ZFKeyboard để web biết app đã hỗ trợ. */
    public void install() {
        addJavascriptInterface(new Object() {
            @JavascriptInterface
            public boolean acceptsKeyboardContent() { return true; }
        }, "ZFKeyboard");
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
            catch (Exception e) { Log.w(TAG, "requestPermission lỗi", e); fail("perm"); return false; }
        }
        String m = null;
        try { m = info.getDescription().getMimeType(0); } catch (Exception ignored) {}
        final String mime = m != null ? m : "image/gif";
        final boolean release = needRelease;
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    byte[] bytes = readLimited(info);
                    if (bytes == null) {
                        fail("big");
                    } else if (bytes.length == 0) {
                        Log.w(TAG, "nội dung rỗng: " + info.getContentUri());
                        fail("empty");
                    } else {
                        // web nhận dạng lại định dạng bằng byte đầu → mime ở đây (kể cả image/webp.wasticker) chỉ là gợi ý
                        final String js = "window.ChatKb&&ChatKb.fromNative(" + JSONObject.quote(mime) + ",\"\","
                                + JSONObject.quote(Base64.encodeToString(bytes, Base64.NO_WRAP)) + ")";
                        post(new Runnable() { @Override public void run() { evaluateJavascript(js, null); } });
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "không đọc được ảnh từ bàn phím: " + info.getContentUri(), t);
                    fail("read");
                } finally {
                    if (release) { try { info.releasePermission(); } catch (Throwable ignored) {} }
                }
            }
        });
        return true;
    }

    /** Báo lỗi cho web để người dùng thấy thông báo (trước đây mọi lỗi đều im lặng → "bấm sticker mà không có gì xảy ra"). */
    private void fail(final String code) {
        post(new Runnable() { @Override public void run() {
            evaluateJavascript("window.ChatKb&&ChatKb.nativeFail&&ChatKb.nativeFail(" + JSONObject.quote(code) + ")", null);
        }});
    }

    /** Đọc tối đa MAX_BYTES. Trả null nếu quá lớn (không nạp cả file khổng lồ vào RAM). */
    private byte[] readLimited(InputContentInfoCompat info) throws Exception {
        InputStream in = getContext().getContentResolver().openInputStream(info.getContentUri());
        if (in == null) return new byte[0];
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
            byte[] buf = new byte[16 * 1024];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) return null;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }
}
