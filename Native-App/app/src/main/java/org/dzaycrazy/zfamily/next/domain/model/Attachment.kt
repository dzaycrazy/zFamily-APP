package org.dzaycrazy.zfamily.next.domain.model

enum class AttKind(val wire: String) {
    Image("img"), Video("video"), File("file"), Voice("voice");
    companion object { fun of(wire: String?) = entries.firstOrNull { it.wire == wire } }
}

/** Đính kèm của một tin đã lên server. `id` dùng ghép đường dẫn xem/tải (xem [MediaUrls]). */
data class Attachment(
    val kind: AttKind,
    val id: String,
    val name: String = "",
    val size: Long = 0,
    val mime: String = "",
    val durationSec: Int = 0,
) {
    val isGif get() = kind == AttKind.Image && mime.substringBefore(';').trim().equals("image/gif", ignoreCase = true)
}

/** Tệp trên máy đang chờ gửi (nằm trong hàng đợi bền). `uploadKey` cố định để upload chia khối nối lại được sau khi rớt mạng. */
data class LocalMedia(
    val kind: AttKind,
    val path: String,
    val name: String,
    val mime: String,
    val size: Long,
    val durationSec: Int,
    val uploadKey: String,
    /** Có khi đã upload xong lên server (id dùng để gửi tin). */
    val serverId: String? = null,
)

/** Nhãn ngắn cho danh sách đoạn chat và thông báo. */
fun List<Attachment>.label(): String? {
    if (isEmpty()) return null
    val one = singleOrNull()
    if (one != null) return when (one.kind) {
        AttKind.Image -> "Ảnh"; AttKind.Video -> "Video"; AttKind.Voice -> "Thoại"; AttKind.File -> "Tệp"
    }
    val kinds = map { it.kind }.toSet()
    if (kinds == setOf(AttKind.Image)) return "$size ảnh"
    if (kinds == setOf(AttKind.Video)) return "$size video"
    return "$size tệp đính kèm"
}

/** Giới hạn phía server: 1 GB mỗi tệp, 10 món mỗi tin. */
const val MAX_MEDIA_BYTES = 1024L * 1024 * 1024
const val MAX_MEDIA_PER_MSG = 10

private val IMG_MIME = Regex("^image/(png|jpe?g|gif|webp|bmp|avif|heic|heif|heic-sequence|heif-sequence|tiff?|x-tiff|x-icon|svg\\+xml)$", RegexOption.IGNORE_CASE)
private val VIDEO_MIME = Regex("^video/(mp4|webm|ogg|quicktime|x-matroska|3gpp2?|x-msvideo|mpeg|x-m4v|mp2t|x-flv)$", RegexOption.IGNORE_CASE)

/** Chọn loại đính kèm theo mime sao cho server chấp nhận (bản sao IMG_MIME_RE / VIDEO_MIME_RE phía server); lạ thì gửi như tệp. */
fun classifyMime(mime: String): AttKind {
    val m = mime.substringBefore(';').trim()
    return when {
        IMG_MIME.matches(m) -> AttKind.Image
        VIDEO_MIME.matches(m) -> AttKind.Video
        else -> AttKind.File
    }
}

/** Tên tệp an toàn để lưu trong thư mục outbox. */
fun safeFileName(name: String): String {
    val n = name.substringAfterLast('/').substringAfterLast('\\').filter { it.isLetterOrDigit() || it in " ._-" }.trim().trimStart('.')
    return n.take(80).ifEmpty { "tep" }
}

fun formatSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024L * 1024 -> "%.0f KB".format(b / 1024.0)
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
    else -> "%.2f GB".format(b / 1073741824.0)
}

/** 32 ký tự hex: khoá lượt upload (server nhận 16–32 hex). */
fun newUploadKey(): String = java.util.UUID.randomUUID().toString().replace("-", "")
