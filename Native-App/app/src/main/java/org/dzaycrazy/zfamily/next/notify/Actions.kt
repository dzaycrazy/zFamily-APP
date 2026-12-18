package org.dzaycrazy.zfamily.next.notify

/** Hằng số dùng chung cho Intent / kênh thông báo. */
object Actions {
    const val OPEN_CHAT = "org.dzaycrazy.zfamily.next.OPEN_CHAT"
    const val SHOW_CALL = "org.dzaycrazy.zfamily.next.SHOW_CALL"
    const val ANSWER_CALL = "org.dzaycrazy.zfamily.next.ANSWER_CALL"
    const val DECLINE_CALL = "org.dzaycrazy.zfamily.next.DECLINE_CALL"
    const val HANG_UP = "org.dzaycrazy.zfamily.next.HANG_UP"
    const val REPLY = "org.dzaycrazy.zfamily.next.REPLY"
    const val MARK_READ = "org.dzaycrazy.zfamily.next.MARK_READ"

    const val EXTRA_CID = "cid"
    const val EXTRA_REPLY = "reply_text"
    const val EXTRA_PEER = "peer"
    const val EXTRA_VIDEO = "video"

    const val CH_MESSAGES = "messages"
    const val CH_CALLS = "calls"
    const val CH_ONGOING = "ongoing_call"
    const val CH_SERVICE = "service"

    const val ID_SERVICE = 1
    const val ID_CALL_INCOMING = 2
    const val ID_CALL_ONGOING = 3
    const val ID_MESSAGE_BASE = 1000
    /** Dải mã riêng cho thông báo thường (tin đẩy cảm xúc, kết bạn...), nằm trên dải tin nhắn (1000..1_001_000). */
    const val ID_NOTE_BASE = 2_000_000
}
