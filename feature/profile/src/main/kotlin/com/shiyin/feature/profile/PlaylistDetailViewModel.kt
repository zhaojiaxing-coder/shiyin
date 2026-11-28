package com.shiyin.feature.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.collection.CollectionRepository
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

data class PlaylistDetailUiState(
    val playlistName: String = "",
    val songs: List<Song> = emptyList(),
    val loaded: Boolean = false,
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    songRepository: SongRepository,
    private val collectionRepository: CollectionRepository,
    private val playbackConnection: PlaybackConnection,
    private val buildQueue: BuildQueueUseCase,
) : ViewModel() {

    val playlistId: Long = checkNotNull(savedStateHandle[ARG_PLAYLIST_ID])

    val uiState: StateFlow<PlaylistDetailUiState> = combine(
        songRepository.observeSongs().catch { emit(emptyList()) },
        collectionRepository.observePlaylistSongIds(playlistId),
        collectionRepository.observePlaylists(),
    ) { songs, orderedIds, playlists ->
        val songsById = songs.associateBy { it.id }
        PlaylistDetailUiState(
            playlistName = playlists.firstOrNull { it.id == playlistId }?.name.orEmpty(),
            // 顺序由关联表的 position 决定，不能用曲库顺序覆盖。
            songs = orderedIds.mapNotNull { songsById[it] },
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = PlaylistDetailUiState(),
    )

    fun play(song: Song) {
        val songs = uiState.value.songs
        if (songs.isEmpty()) return
        playbackConnection.playQueue(buildQueue(songs, song.id))
    }

    fun playAll() {
        val songs = uiState.value.songs
        if (songs.isEmpty()) return
        playbackConnection.playQueue(buildQueue(songs, songs.first().id))
    }

    fun removeSong(song: Song) {
        viewModelScope.launch {
            collectionRepository.removeFromPlaylist(playlistId, song.id)
        }
    }

    companion object {
        const val ARG_PLAYLIST_ID = "playlistId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
