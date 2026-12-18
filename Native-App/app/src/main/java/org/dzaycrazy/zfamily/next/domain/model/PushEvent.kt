package org.dzaycrazy.zfamily.next.domain.model

/**
 * Tin đẩy FCM từ server (src/Server/Push/push.js), đã kiểm hợp lệ. Chỉ nhận tin KIỂU DỮ LIỆU; mọi giá trị là chuỗi.
 * Trường chung: `uid` (người nhận, để máy dùng chung đổi tài khoản không hiện nhầm), `k` (loại), `title`, `body`, `tag`, `ts`.
 * Loại lạ trả null (server mới hơn app: bỏ qua, không lỗi).
 */
sealed interface PushEvent {
    val uid: String

    /** Tin nhắn mới. `missed` = tin "cuộc gọi nhỡ" của hệ thống (app không báo nhỡ hai lần). */
    data class Message(
        override val uid: String, val cid: String, val mid: String, val from: String,
        val title: String, val body: String, val group: Boolean, val groupName: String, val time: Long, val missed: Boolean,
    ) : PushEvent

    /** Cuộc gọi 1-1 đến: app đổ chuông thật. */
    data class Call(override val uid: String, val callId: String, val cid: String, val from: String, val title: String, val video: Boolean) : PushEvent

    /** Cuộc gọi đã kết thúc hoặc máy khác đã nghe (`reason == "taken"`): tắt chuông. */
    data class CallEnd(override val uid: String, val callId: String, val reason: String) : PushEvent

    /** Thông báo thường: cảm xúc, kết bạn, bài viết, mời gọi nhóm, thông báo thử. `cid` có thì bấm vào mở đoạn chat đó. */
    data class Note(override val uid: String, val tag: String, val title: String, val body: String, val cid: String?) : PushEvent

    companion object {
        const val MAX_TITLE = 120
        const val MAX_BODY = 400

        fun parse(d: Map<String, String>): PushEvent? {
            fun s(k: String) = d[k].orEmpty()
            val uid = s("uid").takeIf { it.isNotEmpty() } ?: return null
            return when (s("k")) {
                "msg" -> {
                    val cid = s("cid").takeIf { it.isNotEmpty() } ?: return null
                    val mid = s("mid").takeIf { it.isNotEmpty() } ?: return null
                    Message(
                        uid, cid, mid, s("from"), s("title").take(MAX_TITLE), s("body").take(MAX_BODY),
                        group = s("grp") == "1", groupName = s("cn").take(MAX_TITLE), time = s("ts").toLongOrNull() ?: 0L, missed = s("miss") == "1",
                    )
                }
                "call" -> {
                    val id = s("callId").takeIf { it.isNotEmpty() } ?: return null
                    val cid = s("cid").takeIf { it.isNotEmpty() } ?: return null
                    Call(uid, id, cid, s("from"), s("title").take(MAX_TITLE), video = s("ck") == "video")
                }
                "call_end" -> CallEnd(uid, s("callId").takeIf { it.isNotEmpty() } ?: return null, s("reason"))
                "note", "notif", "react", "test" -> {
                    val title = s("title").takeIf { it.isNotBlank() } ?: return null
                    val body = s("body")
                    val tag = s("tag").ifEmpty { "zf-" + s("k") }
                    Note(uid, tag.take(60), title.take(MAX_TITLE), body.take(MAX_BODY), s("cid").takeIf { it.isNotEmpty() })
                }
                else -> null
            }
        }
    }
}
