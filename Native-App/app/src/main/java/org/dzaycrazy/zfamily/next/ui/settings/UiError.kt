package org.dzaycrazy.zfamily.next.ui.settings

import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import java.io.IOException

/** Lời nhắn lỗi hiển thị cho người dùng, hoặc null nếu [e] không phải loại lỗi mạng/tệp mà màn hình tự xử lý được. */
fun userMessageOf(e: Throwable): String? = when (e) {
    is HttpError -> e.message
    is NetworkError -> "Không kết nối được máy chủ"
    is SecurityException, is IOException -> "Không đọc được tệp"
    else -> null
}
