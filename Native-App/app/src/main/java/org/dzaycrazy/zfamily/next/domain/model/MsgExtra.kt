package org.dzaycrazy.zfamily.next.domain.model

/** Phần riêng của tin không chỉ có chữ và đính kèm, theo các trường `system`, `call`, `groupCall`, `sticker`, `card`, `contact`, `location`, `official` của server. */
sealed interface MsgExtra {
    /** v1.0.0.92: sự kiện trong đoạn chat. [targets] rỗng khi sự kiện không nhắm vào ai; [name] là tên nhóm mới hoặc biệt danh. */
    data class SystemEvent(val kind: String, val name: String = "", val targets: List<String> = emptyList(), val seconds: Long = 0, val auto: Boolean = false) : MsgExtra
    /** [status]: ended, missed, declined, cancelled, busy. */
    data class CallLog(val video: Boolean, val status: String, val durationSec: Int = 0) : MsgExtra
    data class GroupCall(val video: Boolean, val ended: Boolean) : MsgExtra
    data class Sticker(val pack: String, val id: String) : MsgExtra
    data class Card(val title: String, val text: String) : MsgExtra
    data class Contact(val user: String) : MsgExtra
    /** [ended] và [expiresAt] chỉ có ở vị trí trực tiếp. */
    data class Location(val lat: Double, val lon: Double, val live: Boolean, val ended: Boolean = false, val expiresAt: Long = 0) : MsgExtra
    /** Thông báo của đoạn zFamily ✓; thân bài nằm ở `text` của tin. */
    data class Official(val update: Boolean, val title: String) : MsgExtra
}
