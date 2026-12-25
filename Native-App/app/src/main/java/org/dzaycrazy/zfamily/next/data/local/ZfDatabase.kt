package org.dzaycrazy.zfamily.next.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Bản sao cục bộ của dữ liệu chat. Chưa xuất schema. Đổi cấu trúc phải viết migration thật, nhất là bảng outbox: mất nó là mất tin chưa gửi.
 * Các bảng còn lại chỉ là bộ nhớ đệm, dựng lại từ server được (các migration xoá tin đã lưu để tải lại đủ trường mới).
 */
@Database(
    entities = [ConvEntity::class, MsgEntity::class, OutboxEntity::class, ChatMetaEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class ZfDatabase : RoomDatabase() {
    abstract fun convs(): ConvDao
    abstract fun msgs(): MsgDao
    abstract fun meta(): ChatMetaDao
    abstract fun outbox(): OutboxDao
}

/** v1 → v2 (v51.106): thêm đính kèm vào tin, tệp chờ gửi vào outbox, danh sách thành viên vào đoạn chat. Chỉ ADD COLUMN: outbox giữ nguyên. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE msg ADD COLUMN atts TEXT")
        db.execSQL("ALTER TABLE outbox ADD COLUMN media TEXT")
        db.execSQL("ALTER TABLE conv ADD COLUMN members TEXT NOT NULL DEFAULT ''")
        // tin đã lưu ở v1 không có đính kèm: bỏ để lần mở sau tải lại đủ
        db.execSQL("DELETE FROM msg")
        db.execSQL("DELETE FROM chat_meta")
    }
}

/** v2 → v3 (v1.0.0.92): phần riêng của tin (cuộc gọi, tin hệ thống, sticker…) và người gửi tin cuối, ảnh nhóm. Chỉ ADD COLUMN: outbox giữ nguyên. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE msg ADD COLUMN extra TEXT")
        db.execSQL("ALTER TABLE conv ADD COLUMN lastFrom TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE conv ADD COLUMN lastExtra TEXT")
        db.execSQL("ALTER TABLE conv ADD COLUMN avatarUrl TEXT NOT NULL DEFAULT ''")
        // tin đã lưu trước đó thiếu phần này: bỏ để lần mở sau tải lại đủ
        db.execSQL("DELETE FROM msg")
        db.execSQL("DELETE FROM chat_meta")
    }
}
