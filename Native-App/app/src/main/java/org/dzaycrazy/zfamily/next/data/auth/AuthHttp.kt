package org.dzaycrazy.zfamily.next.data.auth

import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException

private val NO_AUTH = setOf("/api/login", "/api/register", "/api/auth/refresh")

/** Gắn `Authorization: Bearer <access>` (làm mới trước nếu access sắp hết). Không gắn cho đăng nhập/đăng ký/làm mới. */
class AuthInterceptor(private val tokens: TokenManager) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (req.header("Authorization") != null || req.url.encodedPath in NO_AUTH) return chain.proceed(req)
        val access = tokens.accessToken() ?: return chain.proceed(req)
        return chain.proceed(req.withBearer(access))
    }
}

/** Gặp 401 thì làm mới một lần rồi gửi lại. Lỗi tạm khi làm mới được ném thành IOException để tầng trên coi là mất mạng chứ không phải hết phiên. */
class TokenAuthenticator(private val tokens: TokenManager) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val failed = response.request.header("Authorization")?.removePrefix("Bearer ") ?: return null
        if (response.priorResponse?.code == 401) return null   // đã thử lại một lần
        return when (val r = tokens.refreshAfter401(failed)) {
            is Retry.With -> response.request.withBearer(r.access)
            Retry.GiveUp -> null
            Retry.Unavailable -> throw IOException("Chưa làm mới được phiên")
        }
    }
}

private fun Request.withBearer(access: String): Request = newBuilder().header("Authorization", "Bearer $access").build()
