package com.shiyin.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.shiyin.core.database.dao.FavoriteDao
import com.shiyin.core.database.dao.HistoryDao
import com.shiyin.core.database.dao.LyricDao
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.dao.SyncOutboxDao
import com.shiyin.core.database.dao.UserDao
import com.shiyin.core.database.entity.FavoriteEntity
import com.shiyin.core.database.entity.LyricEntity
import com.shiyin.core.database.entity.PlayHistoryEntity
import com.shiyin.core.database.entity.PlaylistEntity
import com.shiyin.core.database.entity.PlaylistSongEntity
import com.shiyin.core.database.entity.SyncOutboxEntity
import com.shiyin.core.database.entity.UserEntity

/**
 * 本地库只承载「用户数据 + 缓存」，不承载曲库本身。
 *
 * 曲库的唯一真源是 MediaStore（系统媒体库），把它复制进 Room 会引入两套
 * 一致性维护成本（扫描、删除、改名），而对一个本地播放器没有收益。
 */
@Database(
    entities = [
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        PlayHistoryEntity::class,
        LyricEntity::class,
        UserEntity::class,
        SyncOutboxEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class ShiyinDatabase : RoomDatabase() {

    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    abstract fun lyricDao(): LyricDao
    abstract fun userDao(): UserDao
    abstract fun syncOutboxDao(): SyncOutboxDao

    companion object {
        private const val NAME = "shiyin.db"

        fun build(context: Context): ShiyinDatabase =
            Room.databaseBuilder(context, ShiyinDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
