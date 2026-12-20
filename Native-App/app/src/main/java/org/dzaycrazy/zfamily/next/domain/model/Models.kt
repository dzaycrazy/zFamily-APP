package org.dzaycrazy.zfamily.next.domain.model

/** Một đoạn chat trong danh sách. */
data class Conv(
    val id: String,
    val kind: String,
    val name: String,
    val lastText: String,
    val lastActivity: Long,
    val unread: Int,
    val pinned: Boolean,
    /** Tên đăng nhập các thành viên (dm: gồm cả mình). Dùng tìm người kia để lấy avatar. */
    val members: List<String> = emptyList(),
) {
    val readOnly get() = kind == "official"
    /** Chỉ chat 1-1 mới gọi được (server: /api/call/start chỉ DM). */
    val callable get() = kind == "dm"
}

data class Msg(
    val id: String,
    val conversationId: String,
    val from: String,
    val text: String,
    val time: Long,
    val deleted: Boolean,
    val atts: List<Attachment> = emptyList(),
) {
    /** Nhãn loại đính kèm (Ảnh/Video/Thoại/Tệp), null nếu không có. */
    val attachment: String? get() = atts.label()
}

/** Tin đang chờ gửi hoặc gửi lỗi, nằm trong hàng đợi bền (Room). */
data class PendingMsg(
    val clientId: String,
    val conversationId: String,
    val text: String,
    val createdAt: Long,
    val failed: Boolean,
    val error: String?,
    val media: List<LocalMedia> = emptyList(),
)

/** Vì sao về màn đăng nhập (null = người dùng tự đăng xuất / chưa từng đăng nhập). Chữ hiển thị nằm ở [AuthStrings]. */
enum class LogoutReason { Expired }

sealed interface SessionState {
    /** Chưa biết (đang mở app). */
    data object Unknown : SessionState
    data class LoggedOut(val reason: LogoutReason? = null) : SessionState
    data class LoggedIn(val me: String) : SessionState
}

sealed interface LoginResult {
    data class Ok(val me: String) : LoginResult
    data object NeedPasskey : LoginResult
    data class Fail(val code: String?, val message: String) : LoginResult
}
