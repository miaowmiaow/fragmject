package com.example.fragmject.feature.authenticator.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fragmject.core.domain.authenticator.AuthenticatorLockSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 锁设置弹窗的 ViewModel。
 *
 * 开启与关闭的认证都在弹窗里完成，本类只负责落盘。
 * 注意：开启**不**顺带解锁当前会话——列表页不加锁，若在这里授予会话，
 * 用户开启后离开页面再回来（期间没有任何 gate 录入失效时间）就可能直接进入导出。
 * 下一次进入导出流程时仍会单独认证。
 * `enabled` 的初始值保持 null，UI 据此把开关置灰，避免加载期间被误触。
 */
@HiltViewModel
class AuthenticatorLockSettingsViewModel @Inject constructor(
    private val settings: AuthenticatorLockSettings,
    private val capability: BiometricCapability,
) : ViewModel() {

    val enabled: StateFlow<Boolean?> = settings.observeEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun canAuthenticate(): Boolean = capability.canAuthenticate()

    fun enable() {
        viewModelScope.launch { settings.setEnabled(true) }
    }

    fun disable() {
        viewModelScope.launch { settings.setEnabled(false) }
    }
}
