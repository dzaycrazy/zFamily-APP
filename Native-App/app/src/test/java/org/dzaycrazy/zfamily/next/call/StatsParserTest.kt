package org.dzaycrazy.zfamily.next.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsParserTest {
    private val pair = mapOf<String, Any?>("type" to "candidate-pair", "state" to "succeeded", "nominated" to true, "currentRoundTripTime" to 0.045, "availableOutgoingBitrate" to 3_500_000.0)
    private val out = mapOf<String, Any?>("type" to "outbound-rtp", "kind" to "video", "qualityLimitationReason" to "none", "frameWidth" to 1280L, "frameHeight" to 720L, "framesPerSecond" to 29.6)
    private val remote = mapOf<String, Any?>("type" to "remote-inbound-rtp", "kind" to "video", "fractionLost" to 0.03)

    @Test
    fun readsSelectedPairOutboundAndLoss() {
        val s = StatsParser.parse(listOf(pair, out, remote))
        assertEquals(45, s.rttMs)
        assertEquals(3500, s.availOutKbps)
        assertEquals(30, s.lossPermille)
        assertFalse(s.cpuLimited)
        assertEquals(720, s.sentHeight)
        assertEquals(29, s.sentFps)
    }

    @Test
    fun cpuLimitationIsDetected() {
        assertTrue(StatsParser.parse(listOf(out + ("qualityLimitationReason" to "cpu"))).cpuLimited)
        assertFalse(StatsParser.parse(listOf(out + ("qualityLimitationReason" to "bandwidth"))).cpuLimited)
    }

    @Test
    fun ignoresUnselectedPairsAndAudio() {
        val other = pair + mapOf("nominated" to false, "currentRoundTripTime" to 9.0)
        val audioLoss = remote + ("kind" to "audio") + ("fractionLost" to 0.9)
        val s = StatsParser.parse(listOf(other, audioLoss))
        assertEquals(0, s.rttMs)
        assertEquals(0, s.lossPermille)
        assertEquals(0, s.availOutKbps) // 0 = chưa biết, lõi Rust giữ bậc hiện tại
    }

    @Test
    fun emptyReportIsAllZero() {
        assertEquals(LinkStats(), StatsParser.parse(emptyList()))
    }
}
