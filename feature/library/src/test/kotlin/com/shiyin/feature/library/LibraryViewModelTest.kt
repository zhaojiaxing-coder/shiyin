package com.shiyin.feature.library

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.testing.MainDispatcherRule
import com.shiyin.core.common.ErrorKind
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song
import com.shiyin.core.model.SongSort
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val collectionRepository = FakeCollectionRepository()

    private fun song(id: Long, title: String, artist: String, dateAdded: Long = 0) = Song(
        id = id,
        title = title,
        artist = artist,
        album = "专辑",
        albumId = id,
        durationMs = 200_000,
        uri = "content://media/$id",
        dateAddedSec = dateAdded,
    )

    private fun viewModel(songRepository: SongRepository) = LibraryViewModel(
        songRepository = songRepository,
        collectionRepository = collectionRepository,
        playbackConnection = mockk(relaxed = true),
        buildQueue = BuildQueueUseCase(),
    )

    // Spec: SPEC-LIB-01
    @Test
    fun `empty library is reported as empty rather than content`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(FakeSongRepository(MutableStateFlow(emptyList())))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertThat(viewModel.uiState.value).isEqualTo(LibraryUiState.Empty)
    }

    // Spec: SPEC-LIB-02
    @Test
    fun `missing permission surfaces as permission error not empty library`() = runTest(mainDispatcherRule.testDispatcher) {
        val denied = object : SongRepository {
            override fun observeSongs(): Flow<List<Song>> = flow { throw SecurityException("denied") }
            override suspend fun getSong(songId: Long): Song? = null
        }
        val viewModel = viewModel(denied)

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(LibraryUiState.Failed::class.java)
        assertThat((state as LibraryUiState.Failed).kind).isEqualTo(ErrorKind.PERMISSION)
    }

    // Spec: SPEC-LIB-02
    @Test
    fun `refresh after permission grant recovers from failed state`() = runTest(mainDispatcherRule.testDispatcher) {
        var granted = false
        val repository = object : SongRepository {
            override fun observeSongs(): Flow<List<Song>> = flow {
                if (!granted) throw SecurityException("denied")
                emit(listOf(song(1, "晴天", "周杰伦")))
            }

            override suspend fun getSong(songId: Long): Song? = null
        }
        val viewModel = viewModel(repository)

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertThat(viewModel.uiState.value).isInstanceOf(LibraryUiState.Failed::class.java)

        // 用户去系统设置授权后返回
        granted = true
        viewModel.refresh()
        runCurrent()

        assertThat(viewModel.uiState.value).isInstanceOf(LibraryUiState.Content::class.java)
    }

    // Spec: SPEC-LIB-04
    @Test
    fun `title sort is case insensitive`() = runTest(mainDispatcherRule.testDispatcher) {
        val songs = MutableStateFlow(
            listOf(
                song(1, "beta", "歌手A"),
                song(2, "Alpha", "歌手B"),
                song(3, "gamma", "歌手C"),
            ),
        )
        val viewModel = viewModel(FakeSongRepository(songs))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        val titles = (viewModel.uiState.value as LibraryUiState.Content).songs.map { it.title }
        assertThat(titles).containsExactly("Alpha", "beta", "gamma").inOrder()
    }

    // Spec: SPEC-LIB-04
    @Test
    fun `artist sort falls back to title for the same artist`() = runTest(mainDispatcherRule.testDispatcher) {
        val songs = MutableStateFlow(
            listOf(
                song(1, "B 曲", "同一歌手"),
                song(2, "A 曲", "另一歌手"),
                song(3, "A 曲", "同一歌手"),
            ),
        )
        val viewModel = viewModel(FakeSongRepository(songs))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.onSortChange(SongSort.ARTIST)
        runCurrent()

        val ids = (viewModel.uiState.value as LibraryUiState.Content).songs.map { it.id }
        assertThat(ids).containsExactly(2L, 3L, 1L).inOrder()
    }

    private class FakeSongRepository(private val songs: MutableStateFlow<List<Song>>) : SongRepository {
        override fun observeSongs(): Flow<List<Song>> = songs
        override suspend fun getSong(songId: Long): Song? = songs.value.firstOrNull { it.id == songId }
    }

    private class FakeCollectionRepository : CollectionRepository {
        private val favorites = MutableStateFlow<Set<Long>>(emptySet())
        private val playlists = MutableStateFlow<List<Playlist>>(emptyList())

        override fun observeFavoriteIds(): Flow<Set<Long>> = favorites
        override fun observePlaylists(): Flow<List<Playlist>> = playlists

        override fun observeFavoriteSongIds(): Flow<List<Long>> = MutableStateFlow(emptyList())
        override fun observePlaylistSongIds(playlistId: Long): Flow<List<Long>> = MutableStateFlow(emptyList())

        override suspend fun toggleFavorite(songId: Long) = Unit
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, name: String) = Unit
        override suspend fun deletePlaylist(playlistId: Long) = Unit
        override suspend fun addToPlaylist(playlistId: Long, songId: Long) = Unit
        override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = Unit
    }
}
