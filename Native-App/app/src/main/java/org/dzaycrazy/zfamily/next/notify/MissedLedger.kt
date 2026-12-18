package org.dzaycrazy.zfamily.next.notify

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cuộc gọi nhỡ có thể được báo từ hai nơi gần như cùng lúc: tin đẩy "cuộc gọi nhỡ" của server và lệnh tắt chuông của chính cuộc gọi.
 * Mỗi đoạn chat chỉ báo một lần trong 2 phút, bên nào đến trước thì báo.
 */
@Singleton
class MissedLedger @Inject constructor() {
    private val keys = RecentKeys(ttlMs = 120_000)
    fun first(cid: String): Boolean = keys.mark(cid)
}
