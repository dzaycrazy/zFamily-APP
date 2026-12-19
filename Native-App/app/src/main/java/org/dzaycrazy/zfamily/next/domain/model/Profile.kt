package org.dzaycrazy.zfamily.next.domain.model

/** Hồ sơ của chính mình (`GET /api/account/me`). Đường dẫn ảnh là đường dẫn server trả, chưa ghép với địa chỉ server. */
data class Profile(
    val user: String,
    val displayName: String,
    val avatar: String,
    val banner: String,
    val bannerColor: String,
    val bio: String,
    val pronouns: String,
    val email: String,
)

/** Chữ và màu hiển thị cho màn Hồ sơ. Thuần Kotlin để kiểm trong JVM. */
object ProfileText {
    fun name(p: Profile): String = nameOf(p.displayName, p.user)

    /** "@user" kèm đại từ nếu có: "@zay · he/him". */
    fun handle(p: Profile): String = handleOf(p.user, p.pronouns)

    fun nameOf(displayName: String, user: String): String = displayName.trim().ifEmpty { user }
    fun handleOf(user: String, pronouns: String): String = listOf("@" + user, pronouns.trim()).filter { it.length > 1 }.joinToString(" · ")

    /** "#RGB" hoặc "#RRGGBB" (có hoặc không có dấu #) → ARGB đặc; sai định dạng → null. */
    fun bannerColor(hex: String): Int? {
        val h = hex.trim().removePrefix("#")
        if (h.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        val full = when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("")
            6 -> h
            else -> return null
        }
        return (0xFF000000L or full.toLong(16)).toInt()
    }
}

/** Số tin chưa đọc hiện trên tab và trên từng dòng chat. */
object UnreadText {
    fun of(n: Int): String = if (n > 99) "99+" else n.toString()
}
