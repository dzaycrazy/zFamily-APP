package org.dzaycrazy.zfamily.next.domain.repo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.CallSignal
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.IceConfig
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.domain.model.SessionState

interface AuthRepository {
    val session: StateFlow<SessionState>
    /** Gọi một lần khi mở app: có token thì hỏi server xem còn hiệu lực không. */
    suspend fun restore()
    /** [remember] = giữ đăng nhập 90 ngày; không thì 7 ngày. */
    suspend fun login(account: String, password: String, remember: Boolean): LoginResult
    suspend fun logout()
    /** SSE trả 401 hoặc cuộc gọi API trả 401. */
    suspend fun sessionExpired()
}

/** Room là nguồn sự thật duy nhất: UI chỉ quan sát Flow, mạng chỉ ghi vào Room. */
interface ChatRepository {
    fun conversations(): Flow<List<Conv>>
    fun messages(cid: String): Flow<List<Msg>>
    fun pending(cid: String): Flow<List<PendingMsg>>
    fun hasMore(cid: String): Flow<Boolean>
    /** SSE đang nối (UI hiện "đang kết nối lại" khi false). */
    fun connected(): StateFlow<Boolean>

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
