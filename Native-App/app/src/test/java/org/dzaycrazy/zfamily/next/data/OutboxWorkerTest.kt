package org.dzaycrazy.zfamily.next.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.dzaycrazy.zfamily.next.data.local.OutboxDao
import org.dzaycrazy.zfamily.next.data.local.OutboxEntity
import org.dzaycrazy.zfamily.next.data.remote.SendOk
import org.dzaycrazy.zfamily.next.data.repo.Backoff
import org.dzaycrazy.zfamily.next.data.repo.Clock
import org.dzaycrazy.zfamily.next.data.repo.OutboxWorker
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.data.local.decodeMedia
import org.dzaycrazy.zfamily.next.data.local.encodeMedia
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class FakeOutbox : OutboxDao {
    val rows = LinkedHashMap<String, OutboxEntity>()
    override suspend fun put(e: OutboxEntity) { rows[e.clientId] = e }
    override fun observe(cid: String): Flow<List<OutboxEntity>> = flowOf(rows.values.filter { it.conversationId == cid })
    override suspend fun active() = rows.values.filter { !it.failed }.sortedWith(compareBy({ it.createdAt }, { it.clientId }))
    override suspend fun get(id: String) = rows[id]
    override suspend fun ids() = rows.keys.toList()
    override suspend fun delete(id: String) { rows.remove(id) }
}

class OutboxWorkerTest {
    private val dao = FakeOutbox()
    private var now = 1_000L
    private val clock = Clock { now }
    private val backoff = Backoff { a -> 1_000L * (a + 1) }
    private val sentLog = ArrayList<String>()
    private val stored = ArrayList<Msg>()

    private fun add(id: String, cid: String, t: Long) = dao.rows.put(id, OutboxEntity(id, cid, "tin $id", t))
    private fun msg(id: String) = Msg(id, "c", "me", "", 0, false)

    private fun worker(send: suspend (String, String, String) -> SendOk) = OutboxWorker(dao, { e -> send(e.conversationId, e.text, e.clientId) }, backoff, clock)

    private fun withMedia(id: String, serverId: String? = null) = OutboxEntity(
        id, "c1", "", 1,
        media = encodeMedia(listOf(LocalMedia(AttKind.Image, "/x/$id.jpg", "$id.jpg", "image/jpeg", 10, 0, "key-$id", serverId))),
    ).also { dao.rows[id] = it }

    @Test
    fun sendsInOrderAndClearsQueue() = runTest {
        add("b", "c1", 2); add("a", "c1", 1)
        val w = worker { _, _, id -> sentLog.add(id); SendOk(listOf(msg("srv-$id")), false) }
        assertNull(w.drain { stored.addAll(it) })
        assertEquals(listOf("a", "b"), sentLog)
        assertTrue(dao.rows.isEmpty())
        assertEquals(listOf("srv-a", "srv-b"), stored.map { it.id })
    }

    @Test
    fun networkErrorStopsWholeRunAndSchedulesRetry() = runTest {
        add("a", "c1", 1); add("b", "c2", 2)
        val w = worker { _, _, id -> sentLog.add(id); throw NetworkError(IOException("off")) }
        val wake = w.drain { }
        assertEquals(listOf("a"), sentLog)                 // không thử tiếp đoạn khác khi mất mạng
        assertEquals(2_000L, wake)                         // now 1000 + backoff(0) 1000
        assertEquals(1, dao.rows["a"]!!.attempts)
        assertEquals(2_000L, dao.rows["a"]!!.nextTry)
        assertTrue("b" in dao.rows && !dao.rows["b"]!!.failed)
    }

    @Test
    fun itemWaitingForBackoffBlocksLaterItemsOfSameChatOnly() = runTest {
        dao.rows["a"] = OutboxEntity("a", "c1", "x", 1, nextTry = 5_000)
        add("b", "c1", 2); add("c", "c2", 3)
        val w = worker { _, _, id -> sentLog.add(id); SendOk(emptyList(), false) }
        val wake = w.drain { }
        assertEquals(listOf("c"), sentLog)                 // b chờ a để giữ thứ tự; c ở đoạn khác nên đi
        assertEquals(5_000L, wake)
    }

    @Test
    fun permanentErrorMarksFailedAndDoesNotBlockNext() = runTest {
        add("a", "c1", 1); add("b", "c1", 2)
        val w = worker { _, _, id ->
            sentLog.add(id)
            if (id == "a") throw HttpError(403, "Bị chặn") else SendOk(emptyList(), false)
        }
        assertNull(w.drain { })
        assertEquals(listOf("a", "b"), sentLog)
        assertTrue(dao.rows["a"]!!.failed)
        assertEquals("Bị chặn", dao.rows["a"]!!.error)
        assertTrue("b" !in dao.rows)
        // lượt sau không gửi lại tin đã lỗi vĩnh viễn
        sentLog.clear(); w.drain { }
        assertTrue(sentLog.isEmpty())
    }

    @Test
    fun serverErrorIsTransient() = runTest {
        add("a", "c1", 1)
        val w = worker { _, _, _ -> throw HttpError(503, "bận") }
        assertEquals(2_000L, w.drain { })
        assertTrue(!dao.rows["a"]!!.failed)
    }

    @Test
    fun unauthorizedBubblesUpAndKeepsMessage() = runTest {
        add("a", "c1", 1)
        val w = worker { _, _, _ -> throw HttpError(401, "hết phiên") }
        try { w.drain { }; throw AssertionError("phải ném") } catch (e: HttpError) { assertEquals(401, e.code) }
        assertTrue(dao.rows["a"] != null && !dao.rows["a"]!!.failed)
    }

    @Test
    fun mediaIsPreparedThenSentThenCleaned() = runTest {
        withMedia("a")
        val log = ArrayList<String>()
        val w = OutboxWorker(
            dao, { e -> log.add("send:" + decodeMedia(e.media)[0].serverId); SendOk(emptyList(), false) }, backoff, clock,
            prepare = { e -> log.add("prepare"); e.copy(media = encodeMedia(decodeMedia(e.media).map { it.copy(serverId = "S1") })) },
            cleanup = { log.add("cleanup:" + it.clientId) },
        )
        assertNull(w.drain { })
        assertEquals(listOf("prepare", "send:S1", "cleanup:a"), log)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun textOnlyMessageSkipsPrepare() = runTest {
        add("a", "c1", 1)
        var prepared = 0
        val w = OutboxWorker(dao, { SendOk(emptyList(), false) }, backoff, clock, prepare = { prepared++; it })
        w.drain { }
        assertEquals(0, prepared)
    }

    @Test
    fun networkErrorKeepsProgressSavedByPrepare() = runTest {
        withMedia("a")
        val w = OutboxWorker(
            dao, { throw NetworkError(IOException("off")) }, backoff, clock,
            prepare = { e ->
                val done = e.copy(media = encodeMedia(decodeMedia(e.media).map { it.copy(serverId = "S1") }))
                dao.put(done) // như ChatRepositoryImpl.uploadAll: lưu id ngay sau mỗi tệp
                done
            },
        )
        w.drain { }
        assertEquals("S1", decodeMedia(dao.rows["a"]!!.media)[0].serverId) // lần sau không tải lại
        assertEquals(1, dao.rows["a"]!!.attempts)
    }

    @Test
    fun expiredUploadIsResetOnceThenFailsForGood() = runTest {
        withMedia("a", serverId = "OLD")
        var n = 0
        val w = OutboxWorker(dao, { throw HttpError(400, "đã hết hạn") }, backoff, clock, newKey = { "new-" + (++n) })
        assertEquals(2_000L, w.drain { })
        val m = decodeMedia(dao.rows["a"]!!.media)[0]
        assertNull(m.serverId); assertEquals("new-1", m.uploadKey)
        assertEquals(OutboxWorker.RESET_NOTE, dao.rows["a"]!!.error)
        assertTrue(!dao.rows["a"]!!.failed)
        // tải lại xong mà vẫn 400 → lỗi vĩnh viễn, không lặp mãi
        dao.rows["a"] = dao.rows["a"]!!.copy(nextTry = 0, media = encodeMedia(listOf(m.copy(serverId = "NEW"))))
        now += 10_000
        w.drain { }
        assertTrue(dao.rows["a"]!!.failed)
        assertEquals(1, n)
    }

    @Test
    fun discardedWhileUploadingIsNotRecreated() = runTest {
        withMedia("a")
        val w = OutboxWorker(dao, { SendOk(emptyList(), false) }, backoff, clock, prepare = { dao.rows.remove("a"); throw HttpError(410, "bỏ") })
        w.drain { }
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun bigUploadInOneChatDoesNotBlockAnotherChat() = runTest {
        withMedia("a"); add("b", "c2", 2)
        val gate = CompletableDeferred<Unit>()
        val w = OutboxWorker(dao, { e -> sentLog.add(e.clientId); SendOk(emptyList(), false) }, backoff, clock,
            prepare = { e -> if (e.clientId == "a") gate.await(); e })
        val job = async { w.drain { } }
        repeat(5) { yield() }
        assertEquals(listOf("b"), sentLog)           // c2 đi trong lúc c1 còn đang upload
        gate.complete(Unit); job.await()
        assertEquals(listOf("b", "a"), sentLog)
    }

    @Test
    fun secondDrainSkipsBusyChatAndRunningDrainPicksUpNewMessage() = runTest {
        withMedia("a")
        val gate = CompletableDeferred<Unit>()
        val w = OutboxWorker(dao, { e -> sentLog.add(e.clientId); SendOk(emptyList(), false) }, backoff, clock,
            prepare = { e -> if (e.clientId == "a") gate.await(); e })
        val job = async { w.drain { } }
        repeat(5) { yield() }
        add("n", "c1", 5)                            // tin mới vào cùng đoạn khi đang upload
        assertNull(w.drain { })                      // lượt thứ hai không đụng vào đoạn đang bận, cũng không treo
        assertTrue(sentLog.isEmpty())
        gate.complete(Unit); job.await()
        assertEquals(listOf("a", "n"), sentLog)      // đúng thứ tự, không gửi trùng
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun networkErrorDuringUploadSchedulesRetry() = runTest {
        withMedia("a"); add("b", "c2", 2)
        val w = OutboxWorker(dao, { e -> sentLog.add(e.clientId); SendOk(emptyList(), false) }, backoff, clock,
            prepare = { throw NetworkError(IOException("off")) })
        val wake = w.drain { }
        assertEquals(2_000L, wake)
        assertEquals(1, dao.rows["a"]!!.attempts)
    }
}
