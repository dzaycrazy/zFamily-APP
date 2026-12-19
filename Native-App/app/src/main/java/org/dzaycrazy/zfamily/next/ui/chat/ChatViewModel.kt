package org.dzaycrazy.zfamily.next.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.repo.VoiceCapture
import org.dzaycrazy.zfamily.next.domain.repo.VoiceState
import org.dzaycrazy.zfamily.next.domain.usecase.DraftMediaUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoadOlderUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.MarkSeenUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.ObserveConversationsUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.ObserveMessagesUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.OpenAttachmentUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.OpenChatUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.SendMessageUseCase
import javax.inject.Inject

/** Tệp đã tải xong, sẵn sàng mở bằng app khác. */
data class OpenFile(val uri: String, val mime: String)

data class ChatUi(
    val me: String = "",
    val conv: Conv? = null,
    /** Mới nhất ở đầu (danh sách vẽ đảo chiều: tin mới nằm dưới cùng, cuộn lên là tin cũ). */
    val newestFirst: List<ChatItem> = emptyList(),
    val hasMore: Boolean = false,
)

sealed interface ChatItem {
    val key: String
    data class Message(val m: Msg) : ChatItem { override val key get() = "m" + m.id }
    data class Pending(val p: PendingMsg) : ChatItem { override val key get() = "p" + p.clientId }
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    handle: SavedStateHandle,
    auth: AuthRepository,
    convsUc: ObserveConversationsUseCase,
    private val messagesUc: ObserveMessagesUseCase,
    private val opener: OpenChatUseCase,
    private val loader: LoadOlderUseCase,
    private val sender: SendMessageUseCase,
    private val markSeen: MarkSeenUseCase,
    private val files: OpenAttachmentUseCase,
    private val draftUc: DraftMediaUseCase,
    private val voice: VoiceCapture,
) : ViewModel() {
    val cid: String = checkNotNull(handle["cid"])
    private var olderJob: Job? = null

    val ui: StateFlow<ChatUi> = combine(
        auth.session,
        convsUc().map { l -> l.firstOrNull { it.id == cid } },
        messagesUc(cid),
        messagesUc.pending(cid),
        messagesUc.hasMore(cid),
    ) { session, conv, msgs, pending, more ->
        val items = pending.asReversed().map<PendingMsg, ChatItem> { ChatItem.Pending(it) } +
            msgs.asReversed().map<Msg, ChatItem> { ChatItem.Message(it) }
        ChatUi((session as? SessionState.LoggedIn)?.me.orEmpty(), conv, items, more)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUi())

    init {
        opener.setOpen(cid)
        viewModelScope.launch { opener(cid) }
        // Có tin mới của người khác khi đang mở thì báo đã xem
        viewModelScope.launch {
            messagesUc(cid).map { it.lastOrNull() }.distinctUntilChangedBy { it?.id }.collect { last ->
                if (last != null && last.from != ui.value.me && ui.value.me.isNotEmpty()) markSeen(cid)
            }
        }
    }

    fun loadOlder() {
        if (olderJob?.isActive == true || !ui.value.hasMore) return
        olderJob = viewModelScope.launch { runCatching { loader(cid) } }
    }

    /** Tệp đã chọn, chưa gửi: đã được chép vào bộ nhớ app và nhớ qua lần mở sau (kể cả khi app bị giết). */
    val draft: StateFlow<List<LocalMedia>> = draftUc.media(cid).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Đang chép tệp vừa chọn vào bản nháp (tệp lớn mất vài giây): chưa cho gửi. */
    val copying: StateFlow<Boolean> = draftUc.copying.map { cid in it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    val progress: StateFlow<Map<String, Float>> = sender.progress()
    private val _downloading = MutableStateFlow<Set<String>>(emptySet())
    val downloading: StateFlow<Set<String>> = _downloading
    private val _openFile = MutableSharedFlow<OpenFile>(extraBufferCapacity = 1)
    val openFile: SharedFlow<OpenFile> = _openFile

    // ---- ghi âm
    val voiceState: StateFlow<VoiceState> = voice.state
    fun voiceElapsedMs(): Long = voice.elapsedMs()
    /** Gọi sau khi đã có quyền micro. */
    fun startVoice() { if (!voice.start()) _notice.value = "Không mở được micro, có thể đang bận" else _notice.value = null }
    fun cancelVoice() = voice.cancel()
    /** Dừng ghi để nghe lại trước khi gửi. */
    fun stopVoice() { if (!voice.stop()) _notice.value = "Đoạn ghi âm quá ngắn" }
    fun voicePreviewPath(): String? = voice.previewPath()
    fun sendVoice() {
        val m = voice.finish()
        if (m == null) { _notice.value = "Đoạn ghi âm quá ngắn"; return }
        viewModelScope.launch { sender.sendVoice(cid, m) }
    }

    fun addPicks(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch { _notice.value = draftUc.add(cid, uris) }
    }
    /** Ảnh/video vừa chụp: chép vào bản nháp rồi xoá tệp tạm của máy ảnh ([path]). */
    fun addCaptured(uri: String, path: String) {
        viewModelScope.launch {
            try { _notice.value = draftUc.add(cid, listOf(uri)) } finally { java.io.File(path).delete() }
        }
    }
    fun removePick(i: Int) { viewModelScope.launch { draftUc.remove(cid, i) } }
    fun dismissNotice() { _notice.value = null }
    fun reportNotice(t: String) { _notice.value = t }

    /** Xếp tin (chữ + tệp ở bản nháp) vào hàng đợi rồi trả về ngay; upload chạy nền. [onQueued] để UI xoá ô soạn. */
    fun send(text: String, onQueued: () -> Unit) {
        viewModelScope.launch {
            try {
                sender(cid, text)
                _notice.value = null
                onQueued()
            } catch (e: HttpError) {
                _notice.value = e.message
            } catch (e: java.io.IOException) {
                _notice.value = "Không đọc được tệp đã chọn"
            }
        }
    }

    fun open(a: Attachment) {
        if (a.id in _downloading.value) return
        _downloading.value += a.id
        viewModelScope.launch {
            try {
                _openFile.emit(OpenFile(files(a), a.mime))
            } catch (e: HttpError) {
                _notice.value = e.message
            } catch (e: NetworkError) {
                _notice.value = "Không tải được tệp, kiểm tra mạng"
            } finally {
                _downloading.value -= a.id
            }
        }
    }
    fun retry(clientId: String) { viewModelScope.launch { sender.retry(clientId) } }
    fun discard(clientId: String) { viewModelScope.launch { sender.discard(clientId) } }

    override fun onCleared() { opener.setOpen(null); voice.cancel() }
}
