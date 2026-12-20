package org.dzaycrazy.zfamily.next.ui.web

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.dzaycrazy.zfamily.next.data.auth.Retry
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.di.ServerUrl
import org.dzaycrazy.zfamily.next.domain.usecase.LogoutUseCase
import org.dzaycrazy.zfamily.next.ui.NavRequests
import javax.inject.Inject

/** Kết quả khi web bị đẩy về /login mà người dùng không bấm Đăng xuất. */
enum class Recovery { Recovered, SessionLost, Offline }

/**
 * Cầu nối giữa phiên token của app và cookie của WebView.
 * Server nhận access token (64 hex) ở cả header Bearer lẫn cookie `zf_session`, nên WebView dùng đúng access token của app làm cookie.
 * Access chỉ sống 15 phút: [syncCookie] chạy định kỳ khi màn đang mở, TokenManager tự làm mới khi còn dưới 30 giây.
 */
@HiltViewModel
class WebShellViewModel @Inject constructor(
    private val tokens: TokenManager,
    private val logoutUc: LogoutUseCase,
    @ServerUrl val serverUrl: String,
    val requests: NavRequests,
) : ViewModel() {

    val origin: String = serverUrl.trimEnd('/')

    /** Đặt cookie từ access hiện tại (làm mới trước nếu sắp hết). false = không có phiên. */
    suspend fun syncCookie(): Boolean {
        val access = withContext(Dispatchers.IO) { tokens.accessToken() } ?: return false
        // Max-Age ngắn: nếu vòng đồng bộ dừng thì cookie tự chết cùng access, không để sót token cũ.
        CookieManager.getInstance().setCookie(origin, "$COOKIE=$access; Path=/; Max-Age=$COOKIE_TTL_S; Secure; HttpOnly; SameSite=Strict")
        CookieManager.getInstance().flush()
        return true
    }

    /** Web bị đẩy về /login: thử làm mới phiên bằng refresh token trước khi coi là mất phiên. */
    suspend fun recover(): Recovery = withContext(Dispatchers.IO) {
        val failed = tokens.snapshot()?.access ?: return@withContext Recovery.SessionLost
        when (tokens.refreshAfter401(failed)) {
            is Retry.With -> if (syncCookie()) Recovery.Recovered else Recovery.SessionLost
            Retry.GiveUp -> Recovery.SessionLost
            Retry.Unavailable -> Recovery.Offline
        }
    }

    /** Người dùng bấm Đăng xuất trong web: huỷ thiết bị này bằng đường của app (Bearer), không chỉ xoá cookie. */
    fun logout() {
        viewModelScope.launch {
            runCatching { logoutUc() }
            clearCookie()
        }
    }

    fun clearCookie() {
        CookieManager.getInstance().setCookie(origin, "$COOKIE=; Path=/; Max-Age=0; Secure; HttpOnly; SameSite=Strict")
        CookieManager.getInstance().flush()
    }

    private companion object {
        const val COOKIE = "zf_session"
        const val COOKIE_TTL_S = 1800
    }
}
