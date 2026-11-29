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
