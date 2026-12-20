package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.dzaycrazy.zfamily.next.data.local.ZfDatabase
import org.dzaycrazy.zfamily.next.data.media.AvatarStore
import org.dzaycrazy.zfamily.next.data.media.DraftStore
import org.dzaycrazy.zfamily.next.data.media.MediaStaging
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.data.remote.DeviceInfo
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.model.LogoutReason
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import org.dzaycrazy.zfamily.next.domain.repo.PushRegistry
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val remote: ZfRemote,
    private val tokens: TokenManager,
    private val device: DeviceInfo,
    private val store: SessionStore,
    private val db: ZfDatabase,
    private val notifier: Notifier,
    private val avatars: AvatarStore,
    private val staging: MediaStaging,
    private val drafts: DraftStore,
    private val push: PushRegistry,
) : AuthRepository {
    private val state = MutableStateFlow<SessionState>(SessionState.Unknown)
    override val session: StateFlow<SessionState> = state.asStateFlow()

    // Application và giao diện cùng gọi restore (tiến trình có thể được FCM / khởi động máy đánh thức mà chưa có màn hình nào): chỉ làm một lần.
    private val restoreLock = Mutex()

    override suspend fun restore() { restoreLock.withLock {
        if (state.value !is SessionState.Unknown) return@withLock
        if (!tokens.hasSession()) {
            // có token nhưng refresh đã quá hạn (bỏ app quá 7 hoặc 90 ngày): nói rõ lý do thay vì về đăng nhập im lặng
            if (tokens.snapshot() != null) wipe(LogoutReason.Expired) else state.value = SessionState.LoggedOut()
            return@withLock
        }
        val cached = store.me()
        try {
            val me = remote.me()
            store.setMe(me)
            state.value = SessionState.LoggedIn(me)
        } catch (e: HttpError) {
            if (e.code == 401) wipe(LogoutReason.Expired) else state.value = cached?.let { SessionState.LoggedIn(it) } ?: SessionState.LoggedOut()
        } catch (_: NetworkError) {
            // có phiên nhưng chưa gọi được server: vào app bằng dữ liệu đã lưu, SSE sẽ tự nối lại
            state.value = cached?.let { SessionState.LoggedIn(it) } ?: SessionState.LoggedOut()
        }
    } }

    override suspend fun login(account: String, password: String, remember: Boolean): LoginResult {
        val r = remote.login(account, password, remember, device)
        val t = r.tokens
        if (r.result !is LoginResult.Ok || t == null) return r.result
        tokens.save(t)
        val me = try { remote.me() } catch (e: Exception) { tokens.clear(); throw e }
        store.setMe(me)
        state.value = SessionState.LoggedIn(me)
        return LoginResult.Ok(me)
    }

    override suspend fun registerEnabled(): Boolean? = remote.registerEnabled()

    override suspend fun register(username: String, email: String, password: String): LoginResult {
        remote.register(username, email, password)
        return login(username, password, true)
    }

    override suspend fun forgotPassword(account: String) = remote.forgotPassword(account)

    override suspend fun logout() {
        push.forget(unregisterServer = true) // trước khi đăng xuất: cần còn quyền để báo server xoá token
        remote.logout()
        wipe(null)
    }

    override suspend fun sessionExpired() = wipe(LogoutReason.Expired)

    /** Xoá mọi thứ thuộc về tài khoản: token, tên, và bản sao tin nhắn/hàng đợi trong Room. */
    private suspend fun wipe(reason: LogoutReason?) {
        push.forget(unregisterServer = false)
        tokens.clear()
        store.clearAccount()
        withContext(Dispatchers.IO) { db.clearAllTables(); staging.sweep(emptySet(), graceMs = 0) }
        drafts.clearAll()
        avatars.clear()
        notifier.clearAll()
        state.value = SessionState.LoggedOut(reason)
    }
}
