package com.shiyin.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.data.song.SongRepository
import com.shiyin.core.datastore.UserSettings
import com.shiyin.core.media.PlaybackConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * App 级状态：主题偏好 + 冷启动恢复上次播放。
 *
 * 主题必须在 NavHost 之外读取——放在某个页面里，切页时主题会闪回默认值。
 * 恢复逻辑放这里而不是 MainActivity：它需要仓储，且必须只执行一次（ViewModel 天然满足）。
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val songRepository: SongRepository,
    private val playbackConnection: PlaybackConnection,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UserSettings(),
        )

    init {
        restoreLastSession()
    }

    /**
     * 冷启动恢复「上次听到哪」：只 prepare 不播放。
     * 若 MediaSessionService 仍存活（controller 已有队列），restoreLastSong 内部会直接返回，
     * 不会把用户正在听的队列冲掉。
     */
    private fun restoreLastSession() {
        viewModelScope.launch {
            val lastSongId = settingsRepository.settings.first().lastPlayedSongId
            if (lastSongId < 0) return@launch

            val song = songRepository.getSong(lastSongId) ?: return@launch
            playbackConnection.restoreLastSong(song)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
