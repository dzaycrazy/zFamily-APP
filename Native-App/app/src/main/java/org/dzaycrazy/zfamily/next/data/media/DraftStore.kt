package org.dzaycrazy.zfamily.next.data.media

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.dzaycrazy.zfamily.next.data.local.decodeMedia
import org.dzaycrazy.zfamily.next.data.local.encodeMedia
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.MAX_MEDIA_PER_MSG
import org.dzaycrazy.zfamily.next.domain.repo.DraftRepository
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFIX = "draft_"

/** Bản nháp tệp theo đoạn chat; danh sách lưu trong DataStore, tệp nằm ở `files/outbox/draft-<đoạn>/` (xem [MediaStaging]). */
@Singleton
class DraftStore @Inject constructor(
    private val store: DataStore<Preferences>,
    private val staging: MediaStaging,
) : DraftRepository {
    private val mu = Mutex()
    private val busy = MutableStateFlow<Set<String>>(emptySet())
    override val copying: StateFlow<Set<String>> = busy.asStateFlow()

    private fun key(cid: String) = stringPreferencesKey(PREFIX + cid)
    private fun alive(l: List<LocalMedia>) = l.filter { File(it.path).isFile }

    override fun media(cid: String): Flow<List<LocalMedia>> = store.data.map { alive(decodeMedia(it[key(cid)])) }

    override suspend fun count(cid: String): Int = alive(decodeMedia(store.data.first()[key(cid)])).size

    override suspend fun add(cid: String, uris: List<String>): String? {
        if (uris.isEmpty()) return null
        busy.update { it + cid }
        try {
            return mu.withLock {
                val cur = alive(decodeMedia(store.data.first()[key(cid)]))
                val room = MAX_MEDIA_PER_MSG - cur.size
                if (room <= 0) return@withLock "Mỗi tin tối đa $MAX_MEDIA_PER_MSG tệp"
                val r = staging.stageDraft(cid, uris.take(room))
                if (r.items.isNotEmpty()) store.edit { p -> encodeMedia(cur + r.items)?.let { p[key(cid)] = it } ?: p.remove(key(cid)) }
                r.error ?: if (uris.size > room) "Mỗi tin tối đa $MAX_MEDIA_PER_MSG tệp, đã bỏ bớt" else null
            }
        } finally {
            busy.update { it - cid }
        }
    }

    override suspend fun remove(cid: String, index: Int) {
        mu.withLock {
            val cur = alive(decodeMedia(store.data.first()[key(cid)]))
            cur.getOrNull(index)?.let { staging.deleteFile(it.path) }
            store.edit { p -> encodeMedia(cur.filterIndexed { i, _ -> i != index })?.let { p[key(cid)] = it } ?: p.remove(key(cid)) }
        }
    }

    /** Lấy bản nháp ra để gửi: đổi tên tệp sang thư mục của tin [clientId]. Chưa xoá bản ghi: gọi [clear] sau khi tin đã vào hàng đợi. */
    suspend fun takeForSend(cid: String, clientId: String): List<LocalMedia> = mu.withLock {
        val cur = alive(decodeMedia(store.data.first()[key(cid)]))
        if (cur.isEmpty()) emptyList() else staging.moveToOutbox(cur, clientId)
    }

    suspend fun clear(cid: String) = mu.withLock { store.edit { it.remove(key(cid)) }; Unit }

    /** Tên các thư mục nháp đang được giữ (để dọn rác không xoá nhầm). */
    suspend fun keptDirs(): Set<String> =
        store.data.first().asMap().filter { it.key.name.startsWith(PREFIX) }
            .flatMap { decodeMedia(it.value as? String) }.mapNotNull { File(it.path).parentFile?.name }.toSet()

    suspend fun clearAll() = mu.withLock {
        store.edit { p -> p.asMap().keys.filter { it.name.startsWith(PREFIX) }.forEach { p.remove(it) } }
        Unit
    }
}
