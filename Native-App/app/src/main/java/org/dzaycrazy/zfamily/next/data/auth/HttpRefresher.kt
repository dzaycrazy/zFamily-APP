package org.dzaycrazy.zfamily.next.data.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Gọi `POST /api/auth/refresh`. Dùng OkHttpClient RIÊNG, không có interceptor/authenticator, để làm mới không gọi đệ quy chính nó.
 * Chỉ 401 mới là "bị từ chối"; mọi lỗi khác (mất mạng, 429, 5xx, thân lạ) là "chưa biết" để app không tự đăng xuất oan.
 */
class HttpRefresher(private val client: OkHttpClient, baseUrl: String) : (String) -> RefreshResult {
    private val url = baseUrl.trimEnd('/') + "/api/auth/refresh"

    override fun invoke(refreshToken: String): RefreshResult = try {
        val body = buildJsonObject { put("refreshToken", refreshToken) }.toString().toRequestBody("application/json".toMediaType())
        client.newCall(Request.Builder().url(url).post(body).build()).execute().use { parse(it.code, it.body?.string()) }
    } catch (_: IOException) {
        RefreshResult.Unavailable
    }

    companion object {
        fun parse(code: Int, body: String?): RefreshResult {
            if (code == 401) return RefreshResult.Rejected
            if (code != 200) return RefreshResult.Unavailable
            return try {
                val root = Json.parseToJsonElement(body ?: return RefreshResult.Unavailable).jsonObject
                if (root["ok"]?.jsonPrimitive?.boolean != true) RefreshResult.Unavailable
                else RefreshResult.Ok(parseTokens(root.getValue("token").jsonObject))
            } catch (_: Exception) {
                RefreshResult.Unavailable
            }
        }

        /** Hạn do server tính; đổi sang đồng hồ máy bằng độ lệch (`now` của server − giờ máy) để máy lệch giờ vẫn làm mới đúng lúc. */
        fun parseTokens(t: JsonObject, localNow: Long = System.currentTimeMillis()): Tokens {
            val skew = (t["now"]?.jsonPrimitive?.long ?: localNow) - localNow
            return Tokens(
                access = t.getValue("access").jsonPrimitive.content, accessExp = t.getValue("accessExpiresAt").jsonPrimitive.long - skew,
                refresh = t.getValue("refresh").jsonPrimitive.content, refreshExp = t.getValue("refreshExpiresAt").jsonPrimitive.long - skew,
                remember = t["remember"]?.jsonPrimitive?.boolean ?: false,
            )
        }
    }
}
