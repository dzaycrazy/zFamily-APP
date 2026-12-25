package org.dzaycrazy.zfamily.next.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg

@Entity(tableName = "conv")
data class ConvEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val name: String,
    val lastText: String,
    val lastActivity: Long,
    val unread: Int,
    val pinned: Boolean,
    /** Tên thành viên, cách nhau bằng '\u001F'. */
    val members: String = "",
    val lastFrom: String = "",
    /** Xem [encodeExtra]. */
    val lastExtra: String? = null,
    val avatarUrl: String = "",
)

@Entity(tableName = "msg", indices = [Index(value = ["conversationId", "time"])])
data class MsgEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    // `from` là từ khoá SQL nên đặt tên cột khác
    @ColumnInfo(name = "sender") val from: String,
    val text: String,
    val time: Long,
    val deleted: Boolean,
    /** Nhãn cũ (v1), giữ cột cho khỏi phải dựng lại bảng; nguồn thật là [atts]. */
    val attachment: String?,
    val atts: String? = null,
    /** Xem [encodeExtra]. */
    val extra: String? = null,
)

/** Hàng đợi gửi bền: sống qua việc tắt app / mất mạng. `clientId` cũng là khoá chống trùng phía server. */
@Entity(tableName = "outbox", indices = [Index(value = ["conversationId", "createdAt"])])
data class OutboxEntity(
    @PrimaryKey val clientId: String,
    val conversationId: String,
    val text: String,
    val createdAt: Long,
    val failed: Boolean = false,
    val error: String? = null,
    val attempts: Int = 0,
    /** Chưa thử lại trước thời điểm này (ms epoch). */
    val nextTry: Long = 0,
    /** Tệp đính kèm trên máy (xem [encodeMedia]); null = tin chỉ có chữ. */
    val media: String? = null,
)

/** Thông tin phân trang riêng của mỗi đoạn chat. */
@Entity(tableName = "chat_meta")
data class ChatMetaEntity(
    @PrimaryKey val conversationId: String,
    val hasMore: Boolean,
)

fun ConvEntity.toDomain() = Conv(
    id, kind, name, lastText, lastActivity, unread, pinned, if (members.isEmpty()) emptyList() else members.split('\u001F'),
    lastFrom, decodeExtra(lastExtra), avatarUrl,
)
fun Conv.toEntity() = ConvEntity(id, kind, name, lastText, lastActivity, unread, pinned, members.joinToString("\u001F"), lastFrom, encodeExtra(lastExtra), avatarUrl)
fun MsgEntity.toDomain() = Msg(id, conversationId, from, text, time, deleted, decodeAtts(atts), decodeExtra(extra))
fun Msg.toEntity() = MsgEntity(id, conversationId, from, text, time, deleted, attachment, encodeAtts(atts), encodeExtra(extra))
fun OutboxEntity.toDomain() = PendingMsg(clientId, conversationId, text, createdAt, failed, error, decodeMedia(media))
