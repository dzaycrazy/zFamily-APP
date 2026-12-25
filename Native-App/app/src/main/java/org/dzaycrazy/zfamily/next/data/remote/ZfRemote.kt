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
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.FriendLists
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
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

/** [lastSeen]: mốc đã xem của từng người (server bỏ người đã tắt "đã xem"). */
data class MessagesPage(val messages: List<Msg>, val hasMore: Boolean?, val lastSeen: Map<String, Long>)
/** Danh sách đoạn chat, đường dẫn avatar (tên đăng nhập → url; rỗng = chưa có ảnh) và trạng thái hoạt động. */
data class ConvList(val convs: List<Conv>, val avatars: Map<String, String>, val presence: Map<String, Presence>)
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

    /** Đăng ký mở hay đang khoá (khoá vẫn nhận yêu cầu để quản trị viên duyệt). null nếu không hỏi được. */
    suspend fun registerEnabled(): Boolean? = try {
        exec { api.authConfig() }.okOrThrow().let { if (it["registerEnabled"] == null) null else it.bool("registerEnabled") }
    } catch (e: NetworkError) { null } catch (e: HttpError) { null }

    /** Nước của máy (server tra IP, chỉ trả mã nước và mã ngôn ngữ) → (cc, lang). null = không hỏi được hoặc server không biết nước. */
    suspend fun locale(): Pair<String, String>? = try {
        val j = exec { api.authLocale() }.okOrThrow()
        val cc = j.str("cc").orEmpty()
        if (cc.isBlank()) null else cc to j.str("lang").orEmpty()
    } catch (e: NetworkError) { null } catch (e: HttpError) { null }

    suspend fun forgotPassword(account: String) {
        exec { api.forgot(buildJsonObject { put("account", account) }) }.okOrThrow()
    }

    /** `client:"app"` → server tạo tài khoản mà không đặt cookie; app tự đăng nhập ngay sau đó. Lỗi → [HttpError] với lời nhắn và `errorCode` của server. */
    suspend fun register(username: String, email: String, password: String) {
        exec { api.register(buildJsonObject { put("username", username); put("email", email); put("password", password); put("client", "app") }) }.okOrThrow()
    }

    suspend fun logout() { runCatching { exec { api.logout(buildJsonObject { }) } } }

    /** Báo server token FCM của thiết bị này (gắn với phiên đăng nhập hiện tại). Trả true nếu server đã có khoá FCM để gửi. */
    suspend fun pushRegister(token: String, lang: String, preview: Boolean): Boolean =
        exec { api.pushRegister(buildJsonObject { put("token", token); put("lang", lang); put("preview", preview) }) }.okOrThrow().bool("enabled") == true
    suspend fun pushRemove(token: String) { exec { api.pushRemove(buildJsonObject { put("token", token) }) }.okOrThrow() }

    /** Các thiết bị đang đăng nhập (thiết bị này đứng đầu). Tuổi hoạt động tính theo `now` của server. */
    suspend fun devices(): List<Device> {
        val j = exec { api.sessions() }.okOrThrow()
        val now = j.lng("now")
        return j.arr("devices").orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> parseDevice(o, now) } }
    }

    /** Đăng xuất một thiết bị khác theo [id]. 404 (đã mất rồi, hoặc chính thiết bị này) coi như xong: danh sách tải lại sẽ cho thấy sự thật. */
    suspend fun logoutDevice(id: String) {
        val r = exec { api.sessionLogout(buildJsonObject { put("id", id) }) }
        if (r.code != 404) r.okOrThrow()
    }

    suspend fun profile(): Profile = parseProfile(exec { api.me() }.okOrThrow()) ?: throw HttpError(502, "Thiếu user")

    suspend fun userProfile(user: String): UserProfile =
        exec { api.userProfile(user) }.okOrThrow().obj("profile")?.let(::parseUserProfile) ?: throw HttpError(502, "Phản hồi không đọc được")

    /** Chuỗi rỗng = xoá trường đó (quy tắc của server). */
    suspend fun saveProfile(displayName: String, pronouns: String, bio: String) {
        exec { api.saveProfile(buildJsonObject { put("displayName", displayName); put("pronouns", pronouns); put("bio", bio) }) }.okOrThrow()
    }

    /** [hex] dạng "#RRGGBB". Đặt màu thì server xoá ảnh bìa (hai thứ loại trừ nhau). */
    suspend fun setBannerColor(hex: String) { exec { api.bannerColor(buildJsonObject { put("color", hex) }) }.okOrThrow() }

    /** Tải ảnh đại diện (`avatar`) hoặc bìa (`banner`) lên. Trả đường dẫn ảnh mới. */
    suspend fun uploadProfileImage(kind: String, body: okhttp3.RequestBody): String =
        exec { api.uploadProfileImage(kind, body) }.okOrThrow().str("url").orEmpty()

    suspend fun removeProfileImage(kind: String) { exec { api.removeProfileImage(kind) }.okOrThrow() }

    suspend fun friendAction(action: FriendAction, user: String) {
        val body = { key: String -> buildJsonObject { put(key, user) } }
        exec {
            when (action) {
                FriendAction.Request -> api.friendRequest(body("toUser"))
                FriendAction.Cancel -> api.friendCancel(body("toUser"))
                FriendAction.Accept -> api.friendAccept(body("fromUser"))
                FriendAction.Reject -> api.friendReject(body("fromUser"))
                FriendAction.Unfriend -> api.unfriend(user)
                FriendAction.Block -> api.friendBlock(body("user"))
                FriendAction.Unblock -> api.friendUnblock(body("user"))
            }
        }.okOrThrow()
    }

    /** Mở (hoặc lấy lại) đoạn chat 1-1 với [user]; trả id đoạn chat. */
    suspend fun openDm(user: String): String =
        exec { api.openDm(buildJsonObject { put("withUser", user) }) }.okOrThrow().obj("conversation")?.str("id") ?: throw HttpError(502, "Phản hồi không đọc được")

    /** Tìm theo tên đăng nhập (server khớp một phần, tối đa 15 kết quả, bỏ người đã chặn hai chiều hoặc tắt "cho phép tìm thấy"). */
    suspend fun searchPeople(q: String): List<Person> = parsePeople(exec { api.friendSearch(q) }.okOrThrow().arr("results"))

    suspend fun suggestions(): List<Person> = parsePeople(exec { api.friendSuggestions() }.okOrThrow().arr("suggestions"))

    suspend fun friendLists(): FriendLists {
        val j = exec { api.friendList() }.okOrThrow()
        return FriendLists(
            friends = parsePeople(j.arr("friends"), Relation.Friends),
            incoming = parsePeople(j.arr("incoming"), Relation.PendingIn),
            outgoing = parsePeople(j.arr("outgoing"), Relation.PendingOut),
        )
    }

    /** Tạo nhóm với [members] (chỉ bạn bè); trả id nhóm. */
    suspend fun createGroup(name: String, members: List<String>): String {
        val body = buildJsonObject {
            put("name", name)
            put("members", kotlinx.serialization.json.JsonArray(members.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }
        return exec { api.createGroup(body) }.okOrThrow().obj("conversation")?.str("id") ?: throw HttpError(502, "Phản hồi không đọc được")
    }

    suspend fun me(): String = exec { api.me() }.okOrThrow().str("user") ?: throw HttpError(502, "Thiếu user")

    /** Bảng tên → chuỗi, bỏ giá trị rỗng. */
    private fun strings(o: JsonObject?): Map<String, String> {
        val out = HashMap<String, String>()
        o?.forEach { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { out[k] = it } }
        return out
    }

    suspend fun conversations(): ConvList {
        val j = exec { api.conversations() }.okOrThrow()
        val convs = j.arr("conversations").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseConv) }
        val seen = j.obj("presenceSeen")
        val presence = strings(j.obj("presence")).mapValues { (user, status) -> Presence(status, seen?.lng(user) ?: 0) }
        return ConvList(convs, strings(j.obj("avatars")), presence)
    }

    suspend fun messages(cid: String, limit: Int, before: Long?): MessagesPage {
        val j = exec { api.messages(cid, limit, before) }.okOrThrow()
        val list = j.arr("messages").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseMsg) }
        val seen = HashMap<String, Long>()
        j.obj("lastSeen")?.let { o -> o.keys.forEach { seen[it] = o.lng(it) } }
        return MessagesPage(list, if (j["hasMore"] != null) j.bool("hasMore") else null, seen)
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
