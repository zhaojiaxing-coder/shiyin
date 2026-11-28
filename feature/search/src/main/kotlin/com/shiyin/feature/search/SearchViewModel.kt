package com.shiyin.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.data.usecase.SearchSongsUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

sealed interface SearchUiState {
    data class Idle(val recentQueries: List<String>) : SearchUiState
    data class Results(val query: String, val songs: List<Song>) : SearchUiState
    data class NoResult(val query: String) : SearchUiState
}

/**
 * 搜索页 ViewModel。
 *
 * 两个关键取舍：
 * 1) 防抖 300ms：输入过程中不查，避免每个字符都触发一次全量过滤与重组。
 * 2) 曲库只订阅一次并 stateIn 缓存，搜索本身是纯内存计算，不再触发 MediaStore 查询。
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    songRepository: SongRepository,
    private val searchSongs: SearchSongsUseCase,
    private val playbackConnection: PlaybackConnection,
    private val buildQueue: BuildQueueUseCase,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val recentQueries = MutableStateFlow<List<String>>(emptyList())

    /**
     * 输入框直接绑这个「未防抖」的值；uiState 里的结果是防抖后的。
     * 若输入框直接绑防抖状态，打字时文字会回退，这是 Compose 里最常见的受控组件坑。
     */
    val queryInput: StateFlow<String> = query.asStateFlow()

    private val library = songRepository.observeSongs()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val uiState: StateFlow<SearchUiState> = combine(
        library,
        query.debounce(DEBOUNCE_MS),
        recentQueries,
    ) { songs, rawQuery, recent ->
        val trimmed = rawQuery.trim()
        when {
            trimmed.isEmpty() -> SearchUiState.Idle(recent)
            else -> {
                val results = searchSongs(songs, trimmed)
                if (results.isEmpty()) {
                    SearchUiState.NoResult(trimmed)
                } else {
                    SearchUiState.Results(trimmed, results)
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = SearchUiState.Idle(emptyList()),
    )

    fun onQueryChange(value: String) {
        query.value = value
    }

    /** 只有「确认搜索」才进历史，避免把每个中间态都记下来。 */
    fun onSubmitQuery() {
        val trimmed = query.value.trim()
        if (trimmed.length < MIN_RECENT_QUERY) return
        recentQueries.update { current ->
            (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }).take(MAX_RECENT)
        }
    }

    fun onResultClick(song: Song) {
        val state = uiState.value
        val songs = (state as? SearchUiState.Results)?.songs ?: return
        playbackConnection.playQueue(buildQueue(songs, song.id))
    }

    private companion object {
        const val DEBOUNCE_MS = 300L
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_RECENT = 6
        const val MIN_RECENT_QUERY = 1
    }
}
