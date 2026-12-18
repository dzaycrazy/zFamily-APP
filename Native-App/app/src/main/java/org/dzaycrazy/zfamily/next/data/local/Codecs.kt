package org.dzaycrazy.zfamily.next.data.local

import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia

/**
 * Mã hoá danh sách đính kèm thành một chuỗi cho cột Room. Dùng ký tự điều khiển làm dấu ngăn (US giữa các trường, RS giữa các món)
 * nên không cần thư viện JSON; tên tệp có ký tự điều khiển thì đổi thành khoảng trắng. Đọc khoan dung: món hỏng bị bỏ, không ném.
 */
private const val FS = '\u001F'
private const val RS = '\u001E'
private fun clean(s: String) = s.replace(FS, ' ').replace(RS, ' ')

fun encodeAtts(list: List<Attachment>): String? =
    if (list.isEmpty()) null
    else list.joinToString(RS.toString()) { listOf(it.kind.wire, it.id, clean(it.name), it.size, clean(it.mime), it.durationSec).joinToString(FS.toString()) }

fun decodeAtts(s: String?): List<Attachment> {
    if (s.isNullOrEmpty()) return emptyList()
    return s.split(RS).mapNotNull { rec ->
        val f = rec.split(FS)
        val kind = AttKind.of(f.getOrNull(0)) ?: return@mapNotNull null
        val id = f.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        Attachment(kind, id, f.getOrElse(2) { "" }, f.getOrNull(3)?.toLongOrNull() ?: 0L, f.getOrElse(4) { "" }, f.getOrNull(5)?.toIntOrNull() ?: 0)
    }
}

fun encodeMedia(list: List<LocalMedia>): String? =
    if (list.isEmpty()) null
    else list.joinToString(RS.toString()) {
        listOf(it.kind.wire, clean(it.path), clean(it.name), clean(it.mime), it.size, it.durationSec, it.uploadKey, it.serverId.orEmpty()).joinToString(FS.toString())
    }

fun decodeMedia(s: String?): List<LocalMedia> {
    if (s.isNullOrEmpty()) return emptyList()
    return s.split(RS).mapNotNull { rec ->
        val f = rec.split(FS)
        val kind = AttKind.of(f.getOrNull(0)) ?: return@mapNotNull null
        val path = f.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val key = f.getOrNull(6)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        LocalMedia(kind, path, f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, f.getOrNull(4)?.toLongOrNull() ?: 0L, f.getOrNull(5)?.toIntOrNull() ?: 0, key, f.getOrNull(7)?.takeIf { it.isNotEmpty() })
    }
}
