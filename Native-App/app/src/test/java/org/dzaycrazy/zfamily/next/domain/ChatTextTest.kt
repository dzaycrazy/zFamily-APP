package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.ChatText
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTextTest {
    private fun conv(kind: String = "dm", text: String = "", from: String = "lan", extra: MsgExtra? = null, name: String = "lan") =
        Conv("c", kind, name, text, 0L, 0, false, emptyList(), from, extra)

    @Test
    fun prefixFollowsSenderAndKind() {
        assertEquals("chào", ChatText.preview(conv(text = "chào"), "me"))
        assertEquals("Bạn: chào", ChatText.preview(conv(text = "chào", from = "me"), "me"))
        assertEquals("lan: chào", ChatText.preview(conv("group", "chào"), "me"))
        assertEquals("zRova AI: xong", ChatText.preview(conv("ai", "xong", from = "bot", name = "zRova AI"), "me"))
        assertEquals("Chưa có tin nhắn", ChatText.preview(conv(from = ""), "me"))
    }

    @Test
    fun specialKinds() {
        assertEquals("Bạn: Sticker", ChatText.preview(conv(from = "me", extra = MsgExtra.Sticker("", "")), "me"))
        assertEquals("Cuộc gọi video nhỡ", ChatText.preview(conv(extra = MsgExtra.CallLog(true, "missed")), "me"))
        assertEquals("Gọi thoại", ChatText.preview(conv(from = "me", extra = MsgExtra.CallLog(false, "ended", 4)), "me"))
        assertEquals("Lời cảm ơn", ChatText.preview(conv("official", "thân bài", extra = MsgExtra.Official(false, "Lời cảm ơn")), "me"))
        assertEquals("thân bài", ChatText.preview(conv("official", "thân bài", extra = MsgExtra.Official(false, "")), "me"))
    }

    @Test
    fun systemSentences() {
        val add = MsgExtra.SystemEvent("add", targets = listOf("me", "khoa"))
        assertEquals("lan đã thêm bạn, khoa vào nhóm", ChatText.system(add, "lan", "me"))
        assertEquals("Bạn đã đổi tên nhóm thành Nhà", ChatText.system(MsgExtra.SystemEvent("rename", name = "Nhà"), "me", "me"))
        assertEquals("lan đã bật tin nhắn tự hủy: Sau 24 giờ", ChatText.system(MsgExtra.SystemEvent("disappear", seconds = 86_400), "lan", "me"))
        assertEquals("lan đã tắt tin nhắn tự hủy", ChatText.system(MsgExtra.SystemEvent("disappear"), "lan", "me"))
        assertEquals("", ChatText.system(MsgExtra.SystemEvent("loại mới"), "lan", "me"))
        assertEquals("Bạn đã rời nhóm", ChatText.preview(conv("group", from = "me", extra = MsgExtra.SystemEvent("leave")), "me"))
    }

    @Test
    fun callTitles() {
        assertEquals("Cuộc gọi thoại", ChatText.callTitle(MsgExtra.CallLog(false, "ended")))
        assertEquals("Cuộc gọi bị từ chối", ChatText.callTitle(MsgExtra.CallLog(true, "declined")))
        assertEquals("Người này đang bận", ChatText.callTitle(MsgExtra.CallLog(false, "busy")))
    }
}
