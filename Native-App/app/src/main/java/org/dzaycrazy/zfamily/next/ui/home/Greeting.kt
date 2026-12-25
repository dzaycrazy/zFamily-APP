package org.dzaycrazy.zfamily.next.ui.home

/** Lời chào và dòng tóm tắt đầu Trang chủ, đúng quy tắc của `dashboard-home.js` (hmRenderHello). Thuần, test trên JVM. */
object Greeting {
    fun title(hour: Int, name: String): String = when {
        hour < 5 -> "Khuya rồi, $name"
        hour < 11 -> "Chào buổi sáng, $name"
        hour < 14 -> "Chào buổi trưa, $name"
        hour < 18 -> "Chào buổi chiều, $name"
        hour < 22 -> "Chào buổi tối, $name"
        else -> "Khuya rồi, $name"
    }

    fun summary(unread: Int, online: Int): String {
        val parts = buildList {
            if (unread > 0) add("${if (unread > 99) "99+" else unread.toString()} tin chưa đọc")
            if (online > 0) add("$online bạn đang online")
        }
        return if (parts.isEmpty()) "Chưa có tin nhắn mới" else parts.joinToString(" · ")
    }
}
