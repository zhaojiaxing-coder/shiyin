package com.shiyin.feature.profile

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.history.HistoryRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song
import com.shiyin.core.testing.MainDispatcherRule
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * 「查看全部」页的核心契约是**顺序**：收藏按收藏时间、最近按播放时间。
 * 顺序错了页面照样能显示，但用户会觉得"我的收藏被重新排了一遍"。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SongListViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun song(id: Long, title: String) = Song(
        id = id,
        title = title,
        artist = "歌手",
        album = "专辑",
        albumId = id,
        durationMs = 180_000,
        uri = "content://media/$id",
    )

    private val library = listOf(song(1, "A"), song(2, "B"), song(3, "C"))

    private fun viewModel(
        source: SongListSource,
        favorites: List<Long> = emptyList(),
        recent: List<Long> = emptyList(),
    ) = SongListViewModel(
        savedStateHandle = SavedStateHandle(mapOf(SongListViewModel.ARG_SOURCE to source.name)),
        songRepository = FakeSongRepository(MutableStateFlow(library)),
        collectionRepository = FakeCollectionRepository(favorites),
        historyRepository = FakeHistoryRepository(recent),
        playbackConnection = mockk(relaxed = true),
        buildQueue = BuildQueueUseCase(),
    )

    // Spec: SPEC-COLLECT-07
    @Test
    fun `favorites page keeps the favorite order`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(SongListSource.FAVORITES, favorites = listOf(3, 1))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state.source).isEqualTo(SongListSource.FAVORITES)
        assertThat(state.songs.map { it.id }).containsExactly(3L, 1L).inOrder()
    }

    // Spec: SPEC-COLLECT-07
    @Test
    fun `recent page keeps the play order`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(SongListSource.RECENT, recent = listOf(2, 3, 1))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertThat(viewModel.uiState.value.songs.map { it.id }).containsExactly(2L, 3L, 1L).inOrder()
    }

    // Spec: SPEC-COLLECT-07
    @Test
    fun `unknown source falls back to favorites`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = SongListViewModel(
            savedStateHandle = SavedStateHandle(mapOf(SongListViewModel.ARG_SOURCE to "WHATEVER")),
            songRepository = FakeSongRepository(MutableStateFlow(library)),
            collectionRepository = FakeCollectionRepository(listOf(1)),
            historyRepository = FakeHistoryRepository(emptyList()),
            playbackConnection = mockk(relaxed = true),
            buildQueue = BuildQueueUseCase(),
        )

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertThat(viewModel.uiState.value.source).isEqualTo(SongListSource.FAVORITES)
    }

    // Spec: SPEC-COLLECT-07
    @Test
    fun `songs missing from the library are filtered out`() = runTest(mainDispatcherRule.testDispatcher) {
        // 收藏里残留了已删除的歌曲 id（99），列表不应出现空行。
        val viewModel = viewModel(SongListSource.FAVORITES, favorites = listOf(99, 2))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertThat(viewModel.uiState.value.songs.map { it.id }).containsExactly(2L)
    }

    private class FakeSongRepository(private val songs: MutableStateFlow<List<Song>>) : SongRepository {
        override fun observeSongs(): Flow<List<Song>> = songs
        override suspend fun getSong(songId: Long): Song? = songs.value.firstOrNull { it.id == songId }
    }

    private class FakeCollectionRepository(private val favorites: List<Long>) : CollectionRepository {
        override fun observeFavoriteIds(): Flow<Set<Long>> = MutableStateFlow(favorites.toSet())
        override fun observeFavoriteSongIds(): Flow<List<Long>> = MutableStateFlow(favorites)
        override fun observePlaylists(): Flow<List<Playlist>> = MutableStateFlow(emptyList())
        override fun observePlaylistSongIds(playlistId: Long): Flow<List<Long>> = MutableStateFlow(emptyList())

        override suspend fun toggleFavorite(songId: Long) = Unit
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, name: String) = Unit
        override suspend fun deletePlaylist(playlistId: Long) = Unit
        override suspend fun addToPlaylist(playlistId: Long, songId: Long) = Unit
        override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = Unit
    }

    private class FakeHistoryRepository(private val recent: List<Long>) : HistoryRepository {
        override fun observeRecentSongIds(limit: Int): Flow<List<Long>> = MutableStateFlow(recent)
        override suspend fun recordPlayed(songId: Long) = Unit
        override suspend fun clear() = Unit
    }
}
