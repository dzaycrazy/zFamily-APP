package org.dzaycrazy.zfamily.next.notify

import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra

/** Quy tắc thuần (không Android) về khi nào báo và báo chữ gì; có test JVM. */
object NotifyPolicy {
    /**
     * Không báo: tin của chính mình, tin đã xoá, hoặc đang nhìn đúng đoạn chat đó (app ở trước, đoạn đang mở).
     * Đang ở app nhưng ở đoạn khác thì vẫn báo.
     */
    fun shouldNotify(m: Msg, me: String, appForeground: Boolean, openChat: String?): Boolean {
        if (m.deleted || m.from.isEmpty() || m.from == me) return false
        if (appForeground && openChat != null && openChat == m.conversationId) return false
        return true
    }

    /** Nội dung dòng thông báo: chữ nếu có, không thì nhãn loại đính kèm hoặc loại tin. Rỗng = không báo (tin hệ thống, nhật ký gọi). */
    fun preview(m: Msg): String = if (m.text.isNotBlank()) m.text.trim().take(400) else m.attachment ?: when (m.extra) {
        is MsgExtra.Sticker -> "Sticker"
        is MsgExtra.Card -> "Thiệp"
        is MsgExtra.Contact -> "Danh thiếp"
        is MsgExtra.Location -> "Vị trí"
        else -> ""
    }

    /** Mã thông báo ổn định cho mỗi đoạn chat, nằm trên dải riêng để không đụng mã cố định (dịch vụ, cuộc gọi). */
    fun idFor(cid: String): Int = Actions.ID_MESSAGE_BASE + (cid.hashCode() and 0x0FFFFFFF) % 1_000_000
}
