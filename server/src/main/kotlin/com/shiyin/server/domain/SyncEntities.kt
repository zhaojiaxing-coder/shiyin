package com.shiyin.server.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.io.Serializable

/** 设备登记：device_id 由客户端生成，同时作为冲突裁决的确定性打破平局键。 */
@Entity
@Table(name = "devices", uniqueConstraints = [UniqueConstraint(columnNames = ["user_id", "device_id"])])
class DeviceEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "device_id", nullable = false, length = 64)
    var deviceId: String = "",

    @Column(length = 16)
    var platform: String? = null,

    @Column(name = "last_seen_at", nullable = false)
    var lastSeenAt: Long = 0,
)

/** 变更事件流；payload 存 JSON 文本，seq 是全局单调的拉取游标。 */
@Entity
@Table(name = "sync_changes", uniqueConstraints = [UniqueConstraint(columnNames = ["user_id", "op_id"])])
class SyncChangeEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var seq: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "device_id", nullable = false, length = 64)
    var deviceId: String = "",

    @Column(nullable = false, length = 24)
    var entity: String = "",

    @Column(name = "entity_key", nullable = false, length = 128)
    var entityKey: String = "",

    @Column(nullable = false, length = 8)
    var op: String = "",

    @Column(nullable = false, length = 8192)
    var payload: String = "{}",

    @Column(name = "op_id", nullable = false, length = 64)
    var opId: String = "",

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)

data class SyncFavoriteKey(
    var userId: Long = 0,
    var songKey: String = "",
    var tag: String = "",
) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

/** 收藏 OR-Set：tag 为添加操作的 op_id，删除只移除删除方已观察到的 tag。 */
@Entity
@Table(name = "sync_favorites")
@IdClass(SyncFavoriteKey::class)
class SyncFavoriteEntity(
    @Id
    @Column(name = "user_id")
    var userId: Long = 0,

    @Id
    @Column(name = "song_key")
    var songKey: String = "",

    @Id
    var tag: String = "",

    @Column(name = "removed_at")
    var removedAt: Long? = null,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,
)

data class SyncPlaylistKey(
    var userId: Long = 0,
    var playlistId: String = "",
) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

/**
 * 歌单：name/position 分别记录逻辑时钟，实现字段级 LWW；deleted_at 为 tombstone，
 * 新的 upsert 只要时钟更新即可复活。
 */
@Entity
@Table(name = "sync_playlists")
@IdClass(SyncPlaylistKey::class)
class SyncPlaylistEntity(
    @Id
    @Column(name = "user_id")
    var userId: Long = 0,

    @Id
    @Column(name = "playlist_id")
    var playlistId: String = "",

    @Column(nullable = false, length = 40)
    var name: String = "",

    @Column(nullable = false)
    var position: Long = 0,

    @Column(name = "name_updated_at", nullable = false)
    var nameUpdatedAt: Long = 0,

    @Column(name = "position_updated_at", nullable = false)
    var positionUpdatedAt: Long = 0,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,

    @Column(name = "deleted_at")
    var deletedAt: Long? = null,
)

data class SyncPlaylistSongKey(
    var userId: Long = 0,
    var playlistId: String = "",
    var songKey: String = "",
    var tag: String = "",
) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

/** 歌单内歌曲：OR-Set + 字符串分数索引，避免并发插入导致整数 position 冲突。 */
@Entity
@Table(name = "sync_playlist_songs")
@IdClass(SyncPlaylistSongKey::class)
class SyncPlaylistSongEntity(
    @Id
    @Column(name = "user_id")
    var userId: Long = 0,

    @Id
    @Column(name = "playlist_id")
    var playlistId: String = "",

    @Id
    @Column(name = "song_key")
    var songKey: String = "",

    @Id
    var tag: String = "",

    @Column(nullable = false, length = 64)
    var rank: String = "",

    @Column(name = "removed_at")
    var removedAt: Long? = null,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,
)

data class SyncPlayHistoryKey(
    var userId: Long = 0,
    var songKey: String = "",
) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

/** 播放历史：次数累加（按 op_id 去重），最近播放时间取 max。 */
@Entity
@Table(name = "sync_play_history")
@IdClass(SyncPlayHistoryKey::class)
class SyncPlayHistoryEntity(
    @Id
    @Column(name = "user_id")
    var userId: Long = 0,

    @Id
    @Column(name = "song_key")
    var songKey: String = "",

    @Column(name = "play_count", nullable = false)
    var playCount: Long = 0,

    @Column(name = "last_played_at", nullable = false)
    var lastPlayedAt: Long = 0,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,
)

data class SyncCursorKey(
    var userId: Long = 0,
    var deviceId: String = "",
) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

/** 每设备拉取游标；重复拉取只是幂等推进，不会回退。 */
@Entity
@Table(name = "sync_cursors")
@IdClass(SyncCursorKey::class)
class SyncCursorEntity(
    @Id
    @Column(name = "user_id")
    var userId: Long = 0,

    @Id
    @Column(name = "device_id")
    var deviceId: String = "",

    @Column(name = "last_seq", nullable = false)
    var lastSeq: Long = 0,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,
)

interface DeviceRepository : JpaRepository<DeviceEntity, Long> {
    fun findByUserIdAndDeviceId(userId: Long, deviceId: String): DeviceEntity?
}

interface SyncChangeRepository : JpaRepository<SyncChangeEntity, Long> {
    fun findByUserIdAndOpId(userId: Long, opId: String): SyncChangeEntity?
    fun findTopByUserIdOrderBySeqDesc(userId: Long): SyncChangeEntity?
    fun findByUserIdAndSeqGreaterThanOrderBySeqAsc(userId: Long, since: Long, pageable: Pageable): List<SyncChangeEntity>
}

interface SyncFavoriteRepository : JpaRepository<SyncFavoriteEntity, SyncFavoriteKey> {
    fun findAllByUserIdAndSongKey(userId: Long, songKey: String): List<SyncFavoriteEntity>
    fun findByUserIdAndSongKeyAndTag(userId: Long, songKey: String, tag: String): SyncFavoriteEntity?
    fun findAllByUserIdAndRemovedAtIsNull(userId: Long): List<SyncFavoriteEntity>
}

interface SyncPlaylistRepository : JpaRepository<SyncPlaylistEntity, SyncPlaylistKey> {
    fun findByUserIdAndPlaylistId(userId: Long, playlistId: String): SyncPlaylistEntity?
    fun findAllByUserIdAndDeletedAtIsNullOrderByPositionAsc(userId: Long): List<SyncPlaylistEntity>
}

interface SyncPlaylistSongRepository : JpaRepository<SyncPlaylistSongEntity, SyncPlaylistSongKey> {
    fun findAllByUserIdAndPlaylistIdAndSongKey(
        userId: Long,
        playlistId: String,
        songKey: String,
    ): List<SyncPlaylistSongEntity>

    fun findAllByUserIdAndPlaylistIdAndRemovedAtIsNullOrderByRankAsc(
        userId: Long,
        playlistId: String,
    ): List<SyncPlaylistSongEntity>
}

interface SyncPlayHistoryRepository : JpaRepository<SyncPlayHistoryEntity, SyncPlayHistoryKey> {
    fun findByUserIdAndSongKey(userId: Long, songKey: String): SyncPlayHistoryEntity?
    fun findAllByUserIdOrderByLastPlayedAtDesc(userId: Long): List<SyncPlayHistoryEntity>
}

interface SyncCursorRepository : JpaRepository<SyncCursorEntity, SyncCursorKey> {
    fun findByUserIdAndDeviceId(userId: Long, deviceId: String): SyncCursorEntity?
    fun findAllByUserId(userId: Long): List<SyncCursorEntity>
}
