package org.dzaycrazy.zfamily.next.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.data.local.ChatMetaEntity
import org.dzaycrazy.zfamily.next.data.local.ChatMetaDao
import org.dzaycrazy.zfamily.next.data.local.ConvDao
import org.dzaycrazy.zfamily.next.data.local.MsgDao
import org.dzaycrazy.zfamily.next.data.local.OutboxDao
import org.dzaycrazy.zfamily.next.data.local.OutboxEntity
import org.dzaycrazy.zfamily.next.data.local.toDomain
import org.dzaycrazy.zfamily.next.data.local.toEntity
import org.dzaycrazy.zfamily.next.data.local.decodeMedia
import org.dzaycrazy.zfamily.next.data.local.encodeMedia
import org.dzaycrazy.zfamily.next.data.media.AvatarStore
import org.dzaycrazy.zfamily.next.data.media.DraftStore
import org.dzaycrazy.zfamily.next.data.media.MediaStaging
import org.dzaycrazy.zfamily.next.data.media.MediaUploader
import org.dzaycrazy.zfamily.next.data.media.UploadProgress
import org.dzaycrazy.zfamily.next.data.remote.SendOk
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.newUploadKey
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.repo.ChatRepository
import org.dzaycrazy.zfamily.next.domain.repo.Notifier
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val PAGE = 50

/**
 * Room là nguồn sự thật. Mạng và SSE chỉ ghi vào Room; UI quan sát Flow nên luôn khớp, kể cả khi offline.
 * Phần `apply*`/`drainOutbox` dành cho [SyncManager] (cùng tầng data), không nằm trong giao diện miền.
 */
@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val remote: ZfRemote,
    private val convs: ConvDao,
    private val msgs: MsgDao,
    private val meta: ChatMetaDao,
    private val outbox: OutboxDao,
    private val auth: AuthRepository,
    private val notifier: Notifier,
    private val staging: MediaStaging,
    private val drafts: DraftStore,
    private val uploader: MediaUploader,
    private val progress: UploadProgress,
    private val avatars: AvatarStore,
    backoff: Backoff,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) : ChatRepository {

    private val worker = OutboxWorker(outbox, ::sendOne, backoff, clock, ::uploadAll, { staging.delete(it.clientId) })
    private val online = MutableStateFlow(false)
    // chỉ giữ trong bộ nhớ: tải lại mỗi lần mở đoạn chat / danh sách
    private val seenByChat = MutableStateFlow<Map<String, Map<String, Long>>>(emptyMap())
    private val presenceMap = MutableStateFlow<Map<String, Presence>>(emptyMap())
    private var timer: Job? = null

    override fun conversations(): Flow<List<Conv>> = convs.observe().map { l -> l.map { it.toDomain() } }
    override fun messages(cid: String): Flow<List<Msg>> = msgs.observe(cid).map { l -> l.map { it.toDomain() } }
    override fun pending(cid: String): Flow<List<PendingMsg>> = outbox.observe(cid).map { l -> l.map { it.toDomain() } }
    override fun hasMore(cid: String): Flow<Boolean> = meta.observe(cid).map { it?.hasMore ?: false }
    override fun connected(): StateFlow<Boolean> = online.asStateFlow()
    override fun seen(cid: String): Flow<Map<String, Long>> = seenByChat.map { it[cid].orEmpty() }.distinctUntilChanged()
    override fun presence(): StateFlow<Map<String, Presence>> = presenceMap.asStateFlow()
    override fun uploadProgress(): StateFlow<Map<String, Float>> = progress.progress

    @Volatile var openChat: String? = null
        private set
    override fun setOpenChat(cid: String?) { openChat = cid }

    fun setConnected(v: Boolean) { online.value = v }
    fun applySeen(cid: String, user: String, time: Long) = seenByChat.update { it + (cid to (it[cid].orEmpty() + (user to time))) }
    fun applyPresence(user: String, presence: Presence) = presenceMap.update { it + (user to presence) }

    override suspend fun refreshConversations() {
        val l = remote.conversations()
        convs.replaceAll(l.convs.map { it.toEntity() })
        avatars.update(l.avatars)
        presenceMap.value = l.presence
    }

    override suspend fun refreshChat(cid: String) {
        val page = remote.messages(cid, PAGE, null)
        seenByChat.update { it + (cid to page.lastSeen) }
        val oldestInPage = page.messages.minOfOrNull { it.time }
        val localNewest = msgs.newestTime(cid)
        // Trang mới nhất không chạm tới tin cũ đang có (đã lỡ nhiều hơn một trang): xoá bản cũ để khỏi có lỗ hổng giữa hai đoạn.
        val gap = page.hasMore == true && localNewest != null && oldestInPage != null && localNewest < oldestInPage
        if (gap) msgs.deleteConversation(cid)
        msgs.upsert(page.messages.map { it.toEntity() })
        if (gap || meta.get(cid) == null) meta.put(ChatMetaEntity(cid, page.hasMore ?: false))
    }

    override suspend fun loadOlder(cid: String) {
        if (meta.get(cid)?.hasMore != true) return
        val before = msgs.oldestTime(cid) ?: return
        val page = remote.messages(cid, PAGE, before)
        msgs.upsert(page.messages.map { it.toEntity() })
        meta.put(ChatMetaEntity(cid, page.hasMore ?: false))
    }

    override suspend fun markSeen(cid: String) {
        remote.seen(cid)
        convs.clearUnread(cid)
        notifier.clearConversation(cid)
    }

    override suspend fun enqueue(cid: String, text: String) {
        val id = "a" + UUID.randomUUID().toString().replace("-", "").take(20)
        // Tệp của bản nháp chỉ đổi tên sang thư mục của tin (không chép lại) nên bước này nhanh dù tệp lớn
        val media = drafts.takeForSend(cid, id)
        outbox.put(OutboxEntity(clientId = id, conversationId = cid, text = text, createdAt = clock.nowMs(), media = if (media.isEmpty()) null else encodeMedia(media)))
        drafts.clear(cid)
        kick()
    }

    override suspend fun enqueueVoice(cid: String, voice: LocalMedia) {
        // Thư mục chứa tệp ghi âm đã được đặt tên đúng bằng clientId của tin
        val id = java.io.File(voice.path).parentFile?.name ?: ("a" + UUID.randomUUID().toString().replace("-", "").take(20))
        outbox.put(OutboxEntity(clientId = id, conversationId = cid, text = "", createdAt = clock.nowMs(), media = encodeMedia(listOf(voice))))
        kick()
    }

    override suspend fun retry(clientId: String) {
        val e = outbox.get(clientId) ?: return
        // Đổi khoá upload: lượt cũ có thể đã báo lỗi trên server (khoá đó sẽ mãi báo lỗi) hoặc id đã hết hạn.
        val fresh = decodeMedia(e.media).map { it.copy(serverId = null, uploadKey = newUploadKey()) }
        outbox.put(e.copy(failed = false, error = null, attempts = 0, nextTry = 0, media = if (fresh.isEmpty()) null else encodeMedia(fresh)))
        kick()
    }

    override suspend fun discard(clientId: String) {
        outbox.delete(clientId)
        progress.clear(clientId)
        staging.delete(clientId)
    }

    private suspend fun sendOne(e: OutboxEntity): SendOk {
        val all = decodeMedia(e.media).map { it to (it.serverId ?: throw HttpError(422, "Tệp chưa tải lên xong")) }
        val voice = all.firstOrNull { it.first.kind == AttKind.Voice }?.let { it.second to it.first.durationSec }
        val atts = all.filter { it.first.kind != AttKind.Voice }.map { it.first.kind to it.second }
        return remote.send(e.conversationId, e.text, e.clientId, atts, voice)
    }

    /** Tải các tệp chưa lên server; sau mỗi tệp ghi id vào hàng đợi để lần sau khỏi tải lại. */
    private suspend fun uploadAll(e: OutboxEntity): OutboxEntity {
        var list = decodeMedia(e.media)
        val total = list.sumOf { it.size }.coerceAtLeast(1L)
        var done = 0L
        var cur = e
        try {
            for (i in list.indices) {
                val m = list[i]
                if (m.serverId != null) { done += m.size; continue }
                val base = done
                val id = uploader.upload(m) { sent, _ -> progress.set(e.clientId, (base + sent).toFloat() / total) }
                list = list.toMutableList().also { it[i] = m.copy(serverId = id) }
                // Người dùng bỏ tin giữa chừng thì không tạo lại hàng
                val row = outbox.get(e.clientId) ?: throw HttpError(410, "Tin đã bị bỏ")
                cur = row.copy(media = encodeMedia(list))
                outbox.put(cur)
                done += m.size
            }
        } finally {
            progress.clear(e.clientId)
        }
        return cur
    }

    // ---- dành cho SyncManager ----

    /** Xoá bản sao tệp của tin không còn trong hàng đợi (app bị tắt giữa lúc chép / gửi). */
    suspend fun sweepStaging() = staging.sweep(outbox.ids().toSet() + drafts.keptDirs())

    suspend fun applyMessage(m: Msg) { msgs.upsert(listOf(m.toEntity())) }
    suspend fun hideMessage(id: String) = msgs.delete(id)
    suspend fun conversation(cid: String): Conv? = convs.get(cid)?.toDomain()
    suspend fun removeConversation(cid: String) {
        convs.delete(cid)
        msgs.deleteConversation(cid)
        meta.delete(cid)
    }

    /**
     * Xả hàng đợi ở nền (không chờ kết quả): upload tệp lớn có thể mất rất lâu, người gọi (màn hình, SSE) không được bị treo theo.
     * Gọi nhiều lần an toàn: đoạn chat nào đang được xả thì lượt mới bỏ qua đoạn đó.
     */
    fun drainOutbox() { scope.launch { runOnce() } }

    private fun kick() = drainOutbox()

    private suspend fun runOnce() {
        try {
            worker.drain { sent -> msgs.upsert(sent.map { it.toEntity() }) }
        } catch (e: HttpError) {
            if (e.code == 401) auth.sessionExpired()
        }
        rearm()
    }

    /**
     * Hẹn giờ theo hàng đợi trong Room (không theo kết quả một lượt cụ thể: nhiều lượt chạy song song, lượt xong sau không được
     * xoá hẹn giờ của lượt khác). Chỉ huỷ phần chờ; việc xả chạy ở coroutine riêng nên không bị cắt giữa chừng upload.
     */
    private suspend fun rearm() {
        val now = clock.nowMs()
        val next = outbox.active().filter { it.nextTry > now }.minOfOrNull { it.nextTry }
        timer?.cancel()
        timer = next?.let { at -> scope.launch { delay((at - clock.nowMs()).coerceAtLeast(0)); drainOutbox() } }
    }
}
