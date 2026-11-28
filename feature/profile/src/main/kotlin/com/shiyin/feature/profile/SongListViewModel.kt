package com.shiyin.feature.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.history.HistoryRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 「查看全部」的两个来源。
 * 用一个枚举 + 一个页面承载，避免为收藏和最近播放各写一遍几乎相同的列表页。
 */
enum class SongListSource(val title: String) {
    FAVORITES("我的收藏"),
    RECENT("最近播放"),
    ;

    companion object {
        fun fromRaw(raw: String?): SongListSource = entries.firstOrNull { it.name == raw } ?: FAVORITES
    }
}

data class SongListUiState(
    val source: SongListSource = SongListSource.FAVORITES,
    val songs: List<Song> = emptyList(),
    val favoriteIds: Set<Long> = emptySet(),
    val loaded: Boolean = false,
)

@HiltViewModel
class SongListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    songRepository: SongRepository,
    private val collectionRepository: CollectionRepository,
    historyRepository: HistoryRepository,
    private val playbackConnection: PlaybackConnection,
    private val buildQueue: BuildQueueUseCase,
) : ViewModel() {

    private val source = SongListSource.fromRaw(savedStateHandle[ARG_SOURCE])

    val uiState: StateFlow<SongListUiState> = combine(
        songRepository.observeSongs().catch { emit(emptyList()) },
        collectionRepository.observeFavoriteSongIds(),
        historyRepository.observeRecentSongIds(),
    ) { songs, favoriteIds, recentIds ->
        val songsById = songs.associateBy { it.id }
        // 顺序由来源决定：收藏按收藏时间倒序，最近按播放时间倒序（两者都由 DAO 保证）。
        val orderedIds = when (source) {
            SongListSource.FAVORITES -> favoriteIds
            SongListSource.RECENT -> recentIds
        }
        SongListUiState(
            source = source,
            songs = orderedIds.mapNotNull { songsById[it] },
            favoriteIds = favoriteIds.toSet(),
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = SongListUiState(source = source),
    )

    fun play(song: Song) {
        val songs = uiState.value.songs
        if (songs.isEmpty()) return
        playbackConnection.playQueue(buildQueue(songs, song.id))
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch { collectionRepository.toggleFavorite(song.id) }
    }

    companion object {
        const val ARG_SOURCE = "source"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
