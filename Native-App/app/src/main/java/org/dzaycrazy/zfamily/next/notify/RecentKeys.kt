package org.dzaycrazy.zfamily.next.notify

/**
 * Tập khoá "vừa thấy" có hạn: [mark] trả true nếu khoá CHƯA có trong [ttlMs] gần nhất (và ghi nhận nó), false nếu đã có.
 * Dùng để một việc chỉ làm một lần dù đến từ hai đường (SSE và FCM). Thuần Kotlin, có test JVM.
 */
class RecentKeys(private val ttlMs: Long, private val cap: Int = 200, private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val seen = LinkedHashMap<String, Long>()

    @Synchronized
    fun mark(key: String): Boolean {
        val now = clock()
        val it = seen.entries.iterator()
        while (it.hasNext()) if (now - it.next().value >= ttlMs) it.remove() else break // chèn theo thời gian nên dừng ở mục còn hạn đầu tiên
        if (seen.containsKey(key)) return false
        seen[key] = now
        while (seen.size > cap) seen.remove(seen.keys.first())
        return true
    }

    @Synchronized
    fun has(key: String): Boolean {
        val t = seen[key] ?: return false
        return clock() - t < ttlMs
    }
}
