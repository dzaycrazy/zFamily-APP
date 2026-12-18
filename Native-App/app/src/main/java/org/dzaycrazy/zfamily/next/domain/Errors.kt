package org.dzaycrazy.zfamily.next.domain

/** Không tới được server (mất mạng, timeout, TLS). Khác với server trả lỗi. */
class NetworkError(cause: Throwable) : Exception(cause.message, cause)

/** Server trả lỗi HTTP. `code` 401 = hết phiên. */
class HttpError(val code: Int, override val message: String, val errorCode: String? = null) : Exception(message) {
    /** Lỗi mà gửi lại y nguyên chắc chắn vẫn lỗi (khác lỗi tạm thời như 5xx/429/408). */
    val permanent get() = code in setOf(400, 403, 404, 409, 413, 422)
}
