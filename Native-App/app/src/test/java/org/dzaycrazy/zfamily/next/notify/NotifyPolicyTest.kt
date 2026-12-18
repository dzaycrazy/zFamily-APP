package org.dzaycrazy.zfamily.next.notify

import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifyPolicyTest {
    private fun msg(from: String = "an", cid: String = "c1", text: String = "chào", deleted: Boolean = false, att: AttKind? = null) =
        Msg(id = "m1", conversationId = cid, from = from, text = text, time = 1L, deleted = deleted, atts = if (att == null) emptyList() else listOf(Attachment(att, "x")))

    @Test
    fun notifiesForOthersWhenAppInBackground() {
        assertTrue(NotifyPolicy.shouldNotify(msg(), "me", appForeground = false, openChat = null))
    }

    @Test
    fun skipsOwnDeletedAndAnonymous() {
        assertFalse(NotifyPolicy.shouldNotify(msg(from = "me"), "me", false, null))
        assertFalse(NotifyPolicy.shouldNotify(msg(deleted = true), "me", false, null))
        assertFalse(NotifyPolicy.shouldNotify(msg(from = ""), "me", false, null))
    }

    @Test
    fun skipsOnlyWhenWatchingThatChat() {
        assertFalse(NotifyPolicy.shouldNotify(msg(cid = "c1"), "me", appForeground = true, openChat = "c1"))
        // ở app nhưng đoạn khác: vẫn báo
        assertTrue(NotifyPolicy.shouldNotify(msg(cid = "c1"), "me", appForeground = true, openChat = "c2"))
        // đoạn còn "mở" trong bộ nhớ nhưng app đã xuống nền: vẫn báo
        assertTrue(NotifyPolicy.shouldNotify(msg(cid = "c1"), "me", appForeground = false, openChat = "c1"))
    }

    @Test
    fun previewUsesTextThenAttachmentLabel() {
        assertEquals("chào", NotifyPolicy.preview(msg(text = "  chào ")))
        assertEquals("Ảnh", NotifyPolicy.preview(msg(text = " ", att = AttKind.Image)))
        assertEquals("", NotifyPolicy.preview(msg(text = "")))
        assertEquals(400, NotifyPolicy.preview(msg(text = "x".repeat(900))).length)
    }

    @Test
    fun idIsStableAndOutOfFixedRange() {
        assertEquals(NotifyPolicy.idFor("c1"), NotifyPolicy.idFor("c1"))
        for (c in listOf("c1", "c2", "", "một đoạn chat dài", "￿")) {
            val id = NotifyPolicy.idFor(c)
            assertTrue("id $id", id >= Actions.ID_MESSAGE_BASE)
            assertTrue("id $id", id < Actions.ID_MESSAGE_BASE + 1_000_000)
        }
    }
}
