package org.dzaycrazy.zfamily.next.notify

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import dagger.hilt.android.qualifiers.ApplicationContext
import org.dzaycrazy.zfamily.next.MainActivity
import org.dzaycrazy.zfamily.next.R
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thông báo tin nhắn dạng MessagingStyle: mỗi đoạn chat một thông báo, gom tối đa [MAX_LINES] dòng gần nhất.
 * Có hai nút: Trả lời (nhập thẳng trong thông báo, đi qua hàng đợi gửi bền) và Đã đọc.
 * Lịch sử dòng chỉ nằm trong RAM: app bị hệ thống giết thì thông báo đã hiện vẫn còn nhưng dòng mới sẽ bắt đầu lại từ một dòng.
 */
@Singleton
class AndroidNotifier @Inject constructor(@ApplicationContext private val ctx: Context) : Notifier {
    private class Line(val text: String, val time: Long, val sender: String?)

    private val lines = HashMap<String, ArrayDeque<Line>>()
    private val titles = HashMap<String, String>()
    private val groups = HashMap<String, Boolean>()
    private val seenIds = LinkedHashSet<String>()

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    @Synchronized
    override fun message(msg: Msg, title: String, group: Boolean) {
        // SSE có thể giao lại cùng một tin (nối lại / nhiều tab): mỗi id chỉ báo một lần
        if (!seenIds.add(msg.id)) return
        if (seenIds.size > 500) seenIds.remove(seenIds.first())
        val text = NotifyPolicy.preview(msg)
        if (text.isEmpty()) return
        val q = lines.getOrPut(msg.conversationId) { ArrayDeque() }
        q.addLast(Line(text, msg.time.takeIf { it > 0 } ?: System.currentTimeMillis(), msg.from))
        while (q.size > MAX_LINES) q.removeFirst()
        titles[msg.conversationId] = title
        groups[msg.conversationId] = group
        post(msg.conversationId, alertOnce = false)
    }

    @Synchronized
    override fun note(tag: String, title: String, body: String, cid: String?) {
        if (!canPost()) return
        val id = Actions.ID_NOTE_BASE + (tag.hashCode() and 0x0FFFFFFF) % 100_000
        val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (cid != null) intent.setAction(Actions.OPEN_CHAT).putExtra(Actions.EXTRA_CID, cid)
        val open = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, Actions.CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    /** Thêm câu trả lời của chính mình vào thông báo (để vòng quay "đang gửi" của ô trả lời tắt) rồi đăng lại. */
    @Synchronized
    fun appendOwnReply(cid: String, text: String) {
        val q = lines.getOrPut(cid) { ArrayDeque() }
        q.addLast(Line(text, System.currentTimeMillis(), null))
        while (q.size > MAX_LINES) q.removeFirst()
        post(cid, alertOnce = true)
    }

    @Synchronized
    override fun clearConversation(cid: String) {
        lines.remove(cid); titles.remove(cid); groups.remove(cid)
        NotificationManagerCompat.from(ctx).cancel(NotifyPolicy.idFor(cid))
    }

    @Synchronized
    override fun clearAll() {
        lines.clear(); titles.clear(); groups.clear(); seenIds.clear()
        val nm = NotificationManagerCompat.from(ctx)
        nm.cancelAll() // kể cả thông báo dịch vụ: dịch vụ tự đăng lại nếu còn chạy
    }

    private fun post(cid: String, alertOnce: Boolean) {
        if (!canPost()) return
        val q = lines[cid] ?: return
        val me = Person.Builder().setName("Bạn").build()
        val isGroup = groups[cid] == true
        val style = NotificationCompat.MessagingStyle(me).also { st ->
            if (isGroup) { st.conversationTitle = titles[cid]; st.isGroupConversation = true }
            for (l in q) st.addMessage(l.text, l.time, l.sender?.let { Person.Builder().setName(it).build() })
        }
        val id = NotifyPolicy.idFor(cid)
        val open = PendingIntent.getActivity(
            ctx, id,
            Intent(ctx, MainActivity::class.java).setAction(Actions.OPEN_CHAT).putExtra(Actions.EXTRA_CID, cid)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val remote = RemoteInput.Builder(Actions.EXTRA_REPLY).setLabel("Trả lời").build()
        val replyPi = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ctx, NotificationActionReceiver::class.java).setAction(Actions.REPLY).putExtra(Actions.EXTRA_CID, cid),
            // RemoteInput cần Intent có thể sửa (FLAG_MUTABLE) từ Android 12
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
        )
        val readPi = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ctx, NotificationActionReceiver::class.java).setAction(Actions.MARK_READ).putExtra(Actions.EXTRA_CID, cid),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, Actions.CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(alertOnce)
            .setWhen(q.last().time)
            .setShowWhen(true)
            .addAction(NotificationCompat.Action.Builder(0, "Trả lời", replyPi).addRemoteInput(remote).setAllowGeneratedReplies(false).build())
            .addAction(NotificationCompat.Action.Builder(0, "Đã đọc", readPi).build())
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    private companion object { const val MAX_LINES = 8 }
}
