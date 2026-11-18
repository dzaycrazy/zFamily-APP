package org.dzaycrazy.zfamily;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Size;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * zFamily — ĐỌC ẢNH TRONG MÁY cho KHAY ẢNH kiểu Messenger của web (web v50.96 trở lên, Cài đặt không cần bật gì).
 *
 * Web (Server/Chat/public/chat-photo-tray.js) gọi qua cầu nối ZFNative (MainActivity.java):
 *   galleryState()                    → "full" | "partial" | "none" | "off"     (quyền xem ảnh hiện có; "off" = không được phép dùng)
 *   galleryRequest()                  → hiện hộp xin quyền xem ảnh; xong app gọi lại ChatPhotoTray.nativeChanged() trong trang
 *   galleryList(limit, offset)        → JSON [{id,name,mime,size,w,h,t}] — ảnh mới nhất trước
 *   galleryThumb(id, px)              → hình nhỏ JPEG base64 (cạnh dài ≈ px) để vẽ lưới
 *   galleryInfo(id)                   → JSON {name,mime,size}
 *   galleryChunk(id, index, size)     → mảnh số `index` (mỗi mảnh `size` byte) của ảnh GỐC, base64 — web tự kéo rồi ráp thành File
 *
 * Nguồn là MediaStore (thư viện ảnh của máy). Ảnh Google Photos chỉ có trong đây khi đã tải về máy; muốn chọn ảnh chỉ nằm trên đám mây thì
 * dùng ô "Thư viện" của khay (bộ chọn ảnh của Android, có tab Google Photos).
 * Quyền: Android 14+ có thể được cấp MỘT PHẦN ("partial": người dùng chỉ chọn vài ảnh) → danh sách chỉ gồm những ảnh đó.
 * Chỉ ĐỌC ảnh (không ghi / xoá). Id chỉ nhận dạng số (MediaStore _ID) → không thể đọc đường dẫn tuỳ ý. Tối đa 100 MB / ảnh.
 * Ảnh KHÔNG bị bỏ vào RAM cả tệp: mỗi lần chỉ đọc 1 mảnh. EXIF vị trí bị hệ thống che sẵn (app không xin ACCESS_MEDIA_LOCATION lúc chạy).
 *
 * Các hàm chạy trên luồng riêng của WebView (không phải luồng giao diện); không giữ trạng thái nên không cần đồng bộ.
 * MainActivity chỉ gọi vào đây khi trang đang mở ĐÚNG là máy chủ thật (isTrustedOrigin) — xem ghi chú ở đó.
 */
final class ZFGallery {

    static final int MAX_LIST = 120;                        // 1 lần liệt kê tối đa bấy nhiêu ảnh (web xin 60 / lần, cuộn thì xin tiếp)
    static final long MAX_FILE = 100L * 1024 * 1024;        // ảnh lớn hơn thì không cho đọc (như đường hình dán của bàn phím)
    private static final int MIN_CHUNK = 1024, MAX_CHUNK = 4 * 1024 * 1024;

    private final Context ctx;

    ZFGallery(Context appContext) { this.ctx = appContext.getApplicationContext(); }

    private boolean has(String perm) {
        return ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED;
    }

    /** Quyền xem ảnh: "full" (tất cả) · "partial" (Android 14+: chỉ vài ảnh người dùng chọn) · "none". */
    String state() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (has("android.permission.READ_MEDIA_IMAGES")) return "full";
            if (Build.VERSION.SDK_INT >= 34 && has("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")) return "partial";
            return "none";
        }
        return has("android.permission.READ_EXTERNAL_STORAGE") ? "full" : "none";
    }

    /** Id hợp lệ = chuỗi số (MediaStore _ID) → Uri ảnh; sai dạng = null. Chặn mọi cách chui ra ngoài bộ sưu tập ảnh. */
    static Uri uriOf(String id) {
        if (id == null || id.length() == 0 || id.length() > 18) return null;
        for (int i = 0; i < id.length(); i++) { char c = id.charAt(i); if (c < '0' || c > '9') return null; }
        try { return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Long.parseLong(id)); }
        catch (Throwable t) { return null; }
    }

    /** JSON mảng ảnh, mới nhất trước. Rỗng "[]" khi chưa có quyền / lỗi. */
    String list(int limit, int offset) {
        JSONArray out = new JSONArray();
        if ("none".equals(state())) return "[]";
        limit = Math.max(1, Math.min(MAX_LIST, limit));
        offset = Math.max(0, offset);
        String[] proj = {
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT, MediaStore.Images.Media.DATE_ADDED
        };
        Cursor c = null;
        try {
            ContentResolver cr = ctx.getContentResolver();
            Uri coll = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            String sel = Build.VERSION.SDK_INT >= 29 ? MediaStore.MediaColumns.IS_PENDING + "=0" : null;   // ảnh đang ghi dở không hiện
            if (Build.VERSION.SDK_INT >= 26) {
                Bundle b = new Bundle();
                if (sel != null) b.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, sel);
                b.putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, new String[]{MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media._ID});
                b.putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING);
                b.putInt(ContentResolver.QUERY_ARG_LIMIT, limit);
                b.putInt(ContentResolver.QUERY_ARG_OFFSET, offset);
                c = cr.query(coll, proj, b, null);
            } else {                                              // Android 7-8: LIMIT/OFFSET đi kèm chuỗi sắp xếp (cấm từ Android 11, nhưng nhánh này không chạy ở đó)
                c = cr.query(coll, proj, null, null, "date_added DESC, _id DESC LIMIT " + limit + " OFFSET " + offset);
            }
            if (c == null) return "[]";
            while (c.moveToNext()) {
                String mime = c.getString(2);
                if (mime == null || !mime.toLowerCase(Locale.ROOT).startsWith("image/")) continue;
                JSONObject o = new JSONObject();
                o.put("id", String.valueOf(c.getLong(0)));
                o.put("name", c.getString(1) == null ? "" : c.getString(1));
                o.put("mime", mime);
                o.put("size", c.getLong(3));
                o.put("w", c.getInt(4));
                o.put("h", c.getInt(5));
                o.put("t", c.getLong(6));
                out.put(o);
            }
        } catch (Throwable t) {
            return "[]";
        } finally {
            if (c != null) { try { c.close(); } catch (Throwable ignored) {} }
        }
        return out.toString();
    }

    /** Hình nhỏ JPEG (base64, không xuống dòng) cạnh dài ≈ px (64–512). Chuỗi rỗng = lỗi / không có quyền. */
    String thumb(String id, int px) {
        Uri uri = uriOf(id);
        if (uri == null || "none".equals(state())) return "";
        px = Math.max(64, Math.min(512, px));
        Bitmap bm = null;
        try {
            if (Build.VERSION.SDK_INT >= 29) bm = ctx.getContentResolver().loadThumbnail(uri, new Size(px, px), null);
            else bm = decodeSampled(uri, px);
            if (bm == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream(24 * 1024);
            bm.compress(Bitmap.CompressFormat.JPEG, 72, bo);
            return Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        } finally {
            if (bm != null) { try { bm.recycle(); } catch (Throwable ignored) {} }
        }
    }

    /** Android 9 trở xuống: giải mã thu nhỏ (inSampleSize) rồi xoay theo EXIF — không nạp ảnh gốc 12 MP vào RAM. */
    private Bitmap decodeSampled(Uri uri, int px) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = cr.openInputStream(uri);
        if (in == null) return null;
        try { BitmapFactory.decodeStream(in, null, o); } finally { try { in.close(); } catch (Throwable ignored) {} }
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        in = cr.openInputStream(uri);
        if (in == null) return null;
        Bitmap bm;
        try { bm = BitmapFactory.decodeStream(in, null, o2); } finally { try { in.close(); } catch (Throwable ignored) {} }
        if (bm == null) return null;
        int rot = 0;
        if (Build.VERSION.SDK_INT >= 24) {
            InputStream ei = null;
            try {
                ei = cr.openInputStream(uri);
                if (ei != null) {
                    int ori = new ExifInterface(ei).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    rot = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                }
            } catch (Throwable ignored) {
            } finally {
                if (ei != null) { try { ei.close(); } catch (Throwable ignored) {} }
            }
        }
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
            if (r != bm) { bm.recycle(); bm = r; }
        }
        return bm;
    }

    /** JSON {name,mime,size} của 1 ảnh; chuỗi rỗng = không có / không phải ảnh / không có quyền. */
    String info(String id) {
        Uri uri = uriOf(id);
        if (uri == null || "none".equals(state())) return "";
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[]{MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.SIZE}, null, null, null);
            if (c == null || !c.moveToFirst()) return "";
            String mime = c.getString(1);
            if (mime == null || !mime.toLowerCase(Locale.ROOT).startsWith("image/")) return "";
            JSONObject o = new JSONObject();
            o.put("name", c.getString(0) == null ? "" : c.getString(0));
            o.put("mime", mime);
            o.put("size", c.getLong(2));
            return o.toString();
        } catch (Throwable t) {
            return "";
        } finally {
            if (c != null) { try { c.close(); } catch (Throwable ignored) {} }
        }
    }

    /** Mảnh số `index` (mỗi mảnh `size` byte) của ảnh gốc `id`, base64. Chuỗi rỗng = hết / không đọc được / quá 100 MB. */
    String chunk(String id, int index, int size) {
        Uri uri = uriOf(id);
        if (uri == null || index < 0 || size < MIN_CHUNK || size > MAX_CHUNK || "none".equals(state())) return "";
        ParcelFileDescriptor pfd = null;
        try {
            pfd = ctx.getContentResolver().openFileDescriptor(uri, "r");
            if (pfd == null) return "";
            long len = pfd.getStatSize();
            if (len > MAX_FILE) return "";
            long off = (long) index * size;
            if (len >= 0 && off >= len) return "";
            FileInputStream in = new FileInputStream(pfd.getFileDescriptor());
            in.getChannel().position(off);
            int want = len >= 0 ? (int) Math.min((long) size, len - off) : size;
            byte[] b = new byte[want];
            int got = 0;
            while (got < want) {
                int n = in.read(b, got, want - got);
                if (n < 0) break;
                got += n;
            }
            if (got <= 0) return "";
            return Base64.encodeToString(b, 0, got, Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        } finally {
            if (pfd != null) { try { pfd.close(); } catch (Throwable ignored) {} }
        }
    }
}
