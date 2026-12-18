package org.dzaycrazy.zfamily.next.data.push

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.repo.CallRepositoryImpl
import org.dzaycrazy.zfamily.next.data.repo.ChatRepositoryImpl
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.model.CallEvent
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.IncomingCall
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PushEvent
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import org.dzaycrazy.zfamily.next.notify.AppVisibility
import org.dzaycrazy.zfamily.next.notify.KeepAliveService
import org.dzaycrazy.zfamily.next.notify.MissedLedger
import org.dzaycrazy.zfamily.next.notify.NotifyPolicy
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Biến một tin FCM thành đúng thứ app vẫn làm khi nhận cùng sự kiện qua SSE: cùng [NotifyPolicy], cùng [Notifier], cùng bus cuộc gọi
 * (nên cuộc gọi đổ chuông bằng [org.dzaycrazy.zfamily.next.notify.CallAlert] và có toàn màn hình, không phải thông báo dựng sẵn của Firebase).
 * Chạy được khi tiến trình vừa được FCM đánh thức và chưa có màn hình nào: chỉ đọc cục bộ (token + tên đã lưu), không gọi mạng.
 * Trùng với SSE (app đang sống) được chặn ở hạ nguồn: [org.dzaycrazy.zfamily.next.notify.AndroidNotifier] nhớ id tin đã báo,
 * [org.dzaycrazy.zfamily.next.call.CallManager] bỏ cuộc gọi đã có hoặc đã kết thúc.
 */
@Singleton
class PushHandler @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val tokens: TokenManager,
    private val store: SessionStore,
    private val chat: ChatRepositoryImpl,
    private val calls: CallRepositoryImpl,
    private val notifier: Notifier,
    private val missed: MissedLedger,
    @ApplicationScope private val scope: CoroutineScope,
) {
    suspend fun handle(data: Map<String, String>) {
        val ev = PushEvent.parse(data) ?: return
        val me = if (tokens.hasSession()) store.me() else null
        if (me == null || me != ev.uid) return // chưa đăng nhập, hoặc tin của tài khoản khác trên máy dùng chung
        when (ev) {
            is PushEvent.Message -> message(ev, me)
            is PushEvent.Call -> incoming(ev)
            is PushEvent.CallEnd -> calls.dispatch(if (ev.reason == "taken") CallEvent.Taken(ev.callId) else CallEvent.Ended(ev.callId, ev.reason.ifEmpty { null }))
            is PushEvent.Note -> {
                if (AppVisibility.foreground && ev.cid != null && ev.cid == chat.openChat) return
                notifier.note(ev.tag, ev.title, ev.body, ev.cid)
            }
        }
    }

    private fun message(ev: PushEvent.Message, me: String) {
        if (ev.missed && !missed.first(ev.cid)) return // "cuộc gọi nhỡ" đã báo từ lệnh tắt chuông
        val m = Msg(ev.mid, ev.cid, ev.from, ev.body, ev.time, deleted = false)
        if (!NotifyPolicy.shouldNotify(m, me, AppVisibility.foreground, chat.openChat)) return
        notifier.message(m, if (ev.group) ev.groupName.ifBlank { ev.title } else ev.title, ev.group)
    }

    private suspend fun incoming(ev: PushEvent.Call) {
        holdProcess()
        calls.dispatch(CallEvent.Incoming(IncomingCall(ev.callId, ev.cid, if (ev.video) CallKind.Video else CallKind.Voice, ev.title.ifBlank { ev.from })))
    }

    /**
     * Giữ tiến trình sống trong lúc đổ chuông: FCM ưu tiên cao được phép bật dịch vụ foreground, còn tiến trình vừa được đánh thức
     * sẽ bị thu hồi ngay khi onMessageReceived trả về nếu không có gì giữ. Người dùng đã tắt "giữ kết nối nền" thì dừng lại sau khi hết chuông.
     */
    private fun holdProcess() {
        KeepAliveService.start(ctx)
        scope.launch {
            delay(HOLD_MS)
            if (!store.keepAlive()) KeepAliveService.stop(ctx)
        }
    }

    private companion object { const val HOLD_MS = 70_000L }
}
