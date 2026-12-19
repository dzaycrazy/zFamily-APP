package org.dzaycrazy.zfamily.next.domain.model

/** Một người trong kết quả tìm, gợi ý, lời mời hoặc danh sách bạn. */
data class Person(
    val user: String,
    val avatar: String = "",
    val displayName: String = "",
    val relation: Relation = Relation.None,
    /** Số bạn chung (chỉ có ở gợi ý). */
    val mutual: Int = 0,
)

data class FriendLists(val friends: List<Person>, val incoming: List<Person>, val outgoing: List<Person>)

object PeopleText {
    fun name(p: Person): String = ProfileText.nameOf(p.displayName, p.user)

    /** Dòng phụ dưới tên: "@user" hoặc "@user · 3 bạn chung". */
    fun sub(p: Person): String = "@" + p.user + if (p.mutual > 0) " · " + p.mutual + " bạn chung" else ""

    /** Lọc theo tên đăng nhập hoặc tên hiển thị, không phân biệt hoa thường; [query] rỗng thì giữ nguyên. */
    fun filter(list: List<Person>, query: String): List<Person> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return list
        return list.filter { it.user.lowercase().contains(q) || it.displayName.lowercase().contains(q) }
    }

    /** Bạn xếp theo tên hiển thị (không phân biệt hoa thường) để danh sách chọn dễ dò. */
    fun sorted(list: List<Person>): List<Person> = list.sortedWith(compareBy({ name(it).lowercase() }, { it.user }))

    /** Quan hệ mới của người đó sau khi [action] thành công; null nếu việc đó không đổi quan hệ trong danh sách này. */
    fun after(action: FriendAction): Relation? = when (action) {
        FriendAction.Request -> Relation.PendingOut
        FriendAction.Accept -> Relation.Friends
        FriendAction.Cancel, FriendAction.Reject, FriendAction.Unfriend -> Relation.None
        FriendAction.Block, FriendAction.Unblock -> null
    }
}

/** Giới hạn và kiểm tra khi tạo nhóm; server vẫn là nơi kiểm cuối (cắt tên ở 60 ký tự, từ chối tên dành riêng, chỉ mời bạn bè). */
object GroupForm {
    const val NAME_MAX = 60

    fun check(name: String, picked: Int): String? {
        val n = ProfileForm.length(name.trim())
        return when {
            n == 0 -> "Nhập tên nhóm"
            n > NAME_MAX -> "Tên nhóm tối đa $NAME_MAX ký tự"
            picked < 1 -> "Chọn ít nhất 1 người"
            else -> null
        }
    }
}
