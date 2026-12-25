package org.dzaycrazy.zfamily.next.domain.repo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.FriendLists
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.ProfileImage
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.model.SessionState

/** Hồ sơ của chính mình. */
interface ProfileRepository {
    suspend fun load(): Profile
    /** Hồ sơ của [user] như mình thấy (kể cả quan hệ bạn bè và chặn). */
    suspend fun user(user: String): UserProfile
    /** Chuỗi rỗng = xoá trường đó. */
    suspend fun save(displayName: String, pronouns: String, bio: String)
    /** [hex] dạng "#RRGGBB". Server xoá ảnh bìa khi đặt màu. */
    suspend fun setBannerColor(hex: String)
    /** Tải ảnh từ [uri] (content://) lên; trả đường dẫn ảnh mới. */
    suspend fun uploadImage(kind: ProfileImage, uri: String): String
    suspend fun removeImage(kind: ProfileImage)
}

/** Việc với bạn bè và mở đoạn chat riêng. */
interface FriendRepository {
    suspend fun act(action: FriendAction, user: String)
    /** Mở (hoặc lấy) đoạn chat riêng với [user]; trả id đoạn chat. */
    suspend fun openDm(user: String): String
    suspend fun search(query: String): List<Person>
    suspend fun suggestions(): List<Person>
    suspend fun lists(): FriendLists
    /** Tạo nhóm từ [members] (chỉ bạn bè); trả id nhóm. */
    suspend fun createGroup(name: String, members: List<String>): String
}

/** Thiết bị đang đăng nhập vào tài khoản (màn Thiết bị đăng nhập). */
interface DeviceRepository {
    suspend fun list(): List<Device>
    /** Đăng xuất một thiết bị khác; thiết bị đó mất phiên ngay và không làm mới được token. */
    suspend fun logout(id: String)
}

interface AuthRepository {
    val session: StateFlow<SessionState>
    /** Gọi một lần khi mở app: có token thì hỏi server xem còn hiệu lực không. */
    suspend fun restore()
    /** [remember] = giữ đăng nhập 90 ngày; không thì 7 ngày. */
    suspend fun login(account: String, password: String, remember: Boolean): LoginResult
    /** true = đăng ký đang mở, false = tạm khoá, null = không hỏi được máy chủ. */
    suspend fun registerEnabled(): Boolean?
    /** Tạo tài khoản rồi đăng nhập luôn (ghi nhớ 90 ngày). Lỗi đăng ký → [org.dzaycrazy.zfamily.next.domain.HttpError] với lời nhắn của server. */
    suspend fun register(username: String, email: String, password: String): LoginResult
    /** Gửi yêu cầu quên mật khẩu (server chỉ ghi nhận cho quản trị viên, không cho biết tài khoản có tồn tại). Lỗi → [org.dzaycrazy.zfamily.next.domain.HttpError] / [org.dzaycrazy.zfamily.next.domain.NetworkError]. */
    suspend fun forgotPassword(account: String)
    suspend fun logout()
    /** SSE trả 401 hoặc cuộc gọi API trả 401. */
    suspend fun sessionExpired()
}

/** Ngôn ngữ của màn mở app / đăng nhập / đăng ký / quên mật khẩu, chọn theo nước của người dùng (server tra IP, app chỉ nhận mã nước). */
interface AuthLangRepository {
    val lang: StateFlow<org.dzaycrazy.zfamily.next.domain.model.AuthLang>
    /** false cho tới khi biết ngôn ngữ: đã đọc bản nhớ từ lần trước, hoặc hỏi server xong / hết giờ. Màn mở app đợi cờ này để không nháy sai ngôn ngữ. */
    val settled: StateFlow<Boolean>
    /** Hỏi server nước của máy; thành công thì nhớ lại cho lần mở sau. Gọi nhiều lần được: đã có kết quả thì không hỏi lại. */
    suspend fun refresh()
}

/** Room là nguồn sự thật duy nhất: UI chỉ quan sát Flow, mạng chỉ ghi vào Room. */
interface ChatRepository {
    fun conversations(): Flow<List<Conv>>
    fun messages(cid: String): Flow<List<Msg>>
    fun pending(cid: String): Flow<List<PendingMsg>>
    fun hasMore(cid: String): Flow<Boolean>
    /** SSE đang nối (UI hiện "đang kết nối lại" khi false). */
    fun connected(): StateFlow<Boolean>
    /** v1.0.0.92: mốc đã xem của từng người trong đoạn (từ lần tải gần nhất và SSE). */
    fun seen(cid: String): Flow<Map<String, Long>>
    /** Trạng thái hoạt động theo tên đăng nhập: online, busy, dnd, offline. */
    fun presence(): StateFlow<Map<String, Presence>>

    /** Đoạn đang mở trên màn hình (null = không có): SSE nối lại thì đoạn này được tải lại. */
    fun setOpenChat(cid: String?)

    suspend fun refreshConversations()
    suspend fun refreshChat(cid: String)
    suspend fun loadOlder(cid: String)
    suspend fun markSeen(cid: String)

    /**
     * Đưa tin (chữ + các tệp đang ở bản nháp của đoạn này) vào hàng đợi bền rồi trả về NGAY; việc upload và gửi chạy nền,
     * mất mạng thì tự gửi lại khi nối lại. Tiến độ xem qua [pending] và [uploadProgress].
     */
    suspend fun enqueue(cid: String, text: String)
    /** Tin thoại vừa ghi xong ([voice] do `VoiceCapture.finish`). */
    suspend fun enqueueVoice(cid: String, voice: org.dzaycrazy.zfamily.next.domain.model.LocalMedia)
    /** Tiến độ upload của tin đang gửi: clientId → 0..1. */
    fun uploadProgress(): StateFlow<Map<String, Float>>
    suspend fun retry(clientId: String)
    suspend fun discard(clientId: String)
}

interface CallRepository {
    val events: SharedFlow<CallEvent>
    suspend fun ice(): IceConfig
    /** Trả callId. Ném HttpError khi bị chặn (403), bận (409) hoặc `busy`. */
    suspend fun start(cid: String, kind: CallKind): String
    suspend fun accept(callId: String)
    suspend fun decline(callId: String, busy: Boolean = false)
    suspend fun end(callId: String)
    suspend fun ping(callId: String)
    suspend fun signal(callId: String, signal: CallSignal)
}
