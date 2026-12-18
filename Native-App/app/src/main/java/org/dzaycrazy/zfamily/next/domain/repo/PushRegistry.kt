package org.dzaycrazy.zfamily.next.domain.repo

/** Đăng ký thiết bị này với server để nhận tin đẩy khi app đã tắt. Cài đặt bằng FCM ở data/push. */
interface PushRegistry {
    /** Quên thiết bị: [unregisterServer] = báo server xoá token (cần còn đăng nhập), luôn xoá token cục bộ. Không ném lỗi. */
    suspend fun forget(unregisterServer: Boolean)
}
