package org.dzaycrazy.zfamily.next.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.call.CallManager
import org.dzaycrazy.zfamily.next.data.prefs.SessionStore
import org.dzaycrazy.zfamily.next.data.auth.TokenManager
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.repo.ChatRepository
import javax.inject.Inject

/** Nút trong thông báo tin nhắn: trả lời nhập sẵn và đánh dấu đã đọc. Việc làm thật nằm ở repository, receiver chỉ chuyển tiếp. */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var chat: ChatRepository
    @Inject lateinit var notifier: AndroidNotifier
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val cid = intent.getStringExtra(Actions.EXTRA_CID) ?: return
        val pending = goAsync()
        when (intent.action) {
            Actions.REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Actions.EXTRA_REPLY)?.toString()?.trim().orEmpty()
                if (text.isEmpty()) { pending.finish(); return }
                notifier.appendOwnReply(cid, text)
                scope.launch {
                    try { chat.enqueue(cid, text) } finally { pending.finish() }
                }
            }
            Actions.MARK_READ -> scope.launch {
                try { runCatching { chat.markSeen(cid) }; notifier.clearConversation(cid) } finally { pending.finish() }
            }
            else -> pending.finish()
        }
    }
}

/** Nút Từ chối / Kết thúc trong thông báo cuộc gọi. */
@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {
    @Inject lateinit var calls: CallManager
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    Actions.DECLINE_CALL -> calls.decline()
                    Actions.HANG_UP -> calls.hangUp()
                }
            } finally { pending.finish() }
        }
    }
}

/** Mở máy / cập nhật app xong thì dựng lại dịch vụ nền nếu còn phiên đăng nhập và người dùng chưa tắt. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var tokens: TokenManager
    @Inject lateinit var store: SessionStore
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        scope.launch {
            try {
                if (tokens.hasSession() && store.keepAlive()) KeepAliveService.start(context)
            } finally { pending.finish() }
        }
    }
}
