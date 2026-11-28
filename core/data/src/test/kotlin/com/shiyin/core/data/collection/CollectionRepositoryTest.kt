package com.shiyin.core.data.collection

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.FavoriteDao
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.dao.PlaylistRow
import com.shiyin.core.database.entity.FavoriteEntity
import com.shiyin.core.database.entity.PlaylistEntity
import com.shiyin.core.database.entity.PlaylistSongEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * 仓储层的「业务校验」比 DAO 更值得测：空名、超长名这些规则一旦漏掉，
 * UI 与数据库之间就没有第二道防线。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CollectionRepositoryTest {

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private val playlistDao = FakePlaylistDao()

    private val repository = DefaultCollectionRepository(
        favoriteDao = FakeFavoriteDao(),
        playlistDao = playlistDao,
        dispatchers = dispatchers,
        timeSource = TimeSource { 1_700_000_000_000 },
    )

    // Spec: SPEC-COLLECT-06
    @Test
    fun `create rejects blank name`() = runTest {
        val result = runCatching { repository.createPlaylist("   ") }

        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(playlistDao.inserted).isEmpty()
    }

    // Spec: SPEC-COLLECT-06
    @Test
    fun `create rejects name longer than forty characters`() = runTest {
        val result = runCatching { repository.createPlaylist("名".repeat(41)) }

        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(playlistDao.inserted).isEmpty()
    }

    // Spec: SPEC-COLLECT-06
    @Test
    fun `rename trims the name before writing`() = runTest {
        repository.renamePlaylist(playlistId = 7, name = "  通勤  ")

        assertThat(playlistDao.renamed).containsExactly(7L to "通勤")
    }

    // Spec: SPEC-COLLECT-06
    @Test
    fun `rename rejects blank name`() = runTest {
        val result = runCatching { repository.renamePlaylist(playlistId = 7, name = " ") }

        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(playlistDao.renamed).isEmpty()
    }

    private class FakeFavoriteDao : FavoriteDao() {
        override fun observeIds(): Flow<List<Long>> = MutableStateFlow(emptyList())
        override fun observeIsFavorite(songId: Long): Flow<Boolean> = MutableStateFlow(false)
        override suspend fun isFavorite(songId: Long): Boolean = false
        override suspend fun add(entity: FavoriteEntity) = Unit
        override suspend fun remove(songId: Long) = Unit
    }

    private class FakePlaylistDao : PlaylistDao() {
        val inserted = mutableListOf<PlaylistEntity>()
        val renamed = mutableListOf<Pair<Long, String>>()

        override fun observeAll(): Flow<List<PlaylistRow>> = MutableStateFlow(emptyList())
        override fun observeSongIds(playlistId: Long): Flow<List<Long>> = MutableStateFlow(emptyList())
        override suspend fun countSongs(playlistId: Long): Int = 0

        override suspend fun insertPlaylist(entity: PlaylistEntity): Long {
            inserted += entity
            return 1L
        }

        override suspend fun rename(playlistId: Long, name: String) {
            renamed += playlistId to name
        }

        override suspend fun delete(playlistId: Long) = Unit
        override suspend fun nextPosition(playlistId: Long): Int = 0
        override suspend fun insertSong(entity: PlaylistSongEntity) = Unit
        override suspend fun removeSong(playlistId: Long, songId: Long) = Unit
    }
}
