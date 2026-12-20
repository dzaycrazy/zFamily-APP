package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.model.AuthLang
import org.dzaycrazy.zfamily.next.domain.repo.AuthLangRepository
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private const val ASK_MS = 2_500L

/**
 * Thứ tự: ngôn ngữ lần trước (hiện ngay) → nước của máy do server tra → ngôn ngữ của máy nếu server không biết nước hoặc không tới được.
 * Chạy ngầm lúc mở app và lúc vào màn đăng nhập, không hiện gì ra giao diện.
 */
@Singleton
class AuthLangRepositoryImpl @Inject constructor(
    private val remote: ZfRemote,
    private val store: SessionStore,
) : AuthLangRepository {
    private val state = MutableStateFlow(AuthLang.fromDevice(Locale.getDefault().language))
    private val ready = MutableStateFlow(false)
    private val lock = Mutex()
    private var answered = false

    override val lang: StateFlow<AuthLang> = state.asStateFlow()
    override val settled: StateFlow<Boolean> = ready.asStateFlow()

    override suspend fun refresh() {
        lock.withLock {
            if (answered) return
            val saved = AuthLang.fromCode(store.authLang())
            if (saved != null) {
                state.value = saved
                ready.value = true
            }
            val asked = withTimeoutOrNull(ASK_MS) { remote.locale() }
            val fromServer = asked?.let { AuthLang.fromServer(it.first, it.second) }
            if (fromServer != null) {
                answered = true
                state.value = fromServer
                store.setAuthLang(fromServer.code)
            }
            ready.value = true
        }
    }
}
