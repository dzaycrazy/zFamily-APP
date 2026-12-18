package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.PushEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dạng dữ liệu đúng như server gửi (tools/test-fcm.js kiểm phía server): mọi giá trị là chuỗi. */
class PushEventTest {
    private fun d(vararg kv: Pair<String, String>) = mapOf(*kv)

    @Test
    fun parsesMessage() {
        val e = PushEvent.parse(d("uid" to "bob", "k" to "msg", "cid" to "c1", "mid" to "m1", "from" to "alice", "title" to "Alice", "body" to "chào", "ts" to "1700000000000"))
        e as PushEvent.Message
        assertEquals("bob", e.uid); assertEquals("c1", e.cid); assertEquals("m1", e.mid); assertEquals("alice", e.from)
        assertEquals("Alice", e.title); assertEquals("chào", e.body); assertEquals(1700000000000L, e.time)
        assertFalse(e.group); assertFalse(e.missed)
    }

    @Test
    fun parsesGroupAndMissedFlags() {
        val e = PushEvent.parse(d("uid" to "bob", "k" to "msg", "cid" to "g1", "mid" to "m2", "grp" to "1", "cn" to "Nhà mình", "title" to "Alice · Nhà mình", "miss" to "1")) as PushEvent.Message
        assertTrue(e.group); assertEquals("Nhà mình", e.groupName); assertTrue(e.missed)
    }

    @Test
    fun messageNeedsConversationAndId() {
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "msg", "mid" to "m1")))
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "msg", "cid" to "c1")))
    }

    @Test
    fun parsesCallAndEnd() {
        val c = PushEvent.parse(d("uid" to "bob", "k" to "call", "callId" to "x1", "cid" to "c1", "ck" to "video", "from" to "alice", "title" to "Alice")) as PushEvent.Call
        assertTrue(c.video); assertEquals("x1", c.callId); assertEquals("Alice", c.title)
        val v = PushEvent.parse(d("uid" to "bob", "k" to "call", "callId" to "x2", "cid" to "c1", "ck" to "voice")) as PushEvent.Call
        assertFalse(v.video)
        val end = PushEvent.parse(d("uid" to "bob", "k" to "call_end", "callId" to "x1", "reason" to "taken")) as PushEvent.CallEnd
        assertEquals("taken", end.reason)
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "call", "cid" to "c1")))
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "call", "callId" to "x1")))
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "call_end")))
    }

    @Test
    fun parsesNotes() {
        for (k in listOf("note", "notif", "react", "test")) {
            val n = PushEvent.parse(d("uid" to "bob", "k" to k, "title" to "Alice", "body" to "đã thả tim", "tag" to "zf-nf-1", "cid" to "c9")) as PushEvent.Note
            assertEquals("zf-nf-1", n.tag); assertEquals("c9", n.cid)
        }
        val n = PushEvent.parse(d("uid" to "bob", "k" to "test", "title" to "Thử", "body" to "ok")) as PushEvent.Note
        assertEquals("zf-test", n.tag); assertNull(n.cid)
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "note", "body" to "không có tiêu đề")))
    }

    @Test
    fun rejectsMissingRecipientAndUnknownKind() {
        assertNull(PushEvent.parse(d("k" to "msg", "cid" to "c", "mid" to "m")))
        assertNull(PushEvent.parse(d("uid" to "", "k" to "msg", "cid" to "c", "mid" to "m")))
        assertNull(PushEvent.parse(d("uid" to "bob", "k" to "tuong-lai")))
        assertNull(PushEvent.parse(d("uid" to "bob")))
        assertNull(PushEvent.parse(emptyMap()))
    }

    @Test
    fun clipsOversizedText() {
        val big = "x".repeat(5000)
        val e = PushEvent.parse(d("uid" to "bob", "k" to "msg", "cid" to "c", "mid" to "m", "title" to big, "body" to big)) as PushEvent.Message
        assertEquals(PushEvent.MAX_TITLE, e.title.length); assertEquals(PushEvent.MAX_BODY, e.body.length)
        assertEquals(0L, (PushEvent.parse(d("uid" to "bob", "k" to "msg", "cid" to "c", "mid" to "m", "ts" to "không phải số")) as PushEvent.Message).time)
    }
}
