package com.shiyin.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 收藏：只存 songId，歌曲元数据仍以 MediaStore 为唯一真源。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val songId: Long,
    val addedAtSec: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtSec: Long,
)

/**
 * 歌单-歌曲关联。
 *
 * 用 (playlistId, songId) 复合主键天然去重：同一首歌重复添加不会产生第二行，
 * position 负责顺序，删除歌单时级联清理关联行。
 */
@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId"), Index("songId")],
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

@Entity(tableName = "play_history")
data class PlayHistoryEntity(
    @PrimaryKey val songId: Long,
    val lastPlayedAtSec: Long,
    val playCount: Int,
)

/**
 * 在线歌词缓存。
 * 以 Song.matchKey 为主键，命中即不再发请求；raw 存原始 LRC，解析放在读取侧，
 * 这样解析规则升级时不需要迁移数据库。
 */
@Entity(tableName = "lyrics")
data class LyricEntity(
    @PrimaryKey val matchKey: String,
    val raw: String,
    val hasSync: Boolean,
    val fetchedAtSec: Long,
)
