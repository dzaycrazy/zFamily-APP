package org.dzaycrazy.zfamily;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * zFamily — ghi ảnh / video web gửi sang vào THƯ VIỆN ẢNH của máy (tab Camera, web v50.88 trở lên).
 *
 * Web (Story/public/camera.js) gọi lần lượt qua ZFNative:
 *   saveMediaBegin(tên, mime) → id   ·   saveMediaChunk(id, base64) × N   ·   saveMediaEnd(id)   (lỗi giữa chừng: saveMediaAbort(id)).
 * Mỗi mảnh = 1,5 MiB dữ liệu thô (bội của 3) nên MỖI mảnh base64 tự giải mã độc lập — chỉ việc ghi nối tiếp vào cùng 1 OutputStream.
 * Không nạp cả tệp vào RAM: mỗi lúc chỉ giữ 1 mảnh (~2 MB chuỗi + ~1,5 MB byte).
 *
 * Ảnh → Pictures/zFamily · Video → Movies/zFamily.
 * Android 10+ (API 29+): ghi qua MediaStore, KHÔNG cần quyền lưu trữ. Android 9 trở xuống: cần WRITE_EXTERNAL_STORAGE (MainActivity hỏi lúc cần).
 *
 * Các hàm này được gọi từ luồng riêng của WebView (không phải luồng giao diện) nên đều synchronized.
 */
final class ZFMediaSaver {

    private static final long MAX_FILE = 2L * 1024 * 1024 * 1024;   // chặn 1 tệp quá lớn: bằng trần video story 2 GB (web v50.90+; trước là 120 MB khi story chỉ ≤ 20 MB)
    private static final int MAX_OPEN = 4;                      // số tệp đang ghi dở cùng lúc
    private static final long STALE_MS = 10 * 60 * 1000L;       // phiên ghi dở KHÔNG nhận thêm mảnh nào quá 10 phút thì huỷ (tính từ mảnh cuối, không phải từ lúc mở — video vài trăm MB ghi lâu hơn)

    private static final class Sess {
        final Uri uri;          // Android 10+
        final File file;        // Android 9-
        final OutputStream out;
        long last = SystemClock.elapsedRealtime();   // lần cuối nhận mảnh
        long written;
        Sess(Uri uri, File file, OutputStream out) { this.uri = uri; this.file = file; this.out = out; }
    }

    private final Context ctx;
    private final HashMap<String, Sess> sessions = new HashMap<>();

    ZFMediaSaver(Context appContext) { this.ctx = appContext.getApplicationContext(); }

    /** Android 9 trở xuống phải có quyền ghi bộ nhớ; 10+ luôn đủ điều kiện. */
    static boolean needsStoragePermission() { return Build.VERSION.SDK_INT < 29; }

    /** Tên tệp an toàn: bỏ ký tự cấm + dấu chấm đầu (chặn "..") + giới hạn độ dài. */
    private static String safeName(String name, boolean video) {
        String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.length() > 100) s = s.substring(s.length() - 100);
        if (s.isEmpty()) s = "zFamily_" + System.currentTimeMillis() + (video ? ".mp4" : ".jpg");
        return s;
    }

    /** Trả id phiên ghi; chuỗi rỗng = lỗi (mime lạ, quá nhiều tệp dở, không tạo được mục). */
    synchronized String begin(String name, String mime) {
        try {
            String mm = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
            int semi = mm.indexOf(';');           // "video/webm;codecs=vp9" → "video/webm"
            if (semi >= 0) mm = mm.substring(0, semi).trim();
            boolean video = mm.startsWith("video/");
            if (!video && !mm.startsWith("image/")) return "";   // chỉ nhận ảnh / video
            dropStale();
            if (sessions.size() >= MAX_OPEN) return "";
            String safe = safeName(name, video);
            String dirName = video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
            Sess sess;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mm);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, dirName + "/zFamily");
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);        // ẩn khỏi thư viện tới khi ghi xong
                ContentResolver cr = ctx.getContentResolver();
                Uri coll = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                Uri uri = cr.insert(coll, cv);
                if (uri == null) return "";
                OutputStream out = cr.openOutputStream(uri);
                if (out == null) { try { cr.delete(uri, null, null); } catch (Throwable ignored) {} return ""; }
                sess = new Sess(uri, null, out);
            } else {                                                  // Android 9-: ghi thẳng vào thư mục công cộng
                File dir = new File(Environment.getExternalStoragePublicDirectory(dirName), "zFamily");
                if (!dir.isDirectory() && !dir.mkdirs()) return "";
                File f = new File(dir, safe);
                if (f.exists()) {                                     // trùng tên → thêm hậu tố, không ghi đè ảnh cũ
                    int dot = safe.lastIndexOf('.');
                    String base = dot > 0 ? safe.substring(0, dot) : safe, ext = dot > 0 ? safe.substring(dot) : "";
                    f = new File(dir, base + "_" + System.currentTimeMillis() + ext);
                }
                sess = new Sess(null, f, new FileOutputStream(f));
            }
            String id = UUID.randomUUID().toString();
            sessions.put(id, sess);
            return id;
        } catch (Throwable t) {
            return "";
        }
    }

    synchronized boolean chunk(String id, String b64) {
        Sess s = id == null ? null : sessions.get(id);
        if (s == null || b64 == null) return false;
        try {
            byte[] b = Base64.decode(b64, Base64.DEFAULT);
            s.written += b.length;
            s.last = SystemClock.elapsedRealtime();
            if (s.written > MAX_FILE) { abort(id); return false; }
            s.out.write(b);
            return true;
        } catch (Throwable t) {
            abort(id);
            return false;
        }
    }

    synchronized boolean end(String id) {
        Sess s = id == null ? null : sessions.remove(id);
        if (s == null) return false;
        try {
            s.out.flush();
            s.out.close();
            if (s.written <= 0) { discard(s); return false; }       // tệp rỗng → không giữ
            if (s.uri != null) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);        // giờ mới hiện trong thư viện
                ctx.getContentResolver().update(s.uri, cv, null, null);
            } else if (s.file != null) {
                MediaScannerConnection.scanFile(ctx, new String[]{s.file.getAbsolutePath()}, null, null);   // Android 9-: báo thư viện thấy tệp mới
            }
            return true;
        } catch (Throwable t) {
            discard(s);
            return false;
        }
    }

    synchronized void abort(String id) {
        Sess s = id == null ? null : sessions.remove(id);
        if (s != null) discard(s);
    }

    /** Huỷ mọi phiên ghi dở (app đóng / web lỗi) — không để lại tệp nửa vời trong thư viện. */
    synchronized void abortAll() {
        for (Sess s : new ArrayList<>(sessions.values())) discard(s);
        sessions.clear();
    }

    private void dropStale() {
        long now = SystemClock.elapsedRealtime();
        for (Iterator<Map.Entry<String, Sess>> it = sessions.entrySet().iterator(); it.hasNext(); ) {
            Sess s = it.next().getValue();
            if (now - s.last > STALE_MS) { it.remove(); discard(s); }
        }
    }

    private void discard(Sess s) {
        try { s.out.close(); } catch (Throwable ignored) {}
        try {
            if (s.uri != null) ctx.getContentResolver().delete(s.uri, null, null);
            else if (s.file != null) s.file.delete();
        } catch (Throwable ignored) {}
    }
}
