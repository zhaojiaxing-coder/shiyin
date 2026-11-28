package com.shiyin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.history.HistoryRepository
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.data.usecase.BuildQueueUseCase
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.media.PlaybackConnection
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val favoriteSongs: List<Song> = emptyList(),
    val recentSongs: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val networkEnrichment: Boolean = true,
    val loaded: Boolean = false,
)

/**
 * 「我的」页：收藏、最近播放、歌单、设置共用一次 combine。
 *
 * 注意这里对 songs 做了 catch→emptyList：收藏页在未授权时不应整页报错，
 * 它只是暂时无法解析收藏歌曲的元数据，设置与歌单仍然可用。
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    songRepository: SongRepository,
    private val collectionRepository: CollectionRepository,
    historyRepository: HistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackConnection: PlaybackConnection,
    private val buildQueue: BuildQueueUseCase,
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = message

    val uiState: StateFlow<ProfileUiState> = combine(
        songRepository.observeSongs().catch { emit(emptyList()) },
        collectionRepository.observeFavoriteIds(),
        collectionRepository.observePlaylists(),
        historyRepository.observeRecentSongIds(),
        settingsRepository.settings,
    ) { songs, favoriteIds, playlists, recentIds, settings ->
        val songsById = songs.associateBy { it.id }
        ProfileUiState(
            favoriteSongs = favoriteIds.mapNotNull { songsById[it] },
            // 历史存的是 id，歌曲被删除后解析不到就自然消失，与收藏页的处理保持一致。
            recentSongs = recentIds.mapNotNull { songsById[it] },
            playlists = playlists,
            themeMode = settings.themeMode,
            dynamicColor = settings.dynamicColor,
            networkEnrichment = settings.networkEnrichment,
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = ProfileUiState(),
    )

    fun playFavorite(song: Song) {
        play(song, uiState.value.favoriteSongs)
    }

    fun playRecent(song: Song) {
        play(song, uiState.value.recentSongs)
    }

    /** 队列跟随「用户点击时所在的那份列表」，而不是全局曲库。 */
    private fun play(song: Song, queue: List<Song>) {
        if (queue.isEmpty()) return
        playbackConnection.playQueue(buildQueue(queue, song.id))
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            runCatching { collectionRepository.createPlaylist(name) }
                .onFailure { message.value = it.message ?: "创建歌单失败" }
        }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        viewModelScope.launch {
            runCatching { collectionRepository.renamePlaylist(playlistId, name) }
                .onFailure { message.value = it.message ?: "重命名失败" }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            collectionRepository.deletePlaylist(playlistId)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setNetworkEnrichment(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setNetworkEnrichment(enabled) }
    }

    fun consumeMessage() {
        message.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
