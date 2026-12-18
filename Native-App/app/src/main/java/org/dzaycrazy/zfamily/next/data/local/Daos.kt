package org.dzaycrazy.zfamily.next.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ConvDao {
    @Query("SELECT * FROM conv ORDER BY pinned DESC, lastActivity DESC")
    abstract fun observe(): Flow<List<ConvEntity>>

    @Query("SELECT * FROM conv WHERE id = :id") abstract suspend fun get(id: String): ConvEntity?
    @Query("DELETE FROM conv") abstract suspend fun clear()
    @Upsert abstract suspend fun upsertAll(list: List<ConvEntity>)
    @Query("DELETE FROM conv WHERE id = :id") abstract suspend fun delete(id: String)
    @Query("UPDATE conv SET unread = 0 WHERE id = :id") abstract suspend fun clearUnread(id: String)

    /** Danh sách từ server là bản đầy đủ: đoạn nào không còn thì bỏ. Một giao dịch nên UI chỉ thấy một lần đổi. */
    @Transaction
    open suspend fun replaceAll(list: List<ConvEntity>) {
        clear()
        upsertAll(list)
    }
}

@Dao
interface MsgDao {
    @Query("SELECT * FROM msg WHERE conversationId = :cid ORDER BY time, id")
    fun observe(cid: String): Flow<List<MsgEntity>>

    @Upsert suspend fun upsert(list: List<MsgEntity>)
    @Query("SELECT MIN(time) FROM msg WHERE conversationId = :cid") suspend fun oldestTime(cid: String): Long?
    @Query("SELECT MAX(time) FROM msg WHERE conversationId = :cid") suspend fun newestTime(cid: String): Long?
    @Query("DELETE FROM msg WHERE conversationId = :cid") suspend fun deleteConversation(cid: String)
    @Query("DELETE FROM msg WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface ChatMetaDao {
    @Query("SELECT * FROM chat_meta WHERE conversationId = :cid") fun observe(cid: String): Flow<ChatMetaEntity?>
    @Query("SELECT * FROM chat_meta WHERE conversationId = :cid") suspend fun get(cid: String): ChatMetaEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(e: ChatMetaEntity)
    @Query("DELETE FROM chat_meta WHERE conversationId = :cid") suspend fun delete(cid: String)
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(e: OutboxEntity)
    @Query("SELECT * FROM outbox WHERE conversationId = :cid ORDER BY createdAt, clientId") fun observe(cid: String): Flow<List<OutboxEntity>>
    /** Các tin còn phải gửi (chưa lỗi vĩnh viễn), cũ trước. */
    @Query("SELECT * FROM outbox WHERE failed = 0 ORDER BY createdAt, clientId") suspend fun active(): List<OutboxEntity>
    @Query("SELECT * FROM outbox WHERE clientId = :id") suspend fun get(id: String): OutboxEntity?
    @Query("SELECT clientId FROM outbox") suspend fun ids(): List<String>
    @Query("DELETE FROM outbox WHERE clientId = :id") suspend fun delete(id: String)
}
