package org.dzaycrazy.zfamily.next.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentKeysTest {
    private var now = 1_000L
    private fun keys(ttl: Long = 100, cap: Int = 200) = RecentKeys(ttl, cap) { now }

    @Test
    fun markIsTrueOnlyTheFirstTime() {
        val k = keys()
        assertTrue(k.mark("a")); assertFalse(k.mark("a")); assertTrue(k.mark("b"))
        assertTrue(k.has("a")); assertFalse(k.has("zzz"))
    }

    @Test
    fun forgetsAfterTtl() {
        val k = keys(ttl = 100)
        assertTrue(k.mark("a"))
        now += 99; assertFalse(k.mark("a")); assertTrue(k.has("a"))
        now += 1; assertFalse(k.has("a")); assertTrue(k.mark("a"))
    }

    @Test
    fun dropsOldestBeyondCapacity() {
        val k = keys(ttl = 1_000_000, cap = 3)
        for (i in 1..4) { assertTrue(k.mark("k$i")); now += 1 }
        assertTrue("khoá cũ nhất bị đẩy ra", k.mark("k1"))
        assertFalse(k.mark("k4"))
    }

    @Test
    fun expiryDoesNotEatFreshEntries() {
        val k = keys(ttl = 100)
        k.mark("old"); now += 60; k.mark("mid"); now += 60 // old hết hạn, mid còn
        assertTrue(k.mark("new"))
        assertFalse(k.mark("mid")); assertTrue(k.mark("old"))
    }
}
