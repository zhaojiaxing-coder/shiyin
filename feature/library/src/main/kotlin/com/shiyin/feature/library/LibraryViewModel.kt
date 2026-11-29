package com.shiyin.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.common.ErrorKind
import com.shiyin.core.common.toErrorKind
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Song
import com.shiyin.core.model.SongSort
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data object Empty : LibraryUiState
    data class Failed(val kind: ErrorKind) : LibraryUiState
    data class Content(
        val songs: List<Song>,
        val sort: SongSort,
        val favoriteIds: Set<Long>,
        val totalDurationMs: Long,
    ) : LibraryUiState
}

/**
 * 曲库页 ViewModel。
 *
 * 状态合成放在这里而不是 Composable 里：排序、收藏、曲库三者任一变化都要重算列表，
 * 在 UI 层做 combine 会让每次重组都重新订阅。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    songRepository: SongRepository,
    private val collectionRepository: CollectionRepository,
    private val playbackConnection: PlaybackConnection,
    private val buildQueue: BuildQueueUseCase,
) : ViewModel() {

    private val sort = MutableStateFlow(SongSort.TITLE)

    /**
     * 重试信号。
     *
     * 未授权时曲库流会以异常终止，而 Flow 一旦终止就不会自己重连；
     * 用户去系统设置授权回来后必须显式重新订阅，否则页面会永远停在错误态。
     */
    private val retrySignal = MutableStateFlow(0)

    val uiState: StateFlow<LibraryUiState> = retrySignal
        .flatMapLatest {
            combine(
                songRepository.observeSongs(),
                sort,
                collectionRepository.observeFavoriteIds(),
            ) { songs, currentSort, favorites ->
                if (songs.isEmpty()) {
                    LibraryUiState.Empty
                } else {
                    LibraryUiState.Content(
                        songs = songs.sortedWith(currentSort.comparator()),
                        sort = currentSort,
                        favoriteIds = favorites,
                        totalDurationMs = songs.sumOf { it.durationMs },
                    )
                }
            }.catch { throwable ->
                // 未授权会以 SecurityException 出现在这里：必须区分「没歌」和「没权限」。
                emit(LibraryUiState.Failed(throwable.toErrorKind()))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = LibraryUiState.Loading,
        )

    /** 权限状态变化后重新订阅曲库流；由 UI 在「已授权」时调用。 */
    fun refresh() {
        retrySignal.update { it + 1 }
    }

    fun onSortChange(newSort: SongSort) {
        sort.value = newSort
    }

    fun onSongClick(song: Song) {
        val songs = (uiState.value as? LibraryUiState.Content)?.songs ?: return
        playbackConnection.playQueue(buildQueue(songs, song.id))
    }

    fun onToggleFavorite(song: Song) {
        viewModelScope.launch {
            collectionRepository.toggleFavorite(song.id)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private fun SongSort.comparator(): Comparator<Song> = when (this) {
    SongSort.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { song: Song -> song.title }
    SongSort.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { song: Song -> song.artist }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { song: Song -> song.title }
    SongSort.RECENT -> compareByDescending<Song> { it.dateAddedSec }
}
