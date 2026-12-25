package org.dzaycrazy.zfamily.next.domain.model

import java.util.Calendar
import java.util.TimeZone

/** Trạng thái một người theo server (online, busy, dnd, offline). `seen` = lần cuối còn hoạt động, chỉ có khi offline và người đó cho xem. */
data class Presence(val status: String, val seen: Long = 0)

/** Chữ trạng thái giống web (Server/Presence/public/presence-core.js). */
object PresenceText {
    private const val MINUTE = 60_000L
    private const val DAY = 86_400_000L

    fun label(p: Presence?, now: Long, zone: TimeZone = TimeZone.getDefault()): String = when (p?.status) {
        "online" -> "Trực tuyến"
        "busy" -> "Bận"
        "dnd" -> "Không làm phiền"
        else -> if (p != null && p.seen > 0) lastSeen(p.seen, now, zone) else "Ngoại tuyến"
    }

    private fun lastSeen(seen: Long, now: Long, zone: TimeZone): String {
        val diff = (now - seen).coerceAtLeast(0)
        val min = diff / MINUTE
        val day = diff / DAY
        return when {
            min < 1 -> "Vừa truy cập"
            min < 60 -> "Truy cập $min phút trước"
            diff < DAY -> "Truy cập ${min / 60} giờ trước"
            day < 2 -> "Truy cập hôm qua"
            day < 7 -> "Truy cập $day ngày trước"
            day < 30 -> "Truy cập ${day / 7} tuần trước"
            day < 60 -> "Truy cập 1 tháng trước"
            else -> Calendar.getInstance(zone).run {
                timeInMillis = seen
                "Truy cập ${get(Calendar.DAY_OF_MONTH)}/${get(Calendar.MONTH) + 1}/${get(Calendar.YEAR)}"
            }
        }
    }
}
