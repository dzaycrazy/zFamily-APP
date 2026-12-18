package org.dzaycrazy.zfamily.next.data.remote

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.dzaycrazy.zfamily.next.data.auth.HttpRefresher
import org.dzaycrazy.zfamily.next.data.auth.Tokens
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import org.dzaycrazy.zfamily.next.data.media.FinishResult
import org.dzaycrazy.zfamily.next.data.media.UploadStatus
import org.dzaycrazy.zfamily.next.data.media.UploadTransport
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.model.Msg
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Thông tin máy báo lên lúc đăng nhập để Cài đặt → Phiên & thiết bị hiện đúng tên thiết bị. */
data class DeviceInfo(val model: String, val os: String, val run: String)

/** Kết quả đăng nhập; [tokens] có khi [result] là Ok. */
class LoginOutcome(val result: LoginResult, val user: String? = null, val tokens: Tokens? = null)

data class MessagesPage(val messages: List<Msg>, val hasMore: Boolean?)
/** Danh sách đoạn chat + đường dẫn avatar (tên đăng nhập → url; rỗng = chưa có ảnh). */
data class ConvList(val convs: List<Conv>, val avatars: Map<String, String>)
data class SendOk(val messages: List<Msg>, val duplicate: Boolean)

/** Mặt tiền trên [ZfApi]: đổi lỗi mạng thành [NetworkError], lỗi server thành [HttpError], thân JSON thành mô hình miền. */
@Singleton
class ZfRemote @Inject constructor(private val api: ZfApi) : UploadTransport {

    private class Resp(val code: Int, val json: JsonObject?)

    private suspend fun exec(f: suspend () -> Response<JsonObject>): Resp = try {
        val r = f()
        val j = if (r.isSuccessful) r.body() else r.errorBody()?.string()?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        Resp(r.code(), j)
    } catch (e: IOException) {
        throw NetworkError(e)
    } catch (e: SerializationException) {
        throw HttpError(502, "Phản hồi không đọc được")
    }

    /** 2xx và (không có `ok` hoặc ok=true) → json; còn lại ném [HttpError] với lời nhắn của server. */
    private fun Resp.okOrThrow(): JsonObject {
        val j = json
        if (code in 200..299 && j != null && (j["ok"] == null || j.bool("ok"))) return j
        throw HttpError(code, j?.str("message") ?: "Lỗi $code", j?.str("code"))
    }

    /** `client:"app"` → server trả cặp token (không đặt cookie). `remember` = giữ đăng nhập 90 ngày thay vì 7 ngày. */
    suspend fun login(account: String, password: String, remember: Boolean, device: DeviceInfo): LoginOutcome {
        val r = exec {
            api.login(buildJsonObject {
                put("account", account); put("password", password); put("client", "app"); put("remember", remember)
                put("device", buildJsonObject { put("model", device.model); put("os", device.os); put("run", device.run) })
            })
        }
        val j = r.json
        val t = j?.get("token") as? JsonObject
        return when {
            r.code == 200 && j?.bool("ok") == true && t != null ->
                LoginOutcome(LoginResult.Ok(j.str("user") ?: ""), j.str("user"), HttpRefresher.parseTokens(t))
            j?.bool("needPasskey") == true -> LoginOutcome(LoginResult.NeedPasskey)
            else -> LoginOutcome(LoginResult.Fail(j?.str("code"), j?.str("message") ?: "Lỗi ${r.code}"))
        }
    }

    suspend fun logout() { runCatching { exec { api.logout(buildJsonObject { }) } } }

    /** Báo server token FCM của thiết bị này (gắn với phiên đăng nhập hiện tại). Trả true nếu server đã có khoá FCM để gửi. */
    suspend fun pushRegister(token: String, lang: String, preview: Boolean): Boolean =
        exec { api.pushRegister(buildJsonObject { put("token", token); put("lang", lang); put("preview", preview) }) }.okOrThrow().bool("enabled") == true
    suspend fun pushRemove(token: String) { exec { api.pushRemove(buildJsonObject { put("token", token) }) }.okOrThrow() }

    suspend fun me(): String = exec { api.me() }.okOrThrow().str("user") ?: throw HttpError(502, "Thiếu user")

    suspend fun conversations(): ConvList {
        val j = exec { api.conversations() }.okOrThrow()
        val convs = j.arr("conversations").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseConv) }
        val av = HashMap<String, String>()
        j.obj("avatars")?.forEach { (u, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { av[u] = it } }
        return ConvList(convs, av)
    }

    suspend fun messages(cid: String, limit: Int, before: Long?): MessagesPage {
        val j = exec { api.messages(cid, limit, before) }.okOrThrow()
        val list = j.arr("messages").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseMsg) }
        return MessagesPage(list, if (j["hasMore"] != null) j.bool("hasMore") else null)
    }

    /**
     * Gửi lại với cùng [clientId] là an toàn: server trả duplicate=true, không tạo tin trùng.
     * [attachments] là các món đã upload xong (loại + id); tối đa 10 món, server chỉ nhận món của chính người gửi.
     */
    suspend fun send(cid: String, text: String, clientId: String, attachments: List<Pair<AttKind, String>> = emptyList(), voice: Pair<String, Int>? = null): SendOk {
        val j = exec {
            api.send(buildJsonObject {
                put("conversationId", cid); put("text", text); put("clientId", clientId)
                if (voice != null) { put("voiceId", voice.first); put("voiceDuration", voice.second) }
                if (attachments.isNotEmpty()) put("attachments", buildJsonArray {
                    attachments.forEach { (k, id) -> add(buildJsonObject { put("k", k.wire); put("id", id) }) }
                })
            })
        }.okOrThrow()
        return SendOk(j.arr("messages").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseMsg) }, j.bool("duplicate"))
    }

    // ---- upload chia khối ----
    override suspend fun uploadStatus(key: String): UploadStatus {
        val j = exec { api.uploadStatus(key) }.okOrThrow()
        val parts = HashMap<Int, Long>()
        j.arr("parts").orEmpty().forEach { p -> (p as? JsonObject)?.let { parts[it.lng("i").toInt()] = it.lng("size") } }
        val job = j.obj("job")
        return UploadStatus(parts, job?.str("state"), job?.str("id"), job?.str("message"))
    }

    override suspend fun uploadPart(kind: AttKind, key: String, index: Int, count: Int, bytes: ByteArray) {
        exec { api.uploadPart(kind.wire, key, index, count, bytes.toRequestBody("application/octet-stream".toMediaType())) }.okOrThrow()
    }

    override suspend fun uploadVoice(bytes: ByteArray, mime: String, durationSec: Int): String {
        val j = exec {
            api.uploadVoice(buildJsonObject {
                put("data", java.util.Base64.getEncoder().encodeToString(bytes)); put("mime", mime); put("duration", durationSec)
            })
        }.okOrThrow()
        return j.str("voiceId") ?: throw HttpError(502, "Server không trả voiceId")
    }

    override suspend fun uploadFinish(key: String, count: Int, kind: AttKind, name: String, mime: String, durationSec: Int): FinishResult {
        val r = exec {
            api.uploadFinish(buildJsonObject {
                put("u", key); put("n", count); put("k", kind.wire); put("name", name); put("mime", mime)
                if (durationSec > 0) put("duration", durationSec)
            })
        }
        val j = r.json
        val missing = j?.arr("missing").orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
        if (r.code == 400 && missing.isNotEmpty()) return FinishResult("missing", null, j?.str("message"), missing)
        val ok = r.okOrThrow()
        return FinishResult(ok.str("state") ?: "run", ok.str("id"), ok.str("message"))
    }

    /** Huỷ lượt upload dở (dọn khối trên server). Lỗi bỏ qua: server tự dọn khối cũ. */
    suspend fun uploadCancel(key: String) { runCatching { exec { api.uploadCancel(key) } } }

    suspend fun seen(cid: String) { exec { api.seen(buildJsonObject { put("conversationId", cid) }) }.okOrThrow() }

    // ---- cuộc gọi ----
    suspend fun callIce(): IceConfig = parseIce(exec { api.callIce() }.okOrThrow())

    suspend fun callStart(cid: String, kind: CallKind): String {
        val r = exec { api.callStart(buildJsonObject { put("conversationId", cid); put("type", kind.wire) }) }
        val j = r.json
        if (j?.bool("busy") == true) throw HttpError(409, "Người kia đang bận", "busy")
        return r.okOrThrow().str("callId") ?: throw HttpError(502, "Thiếu callId")
    }

    private suspend fun callSimple(f: suspend (JsonObject) -> Response<JsonObject>, id: String) {
        exec { f(buildJsonObject { put("callId", id) }) }.okOrThrow()
    }

    suspend fun callAccept(id: String) = callSimple(api::callAccept, id)
    suspend fun callEnd(id: String) = callSimple(api::callEnd, id)
    suspend fun callPing(id: String) = callSimple(api::callPing, id)

    suspend fun callDecline(id: String, busy: Boolean) {
        exec { api.callDecline(buildJsonObject { put("callId", id); if (busy) put("busy", true) }) }.okOrThrow()
    }

    suspend fun callSignal(id: String, s: CallSignal) {
        val signal = buildJsonObject {
            when (s) {
                is CallSignal.Description -> {
                    put("type", s.type)
                    put("payload", buildJsonObject { put("type", s.type); put("sdp", s.sdp) })
                }
                is CallSignal.Candidate -> {
                    put("type", "candidate")
                    put("payload", buildJsonObject {
                        put("candidate", s.candidate)
                        put("sdpMid", s.sdpMid)
                        put("sdpMLineIndex", s.sdpMLineIndex)
                    })
                }
            }
        }
        exec { api.callSignal(buildJsonObject { put("callId", id); put("signal", signal) }) }.okOrThrow()
    }
}
