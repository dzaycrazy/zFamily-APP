package org.dzaycrazy.zfamily.next.data.repo

/** Độ trễ trước lần thử lại thứ [attempt] (0 = lần đầu). Bản thật gọi lõi Rust; test dùng bản giả. */
fun interface Backoff {
    fun delayMs(attempt: Int): Long
}

fun interface Clock {
    fun nowMs(): Long
}
