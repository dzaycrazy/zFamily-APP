package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.remote.EventStream
import org.dzaycrazy.zfamily.next.data.remote.StreamItem
import org.dzaycrazy.zfamily.next.data.remote.lng
import org.dzaycrazy.zfamily.next.data.remote.obj
import org.dzaycrazy.zfamily.next.data.remote.parseIncoming
import org.dzaycrazy.zfamily.next.data.remote.parseMsg
import org.dzaycrazy.zfamily.next.data.remote.parseSignal
import org.dzaycrazy.zfamily.next.data.remote.str
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.di.ServerUrl
import org.dzaycrazy.zfamily.next.di.StreamClient
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import org.dzaycrazy.zfamily.next.notify.AppVisibility
import org.dzaycrazy.zfamily.next.notify.NotifyPolicy
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Nối SSE khi đã đăng nhập và đổ sự kiện vào Room / bus cuộc gọi. SSE không có id và không phát lại,
 * nên mỗi lần nối (hoặc nối lại) phải tải lại danh sách, đoạn đang mở và xả hàng đợi gửi.
 */
@Singleton
class SyncManager @Inject constructor(
    private val auth: AuthRepository,
    private val chat: ChatRepositoryImpl,
    private val calls: CallRepositoryImpl,
    private val store: SessionStore,
    private val notifier: Notifier,
    @StreamClient private val http: OkHttpClient,
    @ServerUrl private val baseUrl: String,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val convRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun start() {
        scope.launch {
            auth.session.collectLatest { s ->
                if (s is SessionState.LoggedIn) run() else chat.setConnected(false)
            }
        }
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private suspend fun run() {
        val me = (auth.session.value as? SessionState.LoggedIn)?.me.orEmpty()
        // gộp loạt sự kiện dồn dập thành một lần tải lại
        runCatching { chat.sweepStaging() }
        val j1 = scope.launch { convRefresh.debounce(250).collect { runCatching { chat.refreshConversations() } } }
        try {
            EventStream(http, baseUrl, store.installId()).items().collect { item ->
                when (item) {
                    StreamItem.Connected -> {
                        chat.setConnected(true)
                        convRefresh.tryEmit(Unit)
                        chat.openChat?.let { cid -> scope.launch { runCatching { chat.refreshChat(cid) } } }
                        chat.drainOutbox()
                    }
                    StreamItem.Disconnected -> chat.setConnected(false)
                    StreamItem.AuthLost -> { chat.setConnected(false); auth.sessionExpired() }
                    is StreamItem.Data -> onEvent(item.json, me)
                }
            }
        } finally {
            j1.cancel()
        }
    }

    /** Chỉ tin sống (`message`) mới báo; tin tải lại sau khi nối lại không đi qua đây nên không báo lại tin cũ. */
    private suspend fun notifyIfNeeded(m: Msg, me: String) {
        if (!NotifyPolicy.shouldNotify(m, me, AppVisibility.foreground, chat.openChat)) return
        // đoạn mới tinh chưa có trong Room: tải danh sách một lần để lấy tên
        val conv = chat.conversation(m.conversationId) ?: run {
            runCatching { chat.refreshConversations() }
            chat.conversation(m.conversationId)
        }
        notifier.message(m, conv?.name ?: m.from, conv?.kind == "group")
    }

    private suspend fun onEvent(raw: String, me: String) {
        val o: JsonObject = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        when (o.str("type")) {
            "message" -> {
                val m = o.obj("message")?.let(::parseMsg) ?: return
                chat.applyMessage(m)
                convRefresh.tryEmit(Unit)
                notifyIfNeeded(m, me)
            }
            "message_update" -> {
                val m = o.obj("message")?.let(::parseMsg) ?: return
                chat.applyMessage(m)
                convRefresh.tryEmit(Unit)
            }
            "message_hidden" -> o.str("id")?.let { chat.hideMessage(it) }
            "seen" -> {
                val cid = o.str("conversationId")
                val user = o.str("user")
                if (cid != null && user != null) chat.applySeen(cid, user, o.lng("time"))
                convRefresh.tryEmit(Unit)
            }
            "presence" -> {
                val user = o.str("user")
                val status = o.str("status")
                if (user != null && status != null) chat.applyPresence(user, Presence(status, o.lng("seen")))
            }
            "conversation_new", "conversation_update" -> convRefresh.tryEmit(Unit)
            "conversation_removed" -> o.str("conversationId")?.let { chat.removeConversation(it) }
            "call_incoming" -> parseIncoming(o)?.takeIf { it.from != me }?.let { calls.dispatch(CallEvent.Incoming(it)) }
            "call_accepted" -> o.str("callId")?.let { calls.dispatch(CallEvent.Accepted(it)) }
            "call_signal" -> {
                val id = o.str("callId")
                val sig = parseSignal(o.obj("signal"))
                if (id != null && sig != null) calls.dispatch(CallEvent.Signal(id, sig))
            }
            "call_ended" -> o.str("callId")?.let { calls.dispatch(CallEvent.Ended(it, o.str("reason"))) }
            "call_taken" -> calls.dispatch(CallEvent.Taken(o.str("callId")))
            "call_peer_suspended" -> calls.dispatch(CallEvent.PeerSuspended(o.str("callId")))
            "call_peer_resumed" -> calls.dispatch(CallEvent.PeerResumed(o.str("callId")))
            else -> Unit // loại chưa hỗ trợ (hồ sơ, feed, story…): bỏ qua, theo Docs/API.md
        }
    }
}
