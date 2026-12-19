package org.dzaycrazy.zfamily.next.domain.model

/**
 * Một thiết bị đang đăng nhập vào tài khoản (một dòng phiên trên server).
 * [idleMs] = bao lâu rồi thiết bị này chưa hoạt động, tính bằng đồng hồ SERVER (hiệu của `now` và `seen`) nên không lệch theo đồng hồ máy; -1 = không biết.
 */
data class Device(
    val id: String,
    val current: Boolean,
    val app: Boolean,
    val model: String,
    val os: String,
    val run: String,
    val ip: String,
    val place: String,
    val idleMs: Long,
)

/** Chữ hiển thị cho danh sách thiết bị. Thuần Kotlin để kiểm trong JVM. */
object DeviceText {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    fun title(d: Device): String = d.model.ifBlank { d.run.ifBlank { "Thiết bị không rõ" } }

    /** "Ứng dụng · Android 15" hoặc "Chrome · Android 14". */
    fun detail(d: Device): String =
        listOf(if (d.app) "Ứng dụng" else d.run.ifBlank { "Trình duyệt" }, d.os).filter { it.isNotBlank() }.joinToString(" · ")

    fun where(d: Device): String = listOf(d.place, d.ip).filter { it.isNotBlank() }.joinToString(" · ")

    fun place(city: String, state: String, cc: String): String {
        val parts = listOf(city.trim(), state.trim()).filter { it.isNotEmpty() }.distinct()
        return if (parts.isNotEmpty()) parts.joinToString(", ") else cc.trim()
    }

    fun ago(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return when {
            t < MIN -> "vừa xong"
            t < HOUR -> (t / MIN).toString() + " phút trước"
            t < DAY -> (t / HOUR).toString() + " giờ trước"
            t < 30 * DAY -> (t / DAY).toString() + " ngày trước"
            else -> (t / (30 * DAY)).toString() + " tháng trước"
        }
    }

    /** Dòng "Hoạt động ..." của thiết bị; thiết bị hiện tại luôn là "Đang dùng"; không biết thì rỗng. */
    fun lastSeen(d: Device): String = when {
        d.current -> "Đang dùng"
        d.idleMs < 0 -> ""
        else -> "Hoạt động " + ago(d.idleMs)
    }
}
