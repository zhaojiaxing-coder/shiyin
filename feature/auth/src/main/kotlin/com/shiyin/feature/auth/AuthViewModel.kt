package com.shiyin.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shiyin.core.data.auth.AuthError
import com.shiyin.core.data.auth.AuthRepository
import com.shiyin.core.data.auth.AuthResult
import com.shiyin.core.data.auth.AuthValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AuthMode(val label: String) {
    LOGIN("登录"),
    REGISTER("注册"),
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val username: String = "",
    val password: String = "",
    val confirm: String = "",
    val usernameError: String? = null,
    val passwordError: String? = null,
    val confirmError: String? = null,
    val submitting: Boolean = false,
    val message: String? = null,
)

sealed interface AuthEvent {
    /** 注册/登录成功，页面应关闭并回到来源页。 */
    data object SignedIn : AuthEvent
}

/**
 * 登录/注册共用一套表单状态：
 * 两种模式的字段只差一个「确认密码」，拆成两个 ViewModel 会产生两份几乎相同的校验逻辑。
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _event = MutableStateFlow<AuthEvent?>(null)
    val event: StateFlow<AuthEvent?> = _event.asStateFlow()

    fun onUsernameChange(value: String) {
        _state.update { it.copy(username = value, usernameError = null, message = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, passwordError = null, message = null) }
    }

    fun onConfirmChange(value: String) {
        _state.update { it.copy(confirm = value, confirmError = null, message = null) }
    }

    fun switchMode(mode: AuthMode) {
        if (mode == _state.value.mode) return
        _state.update { it.copy(mode = mode, confirm = "", confirmError = null, message = null) }
    }

    fun submit() {
        val current = _state.value
        if (current.submitting) return

        val usernameError = AuthValidator.usernameError(current.username)
        val passwordError = AuthValidator.passwordError(current.password)
        val confirmError = if (current.mode == AuthMode.REGISTER) {
            AuthValidator.confirmError(current.password, current.confirm)
        } else {
            null
        }

        if (usernameError != null || passwordError != null || confirmError != null) {
            _state.update {
                it.copy(
                    usernameError = usernameError,
                    passwordError = passwordError,
                    confirmError = confirmError,
                )
            }
            return
        }

        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val result = when (current.mode) {
                AuthMode.LOGIN -> authRepository.login(current.username, current.password)
                AuthMode.REGISTER -> authRepository.register(
                    username = current.username,
                    password = current.password,
                    confirm = current.confirm,
                )
            }

            when (result) {
                is AuthResult.Success -> {
                    _state.update { it.copy(submitting = false) }
                    _event.value = AuthEvent.SignedIn
                }

                is AuthResult.Failure -> _state.update {
                    it.copy(submitting = false, message = result.error.toMessage())
                }
            }
        }
    }

    fun consumeEvent() {
        _event.value = null
    }

    private fun AuthError.toMessage(): String = when (this) {
        AuthError.USERNAME_INVALID -> "用户名不符合要求"
        AuthError.PASSWORD_WEAK -> "密码强度不足（至少 8 位，含字母和数字）"
        AuthError.PASSWORD_MISMATCH -> "两次输入的密码不一致"
        AuthError.USERNAME_TAKEN -> "该用户名已被占用"
        AuthError.CREDENTIALS_INVALID -> "用户名或密码错误"
        AuthError.UNKNOWN -> "操作失败，请稍后重试"
    }
}
