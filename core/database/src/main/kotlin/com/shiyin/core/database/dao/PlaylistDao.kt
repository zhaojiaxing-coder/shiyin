package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.shiyin.core.database.entity.PlaylistEntity
import com.shiyin.core.database.entity.PlaylistSongEntity
import kotlinx.coroutines.flow.Flow

/** 歌单列表行：用 SQL 聚合出歌曲数，避免 UI 层对每个歌单再查一次（N+1）。 */
data class PlaylistRow(
    val id: Long,
    val name: String,
    val createdAtSec: Long,
    val songCount: Int,
)

@Dao
abstract class PlaylistDao {

    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.createdAtSec AS createdAtSec,
               COUNT(ps.songId) AS songCount
        FROM playlists p
        LEFT JOIN playlist_songs ps ON ps.playlistId = p.id
        GROUP BY p.id
        ORDER BY p.createdAtSec DESC
        """,
    )
    abstract fun observeAll(): Flow<List<PlaylistRow>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    abstract fun observeSongIds(playlistId: Long): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM playlist_songs WHERE playlistId = :playlistId")
    abstract suspend fun countSongs(playlistId: Long): Int

    @Insert
    abstract suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    abstract suspend fun rename(playlistId: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    abstract suspend fun delete(playlistId: Long)

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_songs WHERE playlistId = :playlistId")
    abstract suspend fun nextPosition(playlistId: Long): Int

    /**
     * IGNORE 而不是 REPLACE：同一首歌重复加入时应当被忽略，
     * 用 REPLACE 会「删掉再插入」，把它的 position 顶到队尾，顺序被意外改变。
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertSong(entity: PlaylistSongEntity)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    abstract suspend fun removeSong(playlistId: Long, songId: Long)

    /**
     * 追加歌曲：读 position 与写入必须在同一事务里，
     * 否则两个并发添加会拿到同一个 position，顺序出现不可复现的错乱。
     */
    @Transaction
    open suspend fun appendSong(playlistId: Long, songId: Long) {
        val position = nextPosition(playlistId)
        insertSong(PlaylistSongEntity(playlistId = playlistId, songId = songId, position = position))
    }
}
