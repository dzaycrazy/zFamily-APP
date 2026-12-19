package org.dzaycrazy.zfamily.next.domain.model

/** Luật đăng ký; khớp `/api/register` (src/Server/Auth/auth.js) và web (register-form.js). Server vẫn là nơi kiểm cuối. */
object RegisterForm {
    const val USERNAME_MIN = 3
    const val USERNAME_MAX = 20
    const val EMAIL_MAX = 254
    const val PASSWORD_MIN = 8

    private val USERNAME = Regex("^[a-zA-Z0-9_.]{3,20}$")
    private val EMAIL = Regex("^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,}$")
    private val UPPER = Regex("\\p{Lu}")
    private val DIGIT = Regex("\\p{N}")
    private val SPECIAL = Regex("[^\\p{L}\\p{N}\\s]")

    /** Lỗi của tên người dùng, hoặc null nếu hợp lệ (server cắt khoảng trắng đầu/cuối trước khi kiểm, ở đây cũng vậy). */
    fun username(u: String): String? =
        if (USERNAME.matches(u.trim())) null else "Tên người dùng 3-20 ký tự: chữ, số, dấu gạch dưới hoặc chấm"

    fun email(e: String): String? {
        val t = e.trim()
        return if (t.length <= EMAIL_MAX && EMAIL.matches(t)) null else "Email không hợp lệ"
    }

    /** Lỗi đầu tiên của mật khẩu theo thứ tự server kiểm, hoặc null. */
    fun password(p: String): String? = when {
        p.length < PASSWORD_MIN -> "Mật khẩu tối thiểu $PASSWORD_MIN ký tự"
        !UPPER.containsMatchIn(p) -> "Mật khẩu cần 1 chữ in hoa"
        !DIGIT.containsMatchIn(p) -> "Mật khẩu cần 1 chữ số"
        !SPECIAL.containsMatchIn(p) -> "Mật khẩu cần 1 ký tự đặc biệt"
        else -> null
    }

    fun confirm(p: String, c: String): String? = if (p == c) null else "Mật khẩu nhập lại không khớp"

    /** Lỗi đầu tiên của cả biểu mẫu, hoặc null khi đủ điều kiện gửi. */
    fun check(username: String, email: String, password: String, confirm: String): String? =
        username(username) ?: email(email) ?: password(password) ?: confirm(password, confirm)
}

object AuthText {
    /**
     * Lời nhắn khi đăng nhập/đăng ký thất bại. Khi server bật xác minh robot (Turnstile) app không vượt được bước đó
     * (không dùng WebView), nên nói thẳng thay vì bảo người dùng "tick ô xác minh" mà app không có.
     */
    fun failure(code: String?, message: String): String = when (code) {
        "captchaRequired", "captchaFailed" -> "Máy chủ đang bật xác minh robot; app chưa hỗ trợ bước này"
        else -> message
    }
}
