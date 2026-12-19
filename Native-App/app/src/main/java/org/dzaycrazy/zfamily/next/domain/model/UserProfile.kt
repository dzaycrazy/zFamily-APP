package org.dzaycrazy.zfamily.next.domain.model

import java.time.Instant
import java.time.ZoneId

/** Quan hệ giữa mình và chủ hồ sơ (`relation` của GET /api/profile/<user>). */
enum class Relation {
    None, Friends, PendingOut, PendingIn;

    companion object {
        fun of(s: String?): Relation = when (s) {
            "friends" -> Friends
            "pending_out", "pending_outgoing" -> PendingOut   // /api/friends/search viết "pending_outgoing/incoming"
            "pending_in", "pending_incoming" -> PendingIn
            else -> None
        }
    }
}

/** Việc làm với một người khác trong danh bạ bạn bè. */
enum class FriendAction { Request, Cancel, Accept, Reject, Unfriend, Block, Unblock }

/** Ảnh trên hồ sơ của chính mình; [path] là đoạn cuối của đường dẫn server. */
enum class ProfileImage(val path: String) { Avatar("avatar"), Banner("banner") }

/** Hồ sơ của một người (có thể là chính mình) như người xem thấy. Đường dẫn ảnh là đường dẫn server trả. */
data class UserProfile(
    val user: String,
    val displayName: String,
    val avatar: String,
    val banner: String,
    val bannerColor: String,
    val bio: String,
    val pronouns: String,
    val createdAt: Long,
    val friendCount: Int,
    val isMe: Boolean,
    val relation: Relation,
    val blockedByMe: Boolean,
    val blockedMe: Boolean,
    val statusText: String,
)

/** Giới hạn và kiểm tra khi sửa hồ sơ; khớp quy tắc server (đếm theo ký tự Unicode), server vẫn là nơi kiểm cuối. */
object ProfileForm {
    const val NAME_MAX = 32
    const val PRONOUNS_MAX = 40
    const val BIO_MAX = 650
    /** Tệp ảnh đại diện/bìa tối đa server nhận (ảnh tĩnh). */
    const val IMAGE_MAX_BYTES = 32L * 1024 * 1024

    fun length(s: String): Int = s.codePointCount(0, s.length)

    /** Lời nhắn lỗi đầu tiên tìm thấy, hoặc null nếu hợp lệ. */
    fun check(name: String, pronouns: String, bio: String): String? = when {
        length(name.trim()) > NAME_MAX -> "Tên hiển thị tối đa $NAME_MAX ký tự"
        length(pronouns.trim()) > PRONOUNS_MAX -> "Đại từ tối đa $PRONOUNS_MAX ký tự"
        length(bio.trim()) > BIO_MAX -> "Tiểu sử tối đa $BIO_MAX ký tự"
        else -> null
    }

    /** "#RRGGBB" in hoa từ "RRGGBB" hoặc "#rrggbb"; sai định dạng → null (server chỉ nhận đúng 6 chữ số hex). */
    fun hexColor(input: String): String? {
        val h = input.trim().removePrefix("#")
        if (h.length != 6 || h.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return "#" + h.uppercase()
    }
}

/** Chữ hiển thị cho hồ sơ người khác. */
object UserProfileText {
    fun joined(createdAt: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (createdAt <= 0) return ""
        val d = Instant.ofEpochMilli(createdAt).atZone(zone)
        return "Tham gia " + d.monthValue + "/" + d.year
    }

    /** "12 bạn · Tham gia 3/2026". */
    fun stats(p: UserProfile, zone: ZoneId = ZoneId.systemDefault()): String =
        listOf(p.friendCount.takeIf { it > 0 }?.let { "$it bạn" }.orEmpty(), joined(p.createdAt, zone)).filter { it.isNotEmpty() }.joinToString(" · ")
}
