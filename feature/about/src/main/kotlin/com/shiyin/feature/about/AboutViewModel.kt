package com.shiyin.feature.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.song.SongRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 关于页只展示三个计数，不需要更复杂的模型。 */
data class AboutStats(
    val songs: Int = 0,
    val favorites: Int = 0,
    val playlists: Int = 0,
)

@HiltViewModel
class AboutViewModel @Inject constructor(
    songRepository: SongRepository,
    collectionRepository: CollectionRepository,
) : ViewModel() {

    val stats: StateFlow<AboutStats> = combine(
        songRepository.observeSongs().catch { emit(emptyList()) },
        collectionRepository.observeFavoriteIds(),
        collectionRepository.observePlaylists(),
    ) { songs, favoriteIds, playlists ->
        AboutStats(
            songs = songs.size,
            favorites = favoriteIds.size,
            playlists = playlists.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = AboutStats(),
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
