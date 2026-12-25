package org.dzaycrazy.zfamily.next.domain.model

/** Câu mô tả tin đặc biệt, cùng chữ với web (Languages/vietnam.json và chat-conversations.js). Thuần, có test JVM. */
object ChatText {
    fun disappearLabel(seconds: Long): String = when (seconds) {
        3600L -> "Sau 1 giờ"
        86_400L -> "Sau 24 giờ"
        604_800L -> "Sau 7 ngày"
        else -> "Tắt"
    }

    /** Dòng tin hệ thống; rỗng = loại chưa biết, không vẽ. */
    fun system(e: MsgExtra.SystemEvent, from: String, me: String): String {
        val a = if (from == me) "Bạn" else from
        val t = e.targets.joinToString(", ") { if (it == me) "bạn" else it }
        return when (e.kind) {
            "theme" -> "$a đã đổi hình nền đoạn chat"
            "theme_clear" -> "$a đã bỏ hình nền đoạn chat"
            "rename" -> "$a đã đổi tên nhóm thành ${e.name}"
            "avatar" -> "$a đã đổi ảnh nhóm"
            "avatar_clear" -> "$a đã xóa ảnh nhóm"
            "nickname" -> "$a đã đặt biệt danh cho $t là ${e.name}"
            "nickname_clear" -> "$a đã xóa biệt danh của $t"
            "pin" -> "$a đã ghim một tin nhắn"
            "disappear" -> if (e.seconds > 0) "$a đã bật tin nhắn tự hủy: ${disappearLabel(e.seconds)}" else "$a đã tắt tin nhắn tự hủy"
            "settings" -> "$a đã đổi cài đặt nhóm"
            "add" -> "$a đã thêm $t vào nhóm"
            "remove" -> "$a đã xóa $t khỏi nhóm"
            "ban" -> "$a đã ban vĩnh viễn $t khỏi nhóm"
            "unban" -> "$a đã gỡ ban cho $t"
            "admin_add" -> "$a đã bổ nhiệm $t làm phó nhóm"
            "admin_remove" -> "$a đã gỡ quyền phó nhóm của $t"
            "transfer" -> if (e.auto) "$t trở thành chủ nhóm mới" else "$a đã chuyển quyền chủ nhóm cho $t"
            "leave" -> "$a đã rời nhóm"
            "ai_invite" -> "$a đã mời AI vào nhóm"
            "ai_remove" -> "$a đã cho AI thoát khỏi nhóm"
            "ai_remove_permanent" -> "$a đã xóa AI khỏi nhóm vĩnh viễn"
            "ai_unblock" -> "$a đã gỡ chặn AI cho nhóm này"
            else -> ""
        }
    }

    /** Dòng đầu của thẻ cuộc gọi. */
    fun callTitle(c: MsgExtra.CallLog): String {
        val kind = if (c.video) "video" else "thoại"
        return when (c.status) {
            "missed" -> "Cuộc gọi $kind nhỡ"
            "declined" -> "Cuộc gọi bị từ chối"
            "cancelled" -> "Cuộc gọi đã huỷ"
            "busy" -> "Người này đang bận"
            else -> "Cuộc gọi $kind"
        }
    }

    /** Tin cuối trong danh sách đoạn chat: "Bạn: …" cho tin của mình, "<tên>: …" trong nhóm. */
    fun preview(c: Conv, me: String): String {
        val e = c.lastExtra
        if (e == null && c.lastText.isEmpty() && c.lastFrom.isEmpty()) return "Chưa có tin nhắn"
        if (e is MsgExtra.Official) return e.title.ifEmpty { c.lastText }
        if (e is MsgExtra.SystemEvent) return system(e, c.lastFrom, me)
        if (e is MsgExtra.CallLog) return if (e.status == "missed") callTitle(e) else if (e.video) "Gọi video" else "Gọi thoại"
        val who = when {
            c.kind == "official" || c.lastFrom.isEmpty() -> ""
            c.lastFrom == me -> "Bạn: "
            c.kind == "ai" -> c.name + ": "
            c.kind != "dm" -> c.lastFrom + ": "
            else -> ""
        }
        val body = when (e) {
            is MsgExtra.Location -> if (e.live) "Live Location" else "Vị trí"
            is MsgExtra.Card -> "Thiệp"
            is MsgExtra.Contact -> "Danh thiếp"
            is MsgExtra.Sticker -> "Sticker"
            is MsgExtra.GroupCall -> "Cuộc gọi nhóm"
            else -> c.lastText
        }
        return who + body
    }
}
