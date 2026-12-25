package org.dzaycrazy.zfamily.next.ui.list

import java.time.Instant
import java.time.ZoneId

/** Giờ ở bên phải mỗi dòng danh sách chat: hôm nay "HH:mm", cùng năm "dd/MM", năm khác "dd/MM/yyyy". Thuần, để test trên JVM. */
object ConvTime {
    fun of(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (ms <= 0L) return ""
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val n = Instant.ofEpochMilli(now).atZone(zone)
        val dd = t.dayOfMonth.toString().padStart(2, '0')
        val mm = t.monthValue.toString().padStart(2, '0')
        return when {
            t.toLocalDate() == n.toLocalDate() -> t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
            t.year == n.year -> "$dd/$mm"
            else -> "$dd/$mm/${t.year}"
        }
    }
}
