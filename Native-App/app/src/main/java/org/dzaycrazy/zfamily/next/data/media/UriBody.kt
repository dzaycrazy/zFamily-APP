package org.dzaycrazy.zfamily.next.data.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.IOException

/** Nội dung gửi thẳng từ một content:// Uri, đọc theo luồng (không nạp cả tệp vào bộ nhớ). Mở lại luồng được khi OkHttp gửi lại. */
class UriBody(
    private val cr: ContentResolver,
    private val uri: Uri,
    private val mime: String?,
    private val size: Long,
) : RequestBody() {
    override fun contentType() = (mime ?: "application/octet-stream").toMediaTypeOrNull()
    override fun contentLength(): Long = size

    override fun writeTo(sink: BufferedSink) {
        val input = cr.openInputStream(uri) ?: throw IOException("Không mở được tệp")
        input.use { sink.writeAll(it.source()) }
    }

    companion object {
        /** Kích cỡ tệp theo bộ cung cấp nội dung; -1 nếu không biết. */
        fun sizeOf(cr: ContentResolver, uri: Uri): Long {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
                }
            }
            return runCatching { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        }
    }
}
