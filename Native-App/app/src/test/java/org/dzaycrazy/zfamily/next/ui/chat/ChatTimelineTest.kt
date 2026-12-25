package org.dzaycrazy.zfamily.next.ui.chat

import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ChatTimelineTest {
    private val utc = ZoneId.of("UTC")
    private fun ms(d: Int, h: Int, mi: Int) = ZonedDateTime.of(2026, 12, d, h, mi, 0, 0, utc).toInstant().toEpochMilli()
    private val now = ms(20, 12, 0)

    private fun conv(kind: String, vararg members: String) =
        Conv("c", kind, "x", "", 0L, 0, false, members.toList())

    private fun msg(id: String, from: String, time: Long, extra: MsgExtra? = null) =
        Msg(id, "c", from, "a", time, false, extra = extra)

    private fun rows(c: Conv, list: List<Msg>, pending: List<PendingMsg> = emptyList(), seen: Map<String, Long> = emptyMap()) =
        ChatTimeline.rows(list, pending, "me", c, seen, now, utc)

    /** Đọc từ cũ đến mới cho dễ so: "t:giờ", "m:id", "p:id". */
    private fun shape(r: List<ChatRow>) = r.asReversed().map {
        when (it) {
            is ChatRow.Time -> "t:" + it.label
            is ChatRow.Message -> "m:" + it.m.id
            is ChatRow.Pending -> "p:" + it.p.clientId
        }
    }

    private fun message(r: List<ChatRow>, id: String) = r.filterIsInstance<ChatRow.Message>().single { it.m.id == id }

    @Test
    fun timeLineOnFirstAfterGapAndOnNewDay() {
        val list = listOf(
            msg("1", "lan", ms(19, 23, 58)),
            msg("2", "lan", ms(20, 0, 1)),
            msg("3", "lan", ms(20, 0, 6)),
            msg("4", "lan", ms(20, 0, 12)),
        )
        assertEquals(
            listOf("t:Hôm qua 23:58", "m:1", "t:00:01", "m:2", "m:3", "t:00:12", "m:4"),
            shape(rows(conv("dm", "me", "lan"), list)),
        )
    }

    @Test
    fun aiChatHasNoTimeLineNameOrStatus() {
        val r = rows(conv("ai", "me"), listOf(msg("1", "me", ms(20, 9, 0)), msg("2", "AI", ms(20, 9, 1))))
        assertEquals(listOf("m:1", "m:2"), shape(r))
        assertNull(message(r, "1").status)
        assertEquals(false, message(r, "2").showName)
    }

    @Test
    fun groupShowsNameOnlyOnFirstOfACluster() {
        val list = listOf(
            msg("1", "lan", ms(20, 9, 0)),
            msg("2", "lan", ms(20, 9, 1)),
            msg("3", "me", ms(20, 9, 2)),
            msg("4", "lan", ms(20, 9, 3)),
            msg("5", "lan", ms(20, 9, 14)),
            msg("6", "lan", ms(20, 9, 15), MsgExtra.CallLog(false, "missed")),
            msg("7", "lan", ms(20, 9, 16)),
        )
        val r = rows(conv("group", "me", "lan", "khoa"), list)
        val named = r.filterIsInstance<ChatRow.Message>().filter { it.showName }.map { it.m.id }.sorted()
        assertEquals(listOf("1", "4", "5", "6", "7"), named)
    }

    @Test
    fun directChatShowsNoName() {
        val r = rows(conv("dm", "me", "lan"), listOf(msg("1", "lan", ms(20, 9, 0))))
        assertEquals(false, message(r, "1").showName)
    }

    @Test
    fun statusOnlyOnMyLatestMessageAndSeenWhenEveryoneRead() {
        val c = conv("group", "me", "lan", "khoa")
        val list = listOf(
            msg("1", "me", ms(20, 9, 0)),
            msg("2", "me", ms(20, 9, 1)),
            msg("3", "lan", ms(20, 9, 2)),
            msg("4", "me", ms(20, 9, 3), MsgExtra.SystemEvent("rename", name = "Nhà")),
        )
        val partly = rows(c, list, seen = mapOf("lan" to ms(20, 9, 5)))
        assertNull(message(partly, "1").status)
        assertEquals("Đã gửi", message(partly, "2").status)
        val all = rows(c, list, seen = mapOf("lan" to ms(20, 9, 5), "khoa" to ms(20, 9, 1)))
        assertEquals("Đã xem", message(all, "2").status)
    }

    @Test
    fun pendingIsNewestAndTakesOverTheStatus() {
        val p = PendingMsg("q", "c", "đang gửi", ms(20, 9, 1), false, null)
        val r = rows(conv("dm", "me", "lan"), listOf(msg("1", "me", ms(20, 9, 0))), listOf(p))
        assertEquals(listOf("t:09:00", "m:1", "p:q"), shape(r))
        assertNull(message(r, "1").status)
    }

    @Test
    fun timeLabelByAge() {
        assertEquals("09:05", ChatTimeline.timeLabel(ms(20, 9, 5), now, utc))
        assertEquals("Hôm qua 21:54", ChatTimeline.timeLabel(ms(19, 21, 54), now, utc))
        // 15/12/2026 là Thứ Ba
        assertEquals("Thứ Ba 08:00", ChatTimeline.timeLabel(ms(15, 8, 0), now, utc))
        assertEquals("13/12/2026 08:00", ChatTimeline.timeLabel(ms(13, 8, 0), now, utc))
    }
}
