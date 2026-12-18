package org.dzaycrazy.zfamily.next.data.media

import android.content.Context
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.dzaycrazy.zfamily.next.di.ServerUrl
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.repo.FileFetcher
import org.dzaycrazy.zfamily.next.domain.model.safeFileName
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Tải tệp đính kèm về cache để mở bằng app khác. Tải trước, mở sau: tệp lớn không chạy trên luồng giao diện. */
@Singleton
class FileDownloader @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val http: OkHttpClient,
    @ServerUrl base: String,
) : FileFetcher {
    private val urls = MediaUrls(base)
    private val dir get() = File(ctx.cacheDir, "dl").apply { mkdirs() }

    /** Trả Uri `content://` cấp quyền đọc tạm; dùng lại bản đã tải nếu còn đúng kích cỡ. */
    override suspend fun fetch(a: Attachment): String = withContext(Dispatchers.IO) {
        val target = File(dir, a.id.filter { it.isLetterOrDigit() }.take(40) + "_" + safeFileName(a.name))
        if (!(target.isFile && (a.size <= 0 || target.length() == a.size))) {
            val part = File(target.path + ".part")
            try {
                http.newCall(Request.Builder().url(urls.file(a.id)).build()).execute().use { r ->
                    if (!r.isSuccessful) throw HttpError(r.code, if (r.code == 403) "Tệp bị ẩn" else "Không tải được tệp (${r.code})")
                    val body = r.body ?: throw HttpError(502, "Phản hồi rỗng")
                    body.byteStream().use { src -> part.outputStream().use { dst -> src.copyTo(dst, 256 * 1024) } }
                }
                if (!part.renameTo(target)) throw IOException("Không ghi được tệp")
            } catch (e: IOException) {
                part.delete()
                throw NetworkError(e)
            } catch (e: Throwable) {
                part.delete(); throw e
            }
        }
        FileProvider.getUriForFile(ctx, ctx.packageName + ".files", target).toString()
    }
}
