package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.PresenceText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PresenceTextTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val now = Calendar.getInstance(utc).apply { clear(); set(2026, Calendar.DECEMBER, 20, 12, 0) }.timeInMillis
    private val minute = 60_000L
    private val day = 86_400_000L

    private fun offline(ago: Long) = PresenceText.label(Presence("offline", now - ago), now, utc)

    @Test
    fun liveStatuses() {
        assertEquals("Trực tuyến", PresenceText.label(Presence("online"), now, utc))
        assertEquals("Bận", PresenceText.label(Presence("busy"), now, utc))
        assertEquals("Không làm phiền", PresenceText.label(Presence("dnd"), now, utc))
    }

    @Test
    fun hiddenOrUnknownIsPlainOffline() {
        assertEquals("Ngoại tuyến", PresenceText.label(null, now, utc))
        assertEquals("Ngoại tuyến", PresenceText.label(Presence("offline"), now, utc))
    }

    @Test
    fun lastSeenSteps() {
        assertEquals("Vừa truy cập", offline(30_000))
        assertEquals("Truy cập 5 phút trước", offline(5 * minute))
        assertEquals("Truy cập 3 giờ trước", offline(3 * 60 * minute))
        assertEquals("Truy cập hôm qua", offline(day + minute))
        assertEquals("Truy cập 4 ngày trước", offline(4 * day))
        assertEquals("Truy cập 2 tuần trước", offline(15 * day))
        assertEquals("Truy cập 1 tháng trước", offline(45 * day))
        assertEquals("Truy cập 21/9/2026", offline(90 * day))
    }
}
