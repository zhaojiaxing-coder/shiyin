package com.shiyin.player.playlist

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song
import com.shiyin.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddToPlaylistViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val song = Song(
        id = 99,
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        albumId = 1,
        durationMs = 269_000,
        uri = "content://media/99",
    )

    private val repository = FakeCollectionRepository()

    private fun viewModel() = AddToPlaylistViewModel(repository)

    // Spec: SPEC-COLLECT-05
    @Test
    fun `adding to an existing playlist reports its name`() = runTest(mainDispatcherRule.testDispatcher) {
        repository.playlists.value = listOf(Playlist(id = 1, name = "深夜", songCount = 3, createdAtSec = 0))
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.playlists.collect {} }
        runCurrent()

        viewModel.addToPlaylist(song, playlistId = 1)
        runCurrent()

        assertThat(repository.added).containsExactly(1L to 99L)
        assertThat(viewModel.event.value).isEqualTo(AddToPlaylistEvent.Added("深夜"))
    }

    // Spec: SPEC-COLLECT-05
    @Test
    fun `create and add puts the song into the new playlist`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()

        viewModel.createPlaylistAndAdd(song, "  通勤  ")
        runCurrent()

        assertThat(repository.createdNames).containsExactly("  通勤  ")
        assertThat(repository.added).containsExactly(FakeCollectionRepository.NEW_ID to 99L)
        assertThat(viewModel.event.value).isEqualTo(AddToPlaylistEvent.Added("通勤"))
    }

    // Spec: SPEC-COLLECT-05
    @Test
    fun `blank name surfaces a failure event instead of creating`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()

        viewModel.createPlaylistAndAdd(song, "   ")
        runCurrent()

        assertThat(repository.createdNames).isEmpty()
        assertThat(viewModel.event.value).isInstanceOf(AddToPlaylistEvent.Failed::class.java)
    }

    private class FakeCollectionRepository : CollectionRepository {
        val playlists = MutableStateFlow<List<Playlist>>(emptyList())
        val added = mutableListOf<Pair<Long, Long>>()
        val createdNames = mutableListOf<String>()

        override fun observeFavoriteIds(): Flow<Set<Long>> = MutableStateFlow(emptySet())
        override fun observePlaylists(): Flow<List<Playlist>> = playlists

        override fun observeFavoriteSongIds(): Flow<List<Long>> = MutableStateFlow(emptyList())
        override fun observePlaylistSongIds(playlistId: Long): Flow<List<Long>> = MutableStateFlow(emptyList())

        override suspend fun toggleFavorite(songId: Long) = Unit

        override suspend fun createPlaylist(name: String): Long {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "歌单名不能为空" }
            createdNames += name
            return NEW_ID
        }

        override suspend fun renamePlaylist(playlistId: Long, name: String) = Unit
        override suspend fun deletePlaylist(playlistId: Long) = Unit

        override suspend fun addToPlaylist(playlistId: Long, songId: Long) {
            added += playlistId to songId
        }

        override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = Unit

        companion object {
            const val NEW_ID = 42L
        }
    }
}
