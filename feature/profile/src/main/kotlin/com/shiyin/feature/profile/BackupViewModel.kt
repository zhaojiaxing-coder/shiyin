package com.shiyin.feature.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.backup.BackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface BackupEvent {
    data class Done(val message: String) : BackupEvent
    data class Failed(val message: String) : BackupEvent
}

/**
 * 备份/恢复的结果通过一次性事件交给 UI，而不是塞进 UiState：
 * 它是一次性提示，不该在重组或旋转后重放。
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
) : ViewModel() {

    private val _event = MutableStateFlow<BackupEvent?>(null)
    val event: StateFlow<BackupEvent?> = _event.asStateFlow()

    fun export(uri: Uri) {
        viewModelScope.launch {
            backupRepository.export(uri).fold(
                onSuccess = { summary ->
                    _event.value = BackupEvent.Done(
                        "已导出：收藏 ${summary.favorites} 首 · 歌单 ${summary.playlists} 个 · 歌单内歌曲 ${summary.songs} 首",
                    )
                },
                onFailure = { throwable ->
                    _event.value = BackupEvent.Failed(throwable.message ?: "导出失败")
                },
            )
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            backupRepository.import(uri).fold(
                onSuccess = { summary ->
                    val renamed = if (summary.renamedPlaylists > 0) {
                        "，${summary.renamedPlaylists} 个重名歌单已改名"
                    } else {
                        ""
                    }
                    _event.value = BackupEvent.Done(
                        "已恢复：收藏 ${summary.favorites} 首 · 歌单 ${summary.playlists} 个$renamed",
                    )
                },
                onFailure = { throwable ->
                    _event.value = BackupEvent.Failed(throwable.message ?: "导入失败")
                },
            )
        }
    }

    fun consumeEvent() {
        _event.value = null
    }
}
