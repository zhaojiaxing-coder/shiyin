package com.shiyin.feature.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.auth.Account
import com.shiyin.core.data.auth.AuthRepository
import com.shiyin.core.data.importer.ImportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AccountEvent {
    data class Imported(val displayName: String) : AccountEvent
    data class Message(val text: String) : AccountEvent
}

/**
 * 「我的」页里的账号与导入。
 *
 * 权限控制放在这一层而不是 UI：即使调用方绕过按钮直接调用 [import]，
 * 未登录也会被拦下。
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val importRepository: ImportRepository,
) : ViewModel() {

    val account: StateFlow<Account?> = authRepository.currentAccount
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    private val _event = MutableStateFlow<AccountEvent?>(null)
    val event: StateFlow<AccountEvent?> = _event.asStateFlow()

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _event.value = AccountEvent.Message("已退出登录")
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            if (account.value == null) {
                _event.value = AccountEvent.Message("请先登录后再导入音频")
                return@launch
            }

            importRepository.importAudio(uri).fold(
                onSuccess = { track ->
                    _event.value = AccountEvent.Imported(track.displayName)
                },
                onFailure = { throwable ->
                    _event.value = AccountEvent.Message(throwable.message ?: "导入失败")
                },
            )
        }
    }

    fun consumeEvent() {
        _event.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
