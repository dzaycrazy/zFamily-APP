package org.dzaycrazy.zfamily.next.ui.chat

import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Một dòng trong khung chat. */
sealed interface ChatRow {
    val key: String

    data class Time(override val key: String, val label: String) : ChatRow

    /** [showName]: tin đầu của một cụm người khác gửi trong nhóm. [status]: "Đã gửi" hoặc "Đã xem", chỉ ở tin mới nhất của mình. */
    data class Message(val m: Msg, val showName: Boolean = false, val status: String? = null) : ChatRow {
        override val key get() = "m" + m.id
    }

    data class Pending(val p: PendingMsg) : ChatRow {
        override val key get() = "p" + p.clientId
    }
}

/** Xếp dòng giống web (chat-messages.js): dòng giờ giữa khung, gộp cụm tin, trạng thái đã xem. Thuần để test trên JVM. */
object ChatTimeline {
    private const val TIME_GAP_MS = 5 * 60_000L
    private const val GROUP_GAP_MS = 10 * 60_000L
    private val WEEKDAYS = listOf("Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật")

    /**
     * [messages] và [pending] xếp cũ đến mới như kho trả về; kết quả xếp mới đến cũ vì danh sách vẽ đảo chiều.
     * Đoạn chat AI không có dòng giờ, tên hay trạng thái.
     */
    fun rows(
        messages: List<Msg>,
        pending: List<PendingMsg>,
        me: String,
        conv: Conv?,
        seen: Map<String, Long>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ChatRow> {
        val ai = conv?.kind == "ai"
        val names = conv != null && !ai && (conv.kind == "group" || conv.members.size > 2)
        // Còn tin đang chờ gửi thì tin mới nhất của mình chính là nó, tin đã gửi trước đó không hiện trạng thái nữa
        val statusId = if (ai || pending.isNotEmpty()) null else messages.lastOrNull { it.from == me && !isEvent(it) }?.id
        val out = ArrayList<ChatRow>(messages.size + pending.size + 8)
        var previousTime: Long? = null
        var previous: Msg? = null

        fun timeLine(id: String, time: Long) {
            val before = previousTime
            if (!ai && (before == null || time - before > TIME_GAP_MS || !sameDay(before, time, zone))) {
                out.add(ChatRow.Time("t$id", timeLabel(time, now, zone)))
            }
            previousTime = time
        }

        for (m in messages) {
            timeLine(m.id, m.time)
            val showName = names && m.from != me && !sameGroup(previous, m, zone)
            out.add(ChatRow.Message(m, showName, if (m.id == statusId) status(m.time, me, conv?.members.orEmpty(), seen) else null))
            previous = m
        }
        for (p in pending) {
            timeLine(p.clientId, p.createdAt)
            out.add(ChatRow.Pending(p))
        }
        out.reverse()
        return out
    }

    /** Hôm nay "21:54", hôm qua "Hôm qua 21:54", trong tuần "Thứ Ba 21:54", cũ hơn "12/06/2026 21:54". */
    fun timeLabel(time: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = at(time, zone)
        val clock = two(t.hour) + ":" + two(t.minute)
        val days = ChronoUnit.DAYS.between(t.toLocalDate(), at(now, zone).toLocalDate())
        return when {
            days <= 0 -> clock
            days == 1L -> "Hôm qua $clock"
            days < 7 -> WEEKDAYS[t.dayOfWeek.value - 1] + " " + clock
            else -> two(t.dayOfMonth) + "/" + two(t.monthValue) + "/" + t.year + " " + clock
        }
    }

    /** Dòng hệ thống và cuộc gọi không tính là tin trong cụm. */
    fun isEvent(m: Msg): Boolean = m.extra is MsgExtra.SystemEvent || m.extra is MsgExtra.CallLog || m.extra is MsgExtra.GroupCall

    private fun sameGroup(a: Msg?, b: Msg, zone: ZoneId): Boolean =
        a != null && a.from == b.from && !isEvent(a) && !isEvent(b) && b.time - a.time <= GROUP_GAP_MS && sameDay(a.time, b.time, zone)

    /** "Đã xem" khi mọi người khác đều đã xem tới tin này. */
    private fun status(time: Long, me: String, members: List<String>, seen: Map<String, Long>): String {
        val others = members.filter { it != me }
        return if (others.isNotEmpty() && others.all { (seen[it] ?: 0L) >= time }) "Đã xem" else "Đã gửi"
    }

    private fun at(ms: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(zone)
    private fun sameDay(a: Long, b: Long, zone: ZoneId) = at(a, zone).toLocalDate() == at(b, zone).toLocalDate()
    private fun two(n: Int) = n.toString().padStart(2, '0')
}
