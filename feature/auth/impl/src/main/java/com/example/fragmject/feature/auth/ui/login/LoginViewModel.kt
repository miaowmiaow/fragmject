package com.example.fragmject.feature.auth.ui.login

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.example.fragmject.core.domain.result.AuthResult
import com.example.fragmject.core.domain.usecase.LoginUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * NiA 风格 sealed UiState：穷举所有状态，消除 boolean 标志。
 */
sealed interface LoginUiState {
    data object Idle : LoginUiState
    data object Loading : LoginUiState
    data class Success(val message: String) : LoginUiState
    data class Error(val message: String) : LoginUiState
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<LoginUiState>(LoginUiState.Idle)

    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun resetMessage() {
        _uiState.update { LoginUiState.Idle }
    }

    fun login(username: String, password: String) {
        // Loading 期间忽略重复提交：遮罩已在 UI 层拦截，这里再防一层
        // （快速双击、无障碍重复触发、自动化脚本都可能绕过视觉遮罩）。
        if (_uiState.value is LoginUiState.Loading) return
        _uiState.update { LoginUiState.Loading }
        viewModelScope.launch {
            when (val result = loginUseCase(username, password)) {
                is AuthResult.Success -> _uiState.update { LoginUiState.Success(result.message) }
                is AuthResult.Error -> _uiState.update { LoginUiState.Error(result.message) }
            }
        }
    }
}