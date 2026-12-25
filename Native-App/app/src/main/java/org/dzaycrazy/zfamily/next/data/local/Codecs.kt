package org.dzaycrazy.zfamily.next.data.local

import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra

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

/** v1.0.0.92: phần riêng của tin (một món, cùng dấu ngăn với đính kèm); trường đầu là nhãn loại. */
fun encodeExtra(e: MsgExtra?): String? {
    if (e == null) return null
    val f: List<Any> = when (e) {
        is MsgExtra.SystemEvent -> listOf("sys", clean(e.kind), clean(e.name), clean(e.targets.joinToString(",")), e.seconds, e.auto)
        is MsgExtra.CallLog -> listOf("call", e.video, clean(e.status), e.durationSec)
        is MsgExtra.GroupCall -> listOf("gcall", e.video, e.ended)
        is MsgExtra.Sticker -> listOf("stk", clean(e.pack), clean(e.id))
        is MsgExtra.Card -> listOf("card", clean(e.title), clean(e.text))
        is MsgExtra.Contact -> listOf("contact", clean(e.user))
        is MsgExtra.Location -> listOf("loc", e.lat, e.lon, e.live, e.ended, e.expiresAt)
        is MsgExtra.Official -> listOf("official", e.update, clean(e.title))
    }
    return f.joinToString(FS.toString())
}

fun decodeExtra(s: String?): MsgExtra? {
    if (s.isNullOrEmpty()) return null
    val f = s.split(FS)
    fun str(i: Int) = f.getOrElse(i) { "" }
    fun flag(i: Int) = str(i) == "true"
    return when (str(0)) {
        "sys" -> MsgExtra.SystemEvent(str(1), str(2), str(3).split(',').filter { it.isNotEmpty() }, str(4).toLongOrNull() ?: 0L, flag(5))
        "call" -> MsgExtra.CallLog(flag(1), str(2), str(3).toIntOrNull() ?: 0)
        "gcall" -> MsgExtra.GroupCall(flag(1), flag(2))
        "stk" -> MsgExtra.Sticker(str(1), str(2))
        "card" -> MsgExtra.Card(str(1), str(2))
        "contact" -> MsgExtra.Contact(str(1))
        "loc" -> {
            val lat = str(1).toDoubleOrNull()
            val lon = str(2).toDoubleOrNull()
            if (lat == null || lon == null) null else MsgExtra.Location(lat, lon, flag(3), flag(4), str(5).toLongOrNull() ?: 0L)
        }
        "official" -> MsgExtra.Official(flag(1), str(2))
        else -> null
    }
}
