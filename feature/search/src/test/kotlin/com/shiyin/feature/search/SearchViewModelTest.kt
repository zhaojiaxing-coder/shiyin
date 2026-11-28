package com.shiyin.feature.search

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.testing.MainDispatcherRule
import com.shiyin.core.data.search.SearchHistoryRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.data.usecase.SearchSongsUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Song
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun song(id: Long, title: String, artist: String = "歌手") = Song(
        id = id,
        title = title,
        artist = artist,
        album = "专辑",
        albumId = id,
        durationMs = 180_000,
        uri = "content://media/$id",
    )

    private val history = FakeSearchHistoryRepository()

    private fun viewModel(songs: List<Song>) = SearchViewModel(
        songRepository = FakeSongRepository(MutableStateFlow(songs)),
        searchSongs = SearchSongsUseCase(),
        searchHistory = history,
        playbackConnection = mockk(relaxed = true),
        buildQueue = BuildQueueUseCase(),
    )

    // Spec: SPEC-SEARCH-01
    @Test
    fun `results appear only after the 300ms debounce window`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(listOf(song(1, "晴天"), song(2, "小情歌")))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertThat(viewModel.uiState.value).isInstanceOf(SearchUiState.Idle::class.java)

        viewModel.onQueryChange("晴天")

        // 299ms 时仍不应出结果：这正是防抖要保证的「不打断输入」。
        advanceTimeBy(299)
        runCurrent()
        assertThat(viewModel.uiState.value).isInstanceOf(SearchUiState.Idle::class.java)

        advanceTimeBy(2)
        runCurrent()
        val state = viewModel.uiState.value
        assertThat(state).isInstanceOf(SearchUiState.Results::class.java)
        assertThat((state as SearchUiState.Results).songs.map { it.id }).containsExactly(1L)
    }

    // Spec: SPEC-SEARCH-01
    @Test
    fun `blank query keeps the idle state instead of listing everything`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(listOf(song(1, "晴天")))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        viewModel.onQueryChange("   ")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.uiState.value).isInstanceOf(SearchUiState.Idle::class.java)
    }

    // Spec: SPEC-SEARCH-03
    @Test
    fun `query with no match reports no result state`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(listOf(song(1, "晴天")))

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        viewModel.onQueryChange("不存在的歌")
        advanceTimeBy(400)
        runCurrent()

        assertThat(viewModel.uiState.value).isInstanceOf(SearchUiState.NoResult::class.java)
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `submitting a query records it in history`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(listOf(song(1, "晴天")))

        viewModel.onQueryChange("  晴天 ")
        viewModel.onSubmitQuery()
        runCurrent()

        assertThat(history.stored.value).containsExactly("晴天")
    }

    private class FakeSongRepository(private val songs: MutableStateFlow<List<Song>>) : SongRepository {
        override fun observeSongs(): Flow<List<Song>> = songs
        override suspend fun getSong(songId: Long): Song? = songs.value.firstOrNull { it.id == songId }
    }

    /** 用内存实现替代 DataStore：这里只验证「提交即写入历史」这条契约。 */
    private class FakeSearchHistoryRepository : SearchHistoryRepository {
        val stored = MutableStateFlow<List<String>>(emptyList())
        override val recentQueries: Flow<List<String>> = stored

        override suspend fun add(query: String) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return
            stored.value = (listOf(trimmed) + stored.value.filterNot { it.equals(trimmed, ignoreCase = true) }).take(6)
        }

        override suspend fun clear() {
            stored.value = emptyList()
        }
    }
}
