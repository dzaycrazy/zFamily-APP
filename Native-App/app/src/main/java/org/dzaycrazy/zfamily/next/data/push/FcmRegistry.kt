package org.dzaycrazy.zfamily.next.data.push

import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.PushRegistry
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Đăng ký thiết bị với server để nhận tin FCM khi app đã tắt.
 *  - Đăng nhập xong (hoặc mở app đã đăng nhập): lấy token Firebase rồi báo server. Token và tài khoản không đổi thì chỉ báo lại sau [REFRESH_MS],
 *    để server biết thiết bị còn sống.
 *  - Firebase đổi token ([onNewToken]): báo lại ngay.
 *  - Lỗi mạng hoặc máy không có Google Play Services: thử lại vài lần giãn cách rồi thôi; lần mở app sau sẽ thử tiếp. Không có token thì app vẫn
 *    chạy như trước (SSE), chỉ không có tin đẩy khi app bị tắt.
 *  - Đăng xuất: [forget] báo server xoá token và xoá token cục bộ; server cũng tự xoá token khi phiên đăng nhập của thiết bị bị huỷ.
 */
@Singleton
class FcmRegistry @Inject constructor(
    private val remote: ZfRemote,
    private val store: SessionStore,
    private val tokens: TokenManager,
    @ApplicationScope private val scope: CoroutineScope,
) : PushRegistry {

    /** [session] truyền vào (không tự tiêm AuthRepository) vì AuthRepositoryImpl cần PushRegistry để quên token khi đăng xuất: tránh vòng phụ thuộc. */
    fun start(session: StateFlow<SessionState>) {
        scope.launch {
            session.collectLatest { s ->
                if (s is SessionState.LoggedIn) retrying(s.me)
            }
        }
    }

    private suspend fun retrying(me: String) {
        for (wait in RETRY_MS) {
            delay(wait)
            if (runCatching { sync(me) }.isSuccess) return
        }
    }

    /** Token Firebase của lần gọi này, hoặc null nếu máy không cấp được (không có Play Services, chưa cấu hình Firebase). */
    private suspend fun currentToken(): String? = runCatching {
        suspendCancellableCoroutine<String?> { c ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t -> c.resume(if (t.isSuccessful) t.result else null) }
        }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    private suspend fun sync(me: String) {
        val token = currentToken() ?: throw IllegalStateException("Chưa có token Firebase")
        register(me, token, force = false)
    }

    private suspend fun register(me: String, token: String, force: Boolean) {
        val last = store.pushReg()
        val now = System.currentTimeMillis()
        if (!force && last != null && last.user == me && last.token == token && now - last.at < REFRESH_MS) return
        remote.pushRegister(token, Locale.getDefault().language.ifEmpty { "vi" }, preview = true)
        store.setPushReg(SessionStore.PushReg(me, token, now))
    }

    /** Firebase cấp token mới (cài lại, xoá dữ liệu, đến hạn đổi). Chưa đăng nhập thì để lần đăng nhập sau báo. */
    fun onNewToken(token: String) {
        scope.launch {
            val me = (if (tokens.hasSession()) store.me() else null) ?: return@launch
            try { register(me, token, force = true) }
            catch (e: HttpError) { if (e.code == 401) return@launch /* đăng nhập lại sẽ báo */ else retrying(me) }
            catch (_: Exception) { retrying(me) }
        }
    }

    override suspend fun forget(unregisterServer: Boolean) {
        val reg = store.pushReg()
        if (unregisterServer && reg != null) runCatching { remote.pushRemove(reg.token) }
        store.clearPushReg()
        // token cũ bị vô hiệu ở phía Firebase: lần đăng nhập sau (có thể tài khoản khác) nhận token mới
        runCatching { suspendCancellableCoroutine<Unit> { c -> FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { c.resume(Unit) } } }
    }

    private companion object {
        val RETRY_MS = longArrayOf(0L, 30_000L, 120_000L, 600_000L)
        const val REFRESH_MS = 12L * 60 * 60 * 1000
    }
}
