package org.dzaycrazy.zfamily.next.auth

import org.dzaycrazy.zfamily.next.data.auth.RefreshResult
import org.dzaycrazy.zfamily.next.data.auth.Retry
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.data.auth.TokenStorage
import org.dzaycrazy.zfamily.next.data.auth.Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class TokenManagerTest {
    private class Mem(var t: Tokens? = null) : TokenStorage {
        var saves = 0; var clears = 0
        override fun load() = t
        override fun save(t: Tokens) { this.t = t; saves++ }
        override fun clear() { t = null; clears++ }
    }

    private val now = 1_000_000L
    private fun tok(a: String = "A1", ae: Long = now + 900_000, r: String = "R1", re: Long = now + 7 * 86_400_000) = Tokens(a, ae, r, re, false)

    @Test
    fun freshAccessIsReturnedWithoutRefresh() {
        val calls = AtomicInteger()
        val m = TokenManager(Mem(tok()), { now }, { calls.incrementAndGet(); RefreshResult.Unavailable })
        assertEquals("A1", m.accessToken())
        assertEquals(0, calls.get())
        assertTrue(m.hasSession())
    }

    @Test
    fun nearExpiryRefreshesAndPersistsTheRotatedPair() {
        val st = Mem(tok(ae = now + 10_000))
        val fresh = tok("A2", now + 900_000, "R2")
        var used: String? = null
        val m = TokenManager(st, { now }, { used = it; RefreshResult.Ok(fresh) })
        assertEquals("A2", m.accessToken())
        assertEquals("R1", used)
        assertEquals("R2", st.t!!.refresh)
        assertEquals(1, st.saves)
    }

    @Test
    fun rejectedClearsEverythingAndNotifiesOnce() {
        val st = Mem(tok(ae = now - 1))
        var rejected = 0
        val m = TokenManager(st, { now }, { RefreshResult.Rejected }, { rejected++ })
        assertNull(m.accessToken())
        assertNull(m.accessToken())
        assertNull(st.t)
        assertFalse(m.hasSession())
        assertEquals(1, rejected)
    }

    @Test
    fun temporaryFailureKeepsTokensAndNeverLogsOut() {
        val st = Mem(tok(ae = now - 1))
        var rejected = 0
        val m = TokenManager(st, { now }, { RefreshResult.Unavailable }, { rejected++ })
        assertEquals("A1", m.accessToken())   // gửi thử bằng access cũ
        assertTrue(m.hasSession())
        assertEquals(0, rejected)
        assertEquals(0, st.clears)
        assertEquals(Retry.Unavailable, m.refreshAfter401("A1"))
        assertTrue(m.hasSession())
    }

    @Test
    fun expiredRefreshIsRejectedWithoutCallingTheServer() {
        val calls = AtomicInteger()
        val st = Mem(tok(ae = now - 1, re = now - 1))
        val m = TokenManager(st, { now }, { calls.incrementAndGet(); RefreshResult.Unavailable })
        assertFalse(m.hasSession())
        assertNull(m.accessToken())
        assertEquals(0, calls.get())
        assertNull(st.t)
    }

    @Test
    fun after401UsesTheNewerAccessAnotherThreadAlreadyGot() {
        val calls = AtomicInteger()
        val st = Mem(tok("A2"))
        val m = TokenManager(st, { now }, { calls.incrementAndGet(); RefreshResult.Unavailable })
        assertEquals(Retry.With("A2"), m.refreshAfter401("A1"))
        assertEquals(0, calls.get())
    }

    @Test
    fun after401RefreshesWhenFailedTokenIsStillCurrent() {
        val st = Mem(tok())
        val m = TokenManager(st, { now }, { RefreshResult.Ok(tok("A9", now + 900_000, "R9")) })
        assertEquals(Retry.With("A9"), m.refreshAfter401("A1"))
        val m2 = TokenManager(Mem(tok()), { now }, { RefreshResult.Rejected })
        assertEquals(Retry.GiveUp, m2.refreshAfter401("A1"))
        assertEquals(Retry.GiveUp, TokenManager(Mem(null), { now }, { RefreshResult.Unavailable }).refreshAfter401("A1"))
    }

    @Test
    fun manyThreadsHittingAnExpiredAccessRefreshExactlyOnce() {
        val calls = AtomicInteger()
        val st = Mem(tok(ae = now - 1))
        val m = TokenManager(st, { now }, { calls.incrementAndGet(); Thread.sleep(50); RefreshResult.Ok(tok("A2", now + 900_000, "R2")) })
        val start = CountDownLatch(1)
        val seen = java.util.Collections.synchronizedList(mutableListOf<String?>())
        val ts = (1..8).map { Thread { start.await(); seen.add(m.accessToken()) }.also { it.start() } }
        start.countDown(); ts.forEach { it.join() }
        assertEquals(1, calls.get())
        assertEquals(8, seen.size)
        assertTrue(seen.all { it == "A2" })
    }

    @Test
    fun saveAndClearUpdateTheSnapshot() {
        val st = Mem(null)
        val m = TokenManager(st, { now }, { RefreshResult.Unavailable })
        assertFalse(m.hasSession())
        m.save(tok())
        assertTrue(m.hasSession())
        assertEquals("A1", m.snapshot()!!.access)
        m.clear()
        assertFalse(m.hasSession())
        assertEquals(1, st.clears)
    }
}
