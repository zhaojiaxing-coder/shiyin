package com.shiyin.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.artwork.ArtworkRepository
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.lyric.LyricRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.media.PlaybackSnapshot
import com.shiyin.core.media.QueueEntry
import com.shiyin.core.model.Lyric
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerUiState(
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val lyric: Lyric? = null,
    val artworkUrl: String? = null,
    val isFavorite: Boolean = false,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playbackConnection: PlaybackConnection,
    private val songRepository: SongRepository,
    private val lyricRepository: LyricRepository,
    private val artworkRepository: ArtworkRepository,
    private val collectionRepository: CollectionRepository,
) : ViewModel() {

    private val lyric = MutableStateFlow<Lyric?>(null)
    private val artworkUrl = MutableStateFlow<String?>(null)

    val queue: StateFlow<List<QueueEntry>> = playbackConnection.queue

    private val favoriteIds = collectionRepository.observeFavoriteIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val uiState: StateFlow<PlayerUiState> = combine(
        playbackConnection.snapshot,
        lyric,
        artworkUrl,
        favoriteIds,
    ) { playback, currentLyric, artwork, favorites ->
        PlayerUiState(
            playback = playback,
            lyric = currentLyric,
            artworkUrl = artwork,
            isFavorite = playback.songId in favorites,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = PlayerUiState(),
    )

    init {
        // 切歌时才拉取歌词/封面；collectLatest 保证快速切歌时旧请求被取消。
        viewModelScope.launch {
            playbackConnection.snapshot
                .map { it.songId }
                .distinctUntilChanged()
                .collectLatest { songId ->
                    lyric.value = null
                    artworkUrl.value = null
                    if (songId < 0) return@collectLatest

                    val song = songRepository.getSong(songId) ?: return@collectLatest
                    // 歌词与封面互不依赖，并发拉取；任一失败都不影响另一项。
                    coroutineScope {
                        launch { lyric.value = lyricRepository.lyricFor(song).getOrNull() }
                        launch { artworkUrl.value = artworkRepository.artworkUrl(song) }
                    }
                }
        }
    }

    fun togglePlayPause() = playbackConnection.togglePlayPause()

    fun playNext() = playbackConnection.playNext()

    fun playPrevious() = playbackConnection.playPrevious()

    fun seekTo(positionMs: Long) = playbackConnection.seekTo(positionMs)

    fun cycleRepeatMode() = playbackConnection.cycleRepeatMode()

    fun toggleShuffle() = playbackConnection.toggleShuffle()

    fun playItemAt(index: Int) = playbackConnection.playItemAt(index)

    fun toggleFavorite() {
        val songId = uiState.value.playback.songId
        if (songId < 0) return
        viewModelScope.launch {
            // 收藏属于「用户数据」，直接走仓储；播放连接层只负责播放。
            collectionRepository.toggleFavorite(songId)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val playbackConnection: PlaybackConnection,
) : ViewModel() {

    val snapshot: StateFlow<PlaybackSnapshot> = playbackConnection.snapshot

    fun togglePlayPause() = playbackConnection.togglePlayPause()

    fun playNext() = playbackConnection.playNext()
}
