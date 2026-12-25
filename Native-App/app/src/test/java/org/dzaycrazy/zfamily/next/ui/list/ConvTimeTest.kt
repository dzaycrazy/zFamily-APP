package org.dzaycrazy.zfamily.next.ui.list

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ConvTimeTest {
    private val utc = ZoneId.of("UTC")
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, utc).toInstant().toEpochMilli()
    private val now = ms(2026, 12, 20, 10, 0)

    @Test fun todayShowsClock() {
        assertEquals("08:05", ConvTime.of(ms(2026, 12, 20, 8, 5), now, utc))
        assertEquals("00:00", ConvTime.of(ms(2026, 12, 20, 0, 0), now, utc))
        assertEquals("23:59", ConvTime.of(ms(2026, 12, 20, 23, 59), now, utc))
    }

    @Test fun earlierThisYearShowsDayAndMonth() {
        assertEquals("19/12", ConvTime.of(ms(2026, 12, 19, 23, 59), now, utc))
        assertEquals("03/01", ConvTime.of(ms(2026, 1, 3, 12, 0), now, utc))
    }

    @Test fun otherYearShowsFullDate() {
        assertEquals("31/12/2025", ConvTime.of(ms(2025, 12, 31, 23, 0), now, utc))
    }

    @Test fun missingTimeIsEmpty() {
        assertEquals("", ConvTime.of(0L, now, utc))
        assertEquals("", ConvTime.of(-5L, now, utc))
    }

    @Test fun dayBoundaryFollowsTheZone() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 20/12 16:00 UTC = 21/12 01:00 ở Tokyo; "bây giờ" 20/12 10:00 UTC = 19:00 Tokyo, nên khác ngày
        assertEquals("21/12", ConvTime.of(ms(2026, 12, 20, 16, 0), now, tokyo))
    }
}
