package com.shiyin.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.datastore.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * App 级状态：只需要主题偏好。
 *
 * 注意主题必须在 NavHost 之外读取——如果放在某个页面里，
 * 切页时主题会闪回默认值。
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UserSettings(),
        )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
