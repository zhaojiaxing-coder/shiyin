package com.shiyin.core.data.collection

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.FavoriteDao
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.entity.PlaylistEntity
import com.shiyin.core.model.Playlist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 收藏与歌单：全部是用户产生的数据，因此以 Room 为唯一真源。
 * 接口与实现分开，ViewModel 只依赖接口，单测里可以直接换 Fake。
 */
interface CollectionRepository {
    /** 用于「是否已收藏」的判断，不需要顺序。 */
    fun observeFavoriteIds(): Flow<Set<Long>>

    /** 用于「收藏全部」列表，按收藏时间倒序（DAO 已排序）。 */
    fun observeFavoriteSongIds(): Flow<List<Long>>

    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistSongIds(playlistId: Long): Flow<List<Long>>

    suspend fun toggleFavorite(songId: Long)
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(playlistId: Long, name: String)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addToPlaylist(playlistId: Long, songId: Long)
    suspend fun removeFromPlaylist(playlistId: Long, songId: Long)
}

@Singleton
class DefaultCollectionRepository @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val dispatchers: AppDispatchers,
    private val timeSource: TimeSource,
) : CollectionRepository {

    override fun observeFavoriteIds(): Flow<Set<Long>> =
        observeFavoriteSongIds()
            .map { it.toSet() }
            .flowOn(dispatchers.io)

    override fun observeFavoriteSongIds(): Flow<List<Long>> =
        favoriteDao.observeIds().flowOn(dispatchers.io)

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observeAll()
            .map { rows ->
                rows.map {
                    Playlist(
                        id = it.id,
                        name = it.name,
                        songCount = it.songCount,
                        createdAtSec = it.createdAtSec,
                    )
                }
            }
            .flowOn(dispatchers.io)

    override fun observePlaylistSongIds(playlistId: Long): Flow<List<Long>> =
        playlistDao.observeSongIds(playlistId).flowOn(dispatchers.io)

    override suspend fun toggleFavorite(songId: Long) = withContext(dispatchers.io) {
        // 原子切换放在 DAO 的事务里，避免两次快速点击产生竞态。
        favoriteDao.toggle(songId = songId, addedAtSec = timeSource.nowMillis() / 1000)
    }

    override suspend fun createPlaylist(name: String): Long = withContext(dispatchers.io) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "歌单名不能为空" }
        require(trimmed.length <= MAX_PLAYLIST_NAME) { "歌单名最长 $MAX_PLAYLIST_NAME 个字符" }
        playlistDao.insertPlaylist(
            PlaylistEntity(name = trimmed, createdAtSec = timeSource.nowMillis() / 1000),
        )
    }

    override suspend fun renamePlaylist(playlistId: Long, name: String) = withContext(dispatchers.io) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "歌单名不能为空" }
        require(trimmed.length <= MAX_PLAYLIST_NAME) { "歌单名最长 $MAX_PLAYLIST_NAME 个字符" }
        playlistDao.rename(playlistId, trimmed)
    }

    override suspend fun deletePlaylist(playlistId: Long) = withContext(dispatchers.io) {
        playlistDao.delete(playlistId)
    }

    override suspend fun addToPlaylist(playlistId: Long, songId: Long) = withContext(dispatchers.io) {
        playlistDao.appendSong(playlistId, songId)
    }

    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = withContext(dispatchers.io) {
        playlistDao.removeSong(playlistId, songId)
    }

    private companion object {
        const val MAX_PLAYLIST_NAME = 40
    }
}
