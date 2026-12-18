package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.dzaycrazy.zfamily.next.data.local.OutboxDao
import org.dzaycrazy.zfamily.next.data.local.OutboxEntity
import org.dzaycrazy.zfamily.next.data.local.decodeMedia
import org.dzaycrazy.zfamily.next.data.local.encodeMedia
import org.dzaycrazy.zfamily.next.domain.model.newUploadKey
import org.dzaycrazy.zfamily.next.data.remote.SendOk
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.Msg
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Xả hàng đợi gửi. Quy tắc:
 *  - Mỗi đoạn chat gửi theo thứ tự (cũ trước); tin trước chưa xong thì tin sau của đoạn đó chờ.
 *  - Các đoạn chat chạy SONG SONG: một tệp lớn đang upload ở đoạn A không làm tin ở đoạn B phải chờ.
 *    Mỗi đoạn có khoá riêng (tryLock): lượt xả thứ hai gặp đoạn đang bận thì bỏ qua, lượt đang chạy tự nhặt tin mới.
 *  - Mất mạng: các đoạn chưa bắt đầu tin kế tiếp thì dừng (đoạn khác cũng sẽ hỏng), hẹn lại theo backoff.
 *  - Lỗi vĩnh viễn (400/403/404/409/413/422): đánh dấu `failed`, không tự thử lại, không chặn tin sau.
 *  - 5xx/429/408: lỗi tạm, hẹn lại theo backoff.
 *  - 401: ném lên cho người gọi xử lý (hết phiên); tin vẫn nằm trong hàng đợi.
 *  - Tin có tệp: [prepare] upload các tệp chưa lên (nối lại từ khối còn thiếu) rồi mới gửi. Server báo 400 khi tệp đã lên nhưng hết hạn
 *    (chờ gửi quá lâu) thì xoá id cũ, đổi khoá upload và làm lại đúng một lần; lần hai vẫn 400 mới coi là lỗi vĩnh viễn.
 *  - [cleanup] chạy sau khi tin đã gửi xong (dọn tệp bản sao trên máy).
 * Gửi lại luôn dùng cùng `clientId` nên server không tạo tin trùng nếu lần trước thực ra đã tới.
 */
class OutboxWorker(
    private val dao: OutboxDao,
    private val send: suspend (OutboxEntity) -> SendOk,
    private val backoff: Backoff,
    private val clock: Clock,
    private val prepare: suspend (OutboxEntity) -> OutboxEntity = { it },
    private val cleanup: suspend (OutboxEntity) -> Unit = {},
    private val newKey: () -> String = ::newUploadKey,
) {
    companion object {
        const val RESET_NOTE = "Tệp đã hết hạn trên server, đang tải lại"
    }

    private val locks = ConcurrentHashMap<String, Mutex>()
    private val onSentLock = Mutex()

    /** Trả thời điểm sớm nhất (ms epoch) cần xả lại vì có tin đang chờ backoff; null nếu không còn gì chờ. */
    suspend fun drain(onSent: suspend (List<Msg>) -> Unit): Long? {
        val offline = AtomicBoolean(false)
        val cids = dao.active().map { it.conversationId }.distinct()
        return coroutineScope {
            cids.map { cid -> async { drainConv(cid, onSent, offline) } }.awaitAll().filterNotNull().minOrNull()
        }
    }

    private suspend fun drainConv(cid: String, onSent: suspend (List<Msg>) -> Unit, offline: AtomicBoolean): Long? {
        val mu = locks.getOrPut(cid) { Mutex() }
        var wake: Long? = null
        while (true) {
            if (!mu.tryLock()) return wake // lượt khác đang xả đoạn này
            try {
                runConv(cid, onSent, offline)?.let { wake = minOf(wake ?: it, it) }
            } finally {
                mu.unlock()
            }
            if (offline.get()) return wake
            // Tin vừa vào hàng khi ta còn giữ khoá (lượt kia đã bỏ qua) phải được nhặt ở đây
            val now = clock.nowMs()
            // Chỉ tin đầu hàng mới đến lượt (tin sau chờ tin trước, kể cả khi tin trước đang chờ backoff)
            val head = dao.active().firstOrNull { it.conversationId == cid }
            if (head == null || head.nextTry > now) return wake
        }
    }

    private suspend fun runConv(cid: String, onSent: suspend (List<Msg>) -> Unit, offline: AtomicBoolean): Long? {
        while (true) {
            if (offline.get()) return null
            val now = clock.nowMs()
            val e = dao.active().firstOrNull { it.conversationId == cid } ?: return null
            if (e.nextTry > now) return e.nextTry // đang chờ backoff: giữ thứ tự, tin sau của đoạn này chờ theo
            fun schedule(x: OutboxEntity, error: String?): OutboxEntity =
                x.copy(attempts = x.attempts + 1, nextTry = clock.nowMs() + backoff.delayMs(x.attempts), error = error)
            try {
                val ready = if (e.media != null) prepare(e) else e
                val r = send(ready)
                // ghi tin thật vào Room trước, rồi mới bỏ khỏi hàng đợi: UI không bị chớp mất tin
                onSentLock.withLock { onSent(r.messages) }
                dao.delete(e.clientId)
                runCatching { cleanup(e) }
            } catch (c: CancellationException) {
                throw c
            } catch (ex: NetworkError) {
                offline.set(true)
                // prepare có thể đã ghi tiến độ upload (id đã lên server) vào hàng: đọc lại bản mới nhất, đừng ghi đè bằng bản cũ
                val cur = dao.get(e.clientId) ?: continue
                val next = schedule(cur, cur.error) // giữ ghi chú đặt lại: mạng rớt giữa chừng không được mở thêm lượt tải lại
                dao.put(next)
                return next.nextTry
            } catch (ex: HttpError) {
                if (ex.code == 401) throw ex
                val cur = dao.get(e.clientId) ?: continue // người dùng đã bỏ tin này giữa chừng
                val media = decodeMedia(cur.media)
                val expired = ex.code == 400 && cur.error != RESET_NOTE && media.any { it.serverId != null }
                when {
                    expired -> {
                        val fresh = media.map { it.copy(serverId = null, uploadKey = newKey()) }
                        val next = schedule(cur.copy(media = encodeMedia(fresh)), RESET_NOTE)
                        dao.put(next); return next.nextTry
                    }
                    ex.permanent -> dao.put(cur.copy(failed = true, error = ex.message, attempts = cur.attempts + 1))
                    else -> { val next = schedule(cur, ex.message); dao.put(next); return next.nextTry }
                }
            }
        }
    }
}
