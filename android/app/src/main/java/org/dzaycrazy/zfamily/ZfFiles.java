package org.dzaycrazy.zfamily;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Tệp đã tải (v43): (1) cấp quyền cho app khác MỞ tệp trong zfamily/downloads (ContentProvider tự viết, không cần androidx),
 * (2) chép tệp ra thư mục Tải xuống của máy (Download/zFamily). Rust gọi qua ZfBridge ("open_file", "export_download").
 * Tin nhắn thoại không bao giờ tới đây — Rust không đưa thoại vào kho tệp đã tải.
 */
public final class ZfFiles extends ContentProvider {
    static final String AUTH = "org.dzaycrazy.zfamily.files";

    /** Chỉ phục vụ tệp nằm trong .../zfamily/downloads/{images,videos,files}/ (không phải .tmp, không thoát bằng "..") */
    private static File checked(String path) throws FileNotFoundException {
        try {
            File f = new File(path).getCanonicalFile();
            String p = f.getPath();
            int i = p.indexOf("/zfamily/downloads/");
            if (i < 0) throw new FileNotFoundException("ngoài kho tệp");
            String rel = p.substring(i + "/zfamily/downloads/".length());
            if (!(rel.startsWith("images/") || rel.startsWith("videos/") || rel.startsWith("files/"))) throw new FileNotFoundException("ngoài kho tệp");
            if (!f.isFile()) throw new FileNotFoundException("không có tệp");
            return f;
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    static Uri uriFor(String path) {
        return new Uri.Builder().scheme("content").authority(AUTH).appendQueryParameter("p", path).build();
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("chỉ đọc");
        return ParcelFileDescriptor.open(checked(String.valueOf(uri.getQueryParameter("p"))), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
        try {
            File f = checked(String.valueOf(uri.getQueryParameter("p")));
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override public String getType(Uri uri) {
        return mimeOf(String.valueOf(uri.getQueryParameter("p")), null);
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }

    static String mimeOf(String name, String given) {
        if (given != null && !given.isEmpty() && !"*/*".equals(given)) return given;
        String ext = MimeTypeMap.getFileExtensionFromUrl(name.replace(" ", "_"));
        String m = ext == null || ext.isEmpty() ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        return m != null ? m : "application/octet-stream";
    }

    // ───────────── mở tệp bằng app khác ─────────────
    static void open(Activity act, String path, String mime) {
        try {
            checked(path); // chỉ mở tệp trong kho
        } catch (FileNotFoundException e) {
            throw new RuntimeException("Không tìm thấy tệp (có thể đã bị xoá)");
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uriFor(path), mimeOf(path, mime));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            act.startActivity(Intent.createChooser(i, null));
        } catch (ActivityNotFoundException e) {
            throw new RuntimeException("Không có ứng dụng nào mở được loại tệp này");
        }
    }

    // ───────────── xuất ra Tải xuống của máy ─────────────
    /** Trả đường hiển thị cho người dùng, vd "Download/zFamily/anh.jpg" */
    static String export(Activity act, String path, String name, String mime) throws Exception {
        File src = checked(path);
        String type = mimeOf(name, mime);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver r = act.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, type);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/zFamily");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri out = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (out == null) throw new RuntimeException("Không tạo được tệp trong Tải xuống");
            try (InputStream in = new FileInputStream(src); OutputStream o = r.openOutputStream(out)) {
                if (o == null) throw new RuntimeException("Không ghi được vào Tải xuống");
                copy(in, o);
            } catch (Exception e) {
                r.delete(out, null, null);
                throw e;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(out, done, null, null);
            return Environment.DIRECTORY_DOWNLOADS + "/zFamily/" + name;
        }
        // Android 7–9: cần quyền ghi bộ nhớ chung
        if (!ZfBridge.has(act, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            ZfBridge.askPublic(act, new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4722);
            throw new RuntimeException("Hãy cấp quyền lưu trữ rồi bấm lưu lại");
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "zFamily");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new RuntimeException("Không tạo được thư mục Tải xuống/zFamily");
        File dest = new File(dir, name);
        int n = 2;
        while (dest.exists()) {
            int dot = name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : "";
            dest = new File(dir, stem + " (" + n++ + ")" + ext);
        }
        try (InputStream in = new FileInputStream(src); OutputStream o = new java.io.FileOutputStream(dest)) {
            copy(in, o);
        }
        MediaScannerConnection.scanFile(act, new String[]{dest.getAbsolutePath()}, new String[]{type}, null);
        return "Download/zFamily/" + dest.getName();
    }

    private static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[64 * 1024];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        o.flush();
    }
}
