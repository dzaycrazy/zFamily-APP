package org.dzaycrazy.zfamily.next.domain.model

/** Lỗi của biểu mẫu đăng ký. Chữ hiển thị nằm ở [AuthStrings.formError] để dịch theo ngôn ngữ. */
enum class FormErr { Username, Email, PwShort, PwUpper, PwDigit, PwSpecial, Confirm }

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
    fun username(u: String): FormErr? = if (USERNAME.matches(u.trim())) null else FormErr.Username

    fun email(e: String): FormErr? {
        val t = e.trim()
        return if (t.length <= EMAIL_MAX && EMAIL.matches(t)) null else FormErr.Email
    }

    /** Lỗi đầu tiên của mật khẩu theo thứ tự server kiểm, hoặc null. */
    fun password(p: String): FormErr? = when {
        p.length < PASSWORD_MIN -> FormErr.PwShort
        !UPPER.containsMatchIn(p) -> FormErr.PwUpper
        !DIGIT.containsMatchIn(p) -> FormErr.PwDigit
        !SPECIAL.containsMatchIn(p) -> FormErr.PwSpecial
        else -> null
    }

    fun confirm(p: String, c: String): FormErr? = if (p == c) null else FormErr.Confirm

    /** Lỗi đầu tiên của cả biểu mẫu, hoặc null khi đủ điều kiện gửi. */
    fun check(username: String, email: String, password: String, confirm: String): FormErr? =
        username(username) ?: email(email) ?: password(password) ?: confirm(password, confirm)
}

/** Lỗi hiện ở màn đăng nhập/đăng ký/quên mật khẩu; [AuthStrings.error] đổi thành chữ theo ngôn ngữ. */
sealed interface AuthError {
    data object Network : AuthError
    data object NeedPasskey : AuthError
    /** [code] và [message] của server; message là tiếng Việt nên chỉ dùng khi app chưa có bản dịch cho [code]. */
    data class Server(val code: String?, val message: String) : AuthError
}
