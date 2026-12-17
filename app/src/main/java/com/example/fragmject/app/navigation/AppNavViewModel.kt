package com.example.fragmject.app.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.example.fragmject.core.domain.AuthState
import com.example.fragmject.core.domain.AuthStatus
import com.example.fragmject.core.domain.session.SessionExpiryNotifier
import com.example.fragmject.core.domain.usecase.AuthSessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 导航层 ViewModel：提供当前登录状态与导航守卫相关的暂存态。
 *
 * 通过 core:domain 的 [AuthState] 契约获取登录态，不再直接依赖 UserRepository 或 User。
 *
 * 状态作用域约定：下面两个暂存态都采用「配置变更保留、进程死亡放弃」的普通 [mutableStateOf]
 * 而非 SavedStateHandle——进程死亡后登录态会重新初始化，暂存的回跳意图随之作废是预期行为。
 */
@HiltViewModel
class AppNavViewModel @Inject constructor(
    authState: AuthState,
    sessionExpiryNotifier: SessionExpiryNotifier,
    authSessionCoordinator: AuthSessionCoordinator,
) : ViewModel() {

    val authStatus: StateFlow<AuthStatus> = authState.status

    /**
     * 服务端会话失效标记。
     *
     * 导航层观察到 true 后跳登录页并调用 [consumeSessionExpired] 复位；
     * 用 StateFlow 而不是一次性事件，保证 Activity 在后台时发生的失效，回到前台仍能被消费。
     */
    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    /**
     * 未登录状态下服务端返回 -1001（例如未登录直接点收藏）的引导登录标记。
     *
     * 与 [sessionExpired] 区分：本地原本就没有会话，不能提示「登录已过期」，
     * 只需把用户带到登录页。
     */
    private val _loginRequired = MutableStateFlow(false)
    val loginRequired: StateFlow<Boolean> = _loginRequired.asStateFlow()

    init {
        viewModelScope.launch {
            sessionExpiryNotifier.expired.collect {
                if (authStatus.value == AuthStatus.LOGGED_IN) {
                    // 先清本地会话再置位：登录页首帧就不应再看到上一账号的 user 行。
                    authSessionCoordinator.invalidateSession()
                    _sessionExpired.value = true
                } else {
                    _loginRequired.value = true
                }
            }
        }
    }

    internal fun consumeSessionExpired() {
        _sessionExpired.value = false
    }

    internal fun consumeLoginRequired() {
        _loginRequired.value = false
    }

    /** 登录态尚未确定（UNKNOWN）时暂存的受保护目标，待登录态确定后放行或转登录。 */
    internal val deferredNavigationState = mutableStateOf<NavKey?>(null)

    /** 需要登录时暂存的待回跳目标（登录成功后回跳）。 */
    private val _pendingRedirect = mutableStateOf<NavKey?>(null)

    internal fun setPendingRedirect(key: NavKey) {
        _pendingRedirect.value = key
    }

    internal fun clearPendingRedirect() {
        _pendingRedirect.value = null
    }

    /** 取出并清空待回跳目标（一次性消费，避免重复回跳）。 */
    internal fun consumePendingRedirect(): NavKey? =
        _pendingRedirect.value.also { _pendingRedirect.value = null }
}
