package com.miaowmiaow.feature.auth.ui.register

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.miaowmiaow.core.domain.result.AuthResult
import com.miaowmiaow.core.domain.usecase.RegisterUseCase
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
 * 表单提交状态：Loading 驱动遮罩与重复提交守卫；结果通过 [RegisterUiEffect] 一次性下发。
 */
sealed interface RegisterUiState {
    data object Idle : RegisterUiState
    data object Loading : RegisterUiState
}

sealed interface RegisterUiEffect {
    data class Registered(val message: String, val attempt: AuthAttemptToken?, val commitId: Long) : RegisterUiEffect
    data class ShowError(val message: String) : RegisterUiEffect
}

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val registerUseCase: RegisterUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<RegisterUiState>(RegisterUiState.Idle)

    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    private val _effects = Channel<RegisterUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun register(username: String, password: String, repassword: String, entry: AuthEntryToken? = null) {
        // Loading 期间忽略重复提交；与 LoginViewModel 保持同一道防线。
        if (_uiState.value is RegisterUiState.Loading) return
        val attempt = entry?.beginAttempt()
        _uiState.update { RegisterUiState.Loading }
        viewModelScope.launch {
            val effect = when (val result = registerUseCase(username, password, repassword)) {
                is AuthResult.Success -> RegisterUiEffect.Registered(result.message, attempt, result.commitId)
                is AuthResult.Error -> RegisterUiEffect.ShowError(result.message)
            }
            // 先回 Idle 再发副作用：失败后必须可重试，且不能让 UI 停在 Loading。
            _uiState.update { RegisterUiState.Idle }
            _effects.send(effect)
        }
    }
}