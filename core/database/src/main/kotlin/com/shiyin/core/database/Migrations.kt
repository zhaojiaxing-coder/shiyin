package com.shiyin.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1 → v2：新增设备内账号表。
 *
 * 手写迁移而不是 destructive：用户已有的收藏、歌单、历史必须保留。
 * SQL 必须与 Room 生成的 schema 完全一致（列类型、NOT NULL、索引名），
 * 否则 Room 在打开数据库时会抛 IllegalStateException。
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `users` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `username` TEXT NOT NULL,
                `password_hash` TEXT NOT NULL,
                `salt` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_username` ON `users` (`username`)",
        )
    }
}

/**
 * v2 → v3：新增跨设备同步 outbox。
 *
 * 用户明确要求「端侧 SQLite/Room 不动」的边界按最小放宽执行：只加这一张表，
 * 不改收藏/歌单/历史/歌词的列，也不做 destructive migration。
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_outbox` (
                `opId` TEXT NOT NULL,
                `deviceId` TEXT NOT NULL,
                `entity` TEXT NOT NULL,
                `entityKey` TEXT NOT NULL,
                `op` TEXT NOT NULL,
                `payload` TEXT NOT NULL,
                `logicalTs` INTEGER NOT NULL,
                `updatedAtSec` INTEGER NOT NULL,
                `syncedAtSec` INTEGER,
                PRIMARY KEY(`opId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sync_outbox_syncedAtSec` ON `sync_outbox` (`syncedAtSec`)",
        )
    }
}
