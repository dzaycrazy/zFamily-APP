package org.dzaycrazy.zfamily.next.domain.repo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia

/**
 * Tệp đã chọn nhưng chưa gửi, theo từng đoạn chat. Tệp được chép vào bộ nhớ app NGAY LÚC CHỌN (không giữ Uri, vì quyền đọc
 * Uri mất khi app bị giết) và danh sách được lưu bền: tắt app, mở lại vẫn còn. Bấm Gửi chỉ còn là đổi tên thư mục, không chép lại.
 */
interface DraftRepository {
    /** Các tệp đang chờ trong ô soạn; tệp đã mất khỏi bộ nhớ thì tự loại. */
    fun media(cid: String): Flow<List<LocalMedia>>
    /** Các đoạn chat đang chép tệp (chép tệp lớn mất vài giây). */
    val copying: StateFlow<Set<String>>
    /** Chép các Uri vào bản nháp. Trả thông báo lỗi (một phần đã chép vẫn được giữ), null nếu xong hết. */
    suspend fun add(cid: String, uris: List<String>): String?
    suspend fun remove(cid: String, index: Int)
    suspend fun count(cid: String): Int
}

/** Ghi âm tin thoại. Một lượt một lúc; tệp nằm trong bộ nhớ app. */
enum class VoiceState { Idle, Recording, Ready }

interface VoiceCapture {
    val state: StateFlow<VoiceState>
    /** Thời gian đã ghi (ms); đứng yên khi Ready. */
    fun elapsedMs(): Long
    /** false nếu không mở được micro (đang bận, thiếu quyền). */
    fun start(): Boolean
    /** Dừng ghi nhưng giữ bản ghi để nghe lại (trạng thái Ready). false nếu quá ngắn hoặc lỗi: bản ghi đã bị bỏ. */
    fun stop(): Boolean
    /** Đường dẫn tệp để phát thử khi Ready; null ở trạng thái khác. */
    fun previewPath(): String?
    /** Dừng và trả tệp; null nếu quá ngắn hoặc lỗi. Tệp đã nằm sẵn thư mục của tin sẽ gửi. */
    fun finish(): LocalMedia?
    /** Bỏ bản ghi dở và xoá tệp. */
    fun cancel()
}
