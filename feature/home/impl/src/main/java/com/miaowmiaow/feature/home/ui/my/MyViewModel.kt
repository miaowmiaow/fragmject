package com.miaowmiaow.feature.home.ui.my

import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.model.User
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyUiState(
    val user: User = User(id = 0, username = "", nickname = ""),
    val authStatus: AuthStatus = AuthStatus.UNKNOWN,
)

@HiltViewModel
class MyViewModel @Inject constructor(
    private val userRepo: UserRepository,
    authState: AuthState,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyUiState())
    val uiState: StateFlow<MyUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            userRepo.observeCurrentUser().collect { user ->
                _uiState.update {
                    it.copy(user = user ?: User(id = 0, username = "", nickname = ""))
                }
            }
        }
        viewModelScope.launch {
            authState.status.collect { status ->
                _uiState.update { it.copy(authStatus = status) }
            }
        }
    }
}
