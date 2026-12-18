package org.dzaycrazy.zfamily.next.data.auth

/** Cặp token của thiết bị này. Thời điểm tính bằng mili giây epoch, lấy từ server. */
data class Tokens(val access: String, val accessExp: Long, val refresh: String, val refreshExp: Long, val remember: Boolean)

interface TokenStorage {
    fun load(): Tokens?
    /** Phải ghi bền ngay (không để lại bộ đệm): refresh vừa xoay mà chưa lưu thì lần sau dùng refresh cũ. */
    fun save(t: Tokens)
    fun clear()
}

sealed interface RefreshResult {
    data class Ok(val tokens: Tokens) : RefreshResult
    /** Server từ chối (401): refresh hết hạn, đã xoay quá ân hạn, hoặc thiết bị bị đăng xuất. Phải đăng nhập lại. */
    data object Rejected : RefreshResult
    /** Mất mạng, 5xx, 429…: chưa biết gì về phiên. KHÔNG được đăng xuất. */
    data object Unavailable : RefreshResult
}

sealed interface Retry {
    data class With(val access: String) : Retry
    /** Giữ nguyên 401 cho tầng trên (phiên đã mất). */
    data object GiveUp : Retry
    /** Chưa làm mới được vì lỗi tạm: tầng gọi phải coi là lỗi mạng, không phải hết phiên. */
    data object Unavailable : Retry
}

/**
 * Giữ cặp token và làm mới đúng một lần dù nhiều luồng cùng gặp access hết hạn (đường làm mới chạy dưới khoá).
 * Đọc trạng thái ([hasSession], [snapshot]) không bao giờ chờ khoá nên luồng giao diện không bị treo khi đang làm mới qua mạng.
 */
class TokenManager(
    private val storage: TokenStorage,
    private val clock: () -> Long,
    private val refresher: (refreshToken: String) -> RefreshResult,
    private val onRejected: () -> Unit = {},
) {
    private val lock = Any()
    @Volatile private var snap: Tokens? = storage.load()

    fun snapshot(): Tokens? = snap
    fun hasSession(): Boolean = snap?.let { it.refreshExp > clock() } == true

    fun save(t: Tokens) = synchronized(lock) { storage.save(t); snap = t }
    fun clear() = synchronized(lock) { storage.clear(); snap = null }

    /** Access để gắn vào request; sắp hết hạn thì làm mới trước. null = chưa đăng nhập hoặc phiên đã bị từ chối. */
    fun accessToken(): String? {
        val quick = snap ?: return null
        if (quick.accessExp - clock() > SKEW_MS) return quick.access
        synchronized(lock) {
            val t = snap ?: return null
            if (t.accessExp - clock() > SKEW_MS) return t.access   // luồng khác vừa làm mới
            return when (refreshLocked(t)) {
                is RefreshResult.Ok -> snap?.access
                RefreshResult.Rejected -> null
                RefreshResult.Unavailable -> t.access               // gửi thử; nếu 401 thì authenticator xử lý
            }
        }
    }

    /** Một request mang [failedAccess] bị 401. Làm mới (hoặc dùng bản luồng khác vừa làm mới) rồi cho thử lại. */
    fun refreshAfter401(failedAccess: String): Retry = synchronized(lock) {
        val t = snap ?: return Retry.GiveUp
        if (t.access != failedAccess) return Retry.With(t.access)
        when (refreshLocked(t)) {
            is RefreshResult.Ok -> snap?.let { Retry.With(it.access) } ?: Retry.GiveUp
            RefreshResult.Rejected -> Retry.GiveUp
            RefreshResult.Unavailable -> Retry.Unavailable
        }
    }

    private fun refreshLocked(t: Tokens): RefreshResult {
        if (t.refreshExp <= clock()) { rejectLocked(); return RefreshResult.Rejected }
        val r = refresher(t.refresh)
        when (r) {
            is RefreshResult.Ok -> { storage.save(r.tokens); snap = r.tokens }
            RefreshResult.Rejected -> rejectLocked()
            RefreshResult.Unavailable -> Unit
        }
        return r
    }

    private fun rejectLocked() { storage.clear(); snap = null; onRejected() }

    companion object {
        /** Làm mới sớm hơn hạn thật để request không đến server đúng lúc access vừa hết. */
        const val SKEW_MS = 30_000L
    }
}
