package org.dzaycrazy.zfamily

import android.Manifest
import android.app.NativeActivity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Lớp con của NativeActivity — chỉ làm 1 việc: mở bộ chọn tệp của hệ thống và đưa kết quả về Rust.
 * Tệp được chép sang cacheDir/picked/ (content:// không đọc thẳng được từ Rust) rồi gọi nativeOnPicked.
 * Rust xoá tệp sau khi dùng xong; lần khởi động kế tiếp cũng dọn thư mục này.
 */
class MainActivity : NativeActivity() {
    companion object {
        init { System.loadLibrary("zfamily") }
        private const val REQ_PICK = 4711
        private const val REQ_NOTIF = 4712

        /** App đang hiện trên màn hình? (ZfNotify chỉ báo hệ thống khi ở nền) */
        @JvmStatic @Volatile var foreground: Boolean = false

        @Volatile private var inst: MainActivity? = null

        /** Java (ZfAudio / CallActivity…) báo sự kiện về Rust */
        @JvmStatic fun emit(op: String, arg: String) {
            try { inst?.nativeEvent(op, arg) } catch (_: Throwable) { }
        }
    }

    /** Rust nhận: audio_done · audio_error · rec_limit · call_closed · fg · bg (xem src/native.rs) */
    external fun nativeEvent(op: String, arg: String)

    /**
     * Cổng duy nhất Rust → Java (src/native.rs). Trả "ERR:<lý do>" khi lỗi.
     * Việc thật nằm ở ZfBridge.java.
     */
    fun bridge(op: String, arg: String): String =
        try { ZfBridge.handle(this, op, arg) } catch (e: Throwable) { "ERR:" + (e.message ?: e.toString()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inst = this
        // Android 13+: phải xin quyền hiện thông báo
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    // v38: báo thêm cho Rust để máy chủ biết mình Trực tuyến (đang mở app) hay Bận (đã rời app) — xem src/app/presence.rs
    override fun onResume() { super.onResume(); foreground = true; ZfNotify.clearAll(this); emit("fg", "") }
    override fun onPause() { foreground = false; emit("bg", ""); super.onPause() }

    /** (đường tệp đã chép[], tên gốc[], lỗi — rỗng nếu ổn; huỷ chọn = mảng rỗng + lỗi rỗng) */
    external fun nativeOnPicked(paths: Array<String>, names: Array<String>, error: String)

    // mimes: ảnh + video hoặc mọi loại tệp (xem native.rs). Gọi từ luồng bất kỳ của Rust qua JNI.
    // Lưu ý: KHÔNG ghi chuỗi "/" + "*" trong chú thích — Kotlin cho phép chú thích lồng nhau nên sẽ nuốt mất code bên dưới.
    fun pick(mimes: Array<String>, multiple: Boolean) {
        runOnUiThread {
            try {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    if (mimes.size == 1) {
                        type = mimes[0]
                    } else {
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, mimes)
                    }
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
                }
                startActivityForResult(Intent.createChooser(i, null), REQ_PICK)
            } catch (e: Exception) {
                nativeOnPicked(emptyArray(), emptyArray(), "Không mở được bộ chọn tệp: ${e.message}")
            }
        }
    }

    @Deprecated("NativeActivity chưa có Activity Result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK) return
        if (resultCode != RESULT_OK || data == null) {
            nativeOnPicked(emptyArray(), emptyArray(), "")
            return
        }
        val uris = ArrayList<Uri>()
        data.clipData?.let { c -> for (k in 0 until c.itemCount) uris.add(c.getItemAt(k).uri) }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        // chép tệp (có thể hàng trăm MB) → luồng nền, không chặn giao diện
        Thread {
            val paths = ArrayList<String>()
            val names = ArrayList<String>()
            var err = ""
            try {
                val dir = File(cacheDir, "picked").apply { mkdirs() }
                for ((n, u) in uris.withIndex()) {
                    var name = "tep"
                    contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { q ->
                        if (q.moveToFirst()) q.getString(0)?.let { name = it }
                    }
                    val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
                    val out = File(dir, "${System.currentTimeMillis()}_${n}_$safe")
                    contentResolver.openInputStream(u)?.use { input ->
                        out.outputStream().use { o -> input.copyTo(o, 64 * 1024) }
                    } ?: throw IllegalStateException("Không đọc được tệp đã chọn")
                    paths.add(out.absolutePath)
                    names.add(name)
                }
            } catch (e: Exception) {
                err = e.message ?: "Lỗi đọc tệp"
            }
            nativeOnPicked(paths.toTypedArray(), names.toTypedArray(), err)
        }.start()
    }

    /** Rust gọi để lấy thư mục chứa tệp đã chọn (dọn lúc khởi động). */
    fun pickedDir(): String = File(cacheDir, "picked").absolutePath
}
