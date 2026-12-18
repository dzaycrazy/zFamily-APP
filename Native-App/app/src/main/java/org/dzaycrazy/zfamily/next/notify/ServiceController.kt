package org.dzaycrazy.zfamily.next.notify

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Bật dịch vụ nền khi đã đăng nhập và người dùng cho phép; tắt khi đăng xuất hoặc tắt trong Cài đặt. */
@Singleton
class ServiceController @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val auth: AuthRepository,
    private val store: SessionStore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(auth.session, store.keepAliveFlow) { s, keep -> s is SessionState.LoggedIn && keep }.collectLatest { on ->
                if (on) KeepAliveService.start(ctx) else KeepAliveService.stop(ctx)
            }
        }
    }
}
