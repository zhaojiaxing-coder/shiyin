package com.shiyin.feature.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.auth.Account
import com.shiyin.core.data.auth.AuthRepository
import com.shiyin.core.data.auth.BackendRepository
import com.shiyin.core.data.auth.ServerUploadRepository
import com.shiyin.core.data.importer.ImportRepository
import com.shiyin.core.datastore.AuthBackend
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
    data class Uploaded(val title: String) : AccountEvent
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
    private val backendRepository: BackendRepository,
    private val serverUploadRepository: ServerUploadRepository,
) : ViewModel() {

    val backend: StateFlow<AuthBackend> = backendRepository.backend
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AuthBackend.LOCAL)

    fun switchBackend(target: AuthBackend) {
        viewModelScope.launch {
            // 切换来源先清登录态：否则切回时会复用上一个来源的会话，违反「切换后需重新登录」。
            authRepository.logout()
            backendRepository.setBackend(target)
            _event.value = AccountEvent.Message("已切换账号来源，请重新登录")
        }
    }

    /** 上传到服务端：与本地导入互不影响，失败不写本地媒体库。 */
    fun uploadToServer(uri: Uri) {
        viewModelScope.launch {
            if (backend.value != AuthBackend.REMOTE) {
                _event.value = AccountEvent.Message("请先切换到服务器账号并登录")
                return@launch
            }
            serverUploadRepository.upload(uri).fold(
                onSuccess = { title -> _event.value = AccountEvent.Uploaded(title) },
                onFailure = { throwable -> _event.value = AccountEvent.Message(throwable.message ?: "上传失败") },
            )
        }
    }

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
