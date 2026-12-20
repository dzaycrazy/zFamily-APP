package org.dzaycrazy.zfamily.next.ui.web

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.ui.NavRequest
import org.dzaycrazy.zfamily.next.ui.NavRequests
import org.json.JSONObject
import java.io.File
import java.io.OutputStream

/**
 * Cầu từ web sang native, tên `ZFNative` trong trang. Chỉ chứa việc WebView không tự làm được:
 * gọi 1-1 bằng lõi native và lưu tệp `blob:` do trang tự tạo. Hàm chạy ở luồng JavaBridge, không phải luồng chính.
 */
internal class ZfBridge(private val ctx: Context, private val requests: NavRequests) {

    private val lock = Any()
    private val sinks = HashMap<Int, Sink>()
    private var nextId = 1

    @JavascriptInterface
    fun startCall(cid: String, type: String, peer: String) {
        val kind = when (type) {
            "voice" -> CallKind.Voice
            "video" -> CallKind.Video
            else -> return
        }
        if (cid.isEmpty() || cid.length > MAX_CID) return
        requests.post(NavRequest.StartCall(cid, kind, peer.take(MAX_PEER)))
    }

    /** Mở một tệp đích; trả id để gửi từng đoạn. -1 = không tạo được. */
    @JavascriptInterface
    fun saveOpen(name: String, mime: String): Int = synchronized(lock) {
        if (sinks.size >= MAX_OPEN) return -1
        val sink = openSink(ctx, safeName(name), mime.take(100)) ?: return -1
        val id = nextId++
        sinks[id] = sink
        id
    }

    @JavascriptInterface
    fun saveChunk(id: Int, base64: String): Boolean = synchronized(lock) {
        val sink = sinks[id] ?: return false
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            sink.written += bytes.size
            if (sink.written > MAX_BYTES) throw IllegalStateException("quá giới hạn")
            sink.out.write(bytes)
            true
        } catch (e: Exception) {
            sinks.remove(id)
            sink.abort()
            false
        }
    }

    @JavascriptInterface
    fun saveClose(id: Int, ok: Boolean) {
        val sink = synchronized(lock) { sinks.remove(id) } ?: return
        val saved = ok && sink.finish()
        if (!saved) sink.abort()
        toast(if (saved) "Đã lưu ${sink.name}" else "Không lưu được tệp")
    }

    private fun toast(text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }
    }

    private class Sink(val name: String, val out: OutputStream, val finish: () -> Boolean, val abort: () -> Unit) {
        var written = 0L
    }

    private companion object {
        const val MAX_CID = 64
        const val MAX_PEER = 80
        const val MAX_OPEN = 2
        const val MAX_BYTES = 1L shl 30

        fun safeName(raw: String): String {
            val cleaned = raw.substringAfterLast('/').substringAfterLast('\\').filter { it >= ' ' && it !in "<>:\"|?*" }.trim().take(120)
            return cleaned.ifEmpty { "zfamily-file" }
        }

        // Android 10+: thư mục Tải xuống chung qua MediaStore (không cần quyền). Cũ hơn: thư mục tải của riêng app, như đường tải https.
        fun openSink(ctx: Context, name: String, mime: String): Sink? = try {
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = ctx.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    if (mime.isNotEmpty()) put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                val out = uri?.let { resolver.openOutputStream(it) }
                if (uri == null || out == null) null else Sink(
                    name, out,
                    finish = {
                        out.close()
                        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                        true
                    },
                    abort = { runCatching { out.close() }; runCatching { resolver.delete(uri, null, null) } },
                )
            } else {
                val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
                val file = uniqueFile(dir, name)
                val out = file.outputStream()
                Sink(file.name, out, finish = { out.close(); true }, abort = { runCatching { out.close() }; file.delete() })
            }
        } catch (e: java.io.IOException) {
            null
        }

        fun uniqueFile(dir: File, name: String): File {
            var f = File(dir, name)
            if (!f.exists()) return f
            val base = name.substringBeforeLast('.', name)
            val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
            var n = 1
            while (f.exists()) f = File(dir, "$base ($n)$ext").also { n++ }
            return f
        }
    }
}

/**
 * Web tự tạo tệp bằng `URL.createObjectURL` (lưu story, xuất tin nhắn, ảnh đã sửa, tệp Code). Trang cho `fetch(blob:)` bị CSP `connect-src` chặn,
 * nên app nhớ Blob ngay lúc trang tạo URL, rồi đọc lại từ chính Blob đó khi WebView báo tải.
 */
internal object BlobCapture {
    /** Chạy ở onPageStarted: bọc createObjectURL một lần mỗi tài liệu. */
    const val HOOK_JS = "(function(){if(window.__zfBlobs)return;var m=window.__zfBlobs=new Map(),nm=window.__zfNames={};var o=URL.createObjectURL;" +
        "URL.createObjectURL=function(b){var u=o.call(URL,b);if(b instanceof Blob)m.set(u,b);return u;};" +
        "var r=URL.revokeObjectURL;URL.revokeObjectURL=function(u){setTimeout(function(){m.delete(u);delete nm[u];},60000);return r.call(URL,u);};" +
        // WebView không báo tên trong thuộc tính download của thẻ a, nên nhớ tên theo href lúc trang bấm (cả a.click() lập trình lẫn bấm thật)
        "var c=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(this.download&&this.href)nm[this.href]=this.download;return c.call(this);};" +
        "document.addEventListener('click',function(e){var a=e.target&&e.target.closest&&e.target.closest('a[download]');if(a&&a.href)nm[a.href]=a.getAttribute('download');},true);})()"

    /** Đọc Blob theo từng đoạn 384 KB (base64 từng đoạn) rồi đẩy qua cầu; không nạp cả tệp vào một chuỗi. */
    fun saveJs(url: String, name: String, mime: String): String =
        "(function(u,n,t){var b=window.__zfBlobs&&window.__zfBlobs.get(u);if(!b||!window.ZFNative)return;" +
            "var id=ZFNative.saveOpen((window.__zfNames&&window.__zfNames[u])||n,t||b.type||'');if(id<0)return;" +
            "function fail(){try{ZFNative.saveClose(id,false);}catch(e){}}" +
            "var CH=393216,pos=0;(function next(){if(pos>=b.size){ZFNative.saveClose(id,true);return;}" +
            "var fr=new FileReader();fr.onerror=fail;" +
            "fr.onload=function(){var s=fr.result;if(ZFNative.saveChunk(id,s.slice(s.indexOf(',')+1))){pos+=CH;next();}else fail();};" +
            "fr.readAsDataURL(b.slice(pos,pos+CH));})();})(" +
            JSONObject.quote(url) + "," + JSONObject.quote(name) + "," + JSONObject.quote(mime) + ")"

    fun install(web: WebView) = web.evaluateJavascript(HOOK_JS, null)
}
