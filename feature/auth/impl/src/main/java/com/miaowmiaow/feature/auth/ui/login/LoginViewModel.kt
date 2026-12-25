package com.miaowmiaow.feature.auth.ui.login

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.miaowmiaow.core.domain.result.AuthResult
import com.miaowmiaow.core.domain.usecase.LoginUseCase
import com.miaowmiaow.core.navigation.contract.AuthAttemptToken
import com.miaowmiaow.core.navigation.contract.AuthEntryToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 表单提交状态：Loading 驱动遮罩与重复提交守卫；结果通过 [LoginUiEffect] 一次性下发。
 */
sealed interface LoginUiState {
    data object Idle : LoginUiState
    data object Loading : LoginUiState
}

sealed interface LoginUiEffect {
    data class LoggedIn(val message: String, val attempt: AuthAttemptToken?, val commitId: Long) : LoginUiEffect
    data class ShowError(val message: String) : LoginUiEffect
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<LoginUiState>(LoginUiState.Idle)

    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _effects = Channel<LoginUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun login(username: String, password: String, entry: AuthEntryToken? = null) {
        // Loading 期间忽略重复提交：遮罩已在 UI 层拦截，这里再防一层
        // （快速双击、无障碍重复触发、自动化脚本都可能绕过视觉遮罩）。
        if (_uiState.value is LoginUiState.Loading) return
        val attempt = entry?.beginAttempt()
        _uiState.update { LoginUiState.Loading }
        viewModelScope.launch {
            val effect = when (val result = loginUseCase(username, password)) {
                is AuthResult.Success -> LoginUiEffect.LoggedIn(result.message, attempt, result.commitId)
                is AuthResult.Error -> LoginUiEffect.ShowError(result.message)
            }
            // 先回 Idle 再发副作用：失败后必须可重试，且不能让 UI 停在 Loading。
            _uiState.update { LoginUiState.Idle }
            _effects.send(effect)
        }
    }
}