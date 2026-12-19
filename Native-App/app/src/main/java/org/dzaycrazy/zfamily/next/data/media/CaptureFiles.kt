package org.dzaycrazy.zfamily.next.data.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Chỗ máy ảnh hệ thống ghi ảnh/video: `cache/cap/`, cấp qua FileProvider (xem res/xml/file_paths.xml).
 * Tệp ở đây chỉ sống tới khi được chép vào bản nháp ([MediaStaging]); sau đó xoá ngay.
 */
object CaptureFiles {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "cap").apply { mkdirs() }

    fun create(ctx: Context, video: Boolean): File {
        purge(ctx)
        val f = File(dir(ctx), CaptureName.of(video, System.currentTimeMillis()))
        f.createNewFile()
        return f
    }

    fun uri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    /** Xoá tệp bị bỏ quên. Gọi mỗi lần tạo tệp mới nên không cần chạy nền riêng. */
    fun purge(ctx: Context) {
        val now = System.currentTimeMillis()
        dir(ctx).listFiles()?.forEach { if (it.isFile && CaptureName.isStale(it.lastModified(), now)) it.delete() }
    }
}
