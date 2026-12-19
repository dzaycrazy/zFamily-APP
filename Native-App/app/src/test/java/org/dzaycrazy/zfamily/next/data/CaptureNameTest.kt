package org.dzaycrazy.zfamily.next.data

import org.dzaycrazy.zfamily.next.data.media.CaptureName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class CaptureNameTest {
    // 2026-12-18T09:30:15.123Z
    private val t = 1_797_586_215_123L

    @Test fun photoNameUsesJpgAndPrefix() {
        assertEquals("IMG_20261218_093015_123.jpg", CaptureName.of(false, t, ZoneOffset.UTC))
    }

    @Test fun videoNameUsesMp4AndPrefix() {
        assertEquals("VID_20261218_093015_123.mp4", CaptureName.of(true, t, ZoneOffset.UTC))
    }

    @Test fun zoneShiftsClock() {
        assertEquals("IMG_20261218_163015_123.jpg", CaptureName.of(false, t, ZoneOffset.ofHours(7)))
    }

    @Test fun sameSecondDifferentMillisDoNotCollide() {
        assertTrue(CaptureName.of(false, t, ZoneOffset.UTC) != CaptureName.of(false, t + 1, ZoneOffset.UTC))
    }

    @Test fun nameIsSafeForFileSystem() {
        val n = CaptureName.of(true, t, ZoneOffset.UTC)
        assertTrue(n.all { it.isLetterOrDigit() || it == '_' || it == '.' })
    }

    @Test fun staleOnlyAfterMaxAge() {
        val now = 10_000_000_000L
        assertFalse(CaptureName.isStale(now - CaptureName.STALE_MS, now))
        assertTrue(CaptureName.isStale(now - CaptureName.STALE_MS - 1, now))
        assertFalse(CaptureName.isStale(now, now))
    }
}
