package org.dzaycrazy.zfamily.next.data.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.MAX_MEDIA_BYTES
import org.dzaycrazy.zfamily.next.domain.model.classifyMime
import org.dzaycrazy.zfamily.next.domain.model.newUploadKey
import org.dzaycrazy.zfamily.next.domain.model.safeFileName
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Kết quả chép một loạt Uri: các món đã chép được + lỗi đầu tiên (nếu có). Món lỗi bị bỏ, các món trước đó vẫn giữ. */
class StageResult(val items: List<LocalMedia>, val error: String?)

/**
 * Bộ nhớ riêng của app cho tệp chờ gửi:
 *  - `files/outbox/draft-<đoạn>/`: bản nháp trong ô soạn (chép ngay lúc chọn, sống sót khi app bị giết);
 *  - `files/outbox/<clientId>/`: tin đã vào hàng đợi (bản nháp được ĐỔI TÊN sang đây khi bấm Gửi, không chép lại).
 * Xoá khi gửi xong hoặc bỏ tin. Thư mục mồ côi (app chết giữa chừng) được dọn lúc mở app, chỉ khi đã cũ hơn [GRACE_MS]
 * để không xoá nhầm thứ đang chép dở.
 */
@Singleton
class MediaStaging @Inject constructor(@ApplicationContext private val ctx: Context) {
    companion object { const val GRACE_MS = 6L * 60 * 60 * 1000; const val SPACE_MARGIN = 64L * 1024 * 1024 }
    private val root get() = File(ctx.filesDir, "outbox")

    fun draftDirName(cid: String) = "draft-" + cid.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(60).ifEmpty { "x" }
    fun draftDir(cid: String) = File(root, draftDirName(cid))

    /** Chép [uris] vào thư mục bản nháp của [cid]. Chạy trên IO; từng món độc lập. */
    suspend fun stageDraft(cid: String, uris: List<String>): StageResult = withContext(Dispatchers.IO) {
        val dir = draftDir(cid).apply { mkdirs() }
        val done = ArrayList<LocalMedia>()
        var error: String? = null
        for (s in uris) {
            try { done.add(copyOne(dir, Uri.parse(s))) } catch (e: HttpError) { error = error ?: e.message } catch (e: java.io.IOException) { error = error ?: "Không đọc được tệp đã chọn" }
        }
        StageResult(done, error)
    }

    private fun copyOne(dir: File, uri: Uri): LocalMedia {
        val cr = ctx.contentResolver
        var name = ""; var declared = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0).orEmpty()
                    if (!c.isNull(1)) declared = c.getLong(1)
                }
            }
        }
        if (name.isEmpty()) name = uri.lastPathSegment.orEmpty()
        if (declared > MAX_MEDIA_BYTES) throw HttpError(413, "\"" + name + "\" lớn hơn 1 GB")
        if (declared > 0 && StatFs(ctx.filesDir.path).availableBytes < declared + SPACE_MARGIN) throw HttpError(507, "Không đủ dung lượng trống để chép \"" + name + "\"")
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = (cr.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream").substringBefore(';').lowercase()
        val out = File(dir, newUploadKey().take(8) + "_" + safeFileName(name))
        try {
            val input = cr.openInputStream(uri) ?: throw HttpError(422, "Không đọc được \"" + name + "\"")
            input.use { src -> out.outputStream().use { dst -> src.copyTo(dst, 256 * 1024) } }
            if (out.length() <= 0) throw HttpError(422, "\"" + name + "\" rỗng")
            if (out.length() > MAX_MEDIA_BYTES) throw HttpError(413, "\"" + name + "\" lớn hơn 1 GB")
        } catch (t: Throwable) {
            out.delete() // đừng để lại nửa tệp
            throw t
        }
        val kind = classifyMime(mime)
        return LocalMedia(kind, out.absolutePath, name.ifEmpty { out.name }, mime, out.length(), if (kind == AttKind.Video) videoSeconds(out) else 0, newUploadKey())
    }

    private fun videoSeconds(f: File): Int = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000L).toInt()
        } finally { r.release() }
    }.getOrDefault(0)

    /** Đổi tên các tệp của bản nháp sang thư mục của tin [clientId]; trả danh sách với đường dẫn mới. */
    suspend fun moveToOutbox(items: List<LocalMedia>, clientId: String): List<LocalMedia> = withContext(Dispatchers.IO) {
        val dir = File(root, clientId).apply { mkdirs() }
        items.map { m ->
            val src = File(m.path); val dst = File(dir, src.name)
            if (!src.renameTo(dst)) { src.copyTo(dst, overwrite = true); src.delete() }
            m.copy(path = dst.absolutePath)
        }
    }

    /** Thư mục + tệp cho một tin thoại đang ghi; tên thư mục chính là clientId của tin sẽ gửi. */
    fun newVoiceFile(): File {
        val dir = File(root, "v" + newUploadKey().take(20)).apply { mkdirs() }
        return File(dir, "thoai.m4a")
    }

    fun delete(clientId: String) { File(root, clientId).deleteRecursively() }
    fun deleteFile(path: String) { File(path).delete() }

    /** Dọn thư mục không còn ai dùng: không phải tin trong hàng đợi, không phải bản nháp đang giữ, và đã cũ. */
    fun sweep(keep: Set<String>, graceMs: Long = GRACE_MS) {
        val now = System.currentTimeMillis()
        root.listFiles()?.forEach { if (it.isDirectory && it.name !in keep && now - it.lastModified() > graceMs) it.deleteRecursively() }
    }
}
