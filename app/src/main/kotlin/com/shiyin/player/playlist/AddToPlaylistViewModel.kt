package com.shiyin.player.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AddToPlaylistEvent {
    data class Added(val playlistName: String) : AddToPlaylistEvent
    data class Failed(val message: String) : AddToPlaylistEvent
}

/**
 * 「加入歌单」的跨页面能力。
 *
 * 放在 :app 而不是某个 feature：曲库与搜索都要用，而 feature 之间不允许互相依赖，
 * 由 app 层做装配是这套架构里唯一的合法位置（见 docs/architecture.md 依赖方向）。
 */
@HiltViewModel
class AddToPlaylistViewModel @Inject constructor(
    private val collectionRepository: CollectionRepository,
) : ViewModel() {

    val playlists: StateFlow<List<Playlist>> = collectionRepository.observePlaylists()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList(),
        )

    private val _event = MutableStateFlow<AddToPlaylistEvent?>(null)
    val event: StateFlow<AddToPlaylistEvent?> = _event.asStateFlow()

    fun addToPlaylist(song: Song, playlistId: Long) {
        val name = playlists.value.firstOrNull { it.id == playlistId }?.name.orEmpty()
        viewModelScope.launch {
            runCatching { collectionRepository.addToPlaylist(playlistId, song.id) }
                .onSuccess { _event.value = AddToPlaylistEvent.Added(name) }
                .onFailure { _event.value = AddToPlaylistEvent.Failed(it.message ?: "加入歌单失败") }
        }
    }

    /**
     * 新建并加入：两步必须顺序执行。
     * 若先建空歌单再加歌，中间失败会留下一个空歌单——这在产品上可以接受（用户能看到并删除），
     * 因此不做跨仓储事务，而是把两次调用的失败都如实回报。
     */
    fun createPlaylistAndAdd(song: Song, rawName: String) {
        viewModelScope.launch {
            runCatching {
                val playlistId = collectionRepository.createPlaylist(rawName)
                collectionRepository.addToPlaylist(playlistId, song.id)
                rawName.trim()
            }
                .onSuccess { _event.value = AddToPlaylistEvent.Added(it) }
                .onFailure { _event.value = AddToPlaylistEvent.Failed(it.message ?: "创建歌单失败") }
        }
    }

    fun consumeEvent() {
        _event.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
