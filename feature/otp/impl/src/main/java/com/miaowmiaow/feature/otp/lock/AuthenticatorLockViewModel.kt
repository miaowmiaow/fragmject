package com.miaowmiaow.feature.otp.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.authenticator.AuthenticatorLockSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 闸门三态：开关未读出前是 [Loading]，绝不能当成「未开启」直接渲染内容。 */
sealed interface AuthenticatorLockGateState {
    data object Loading : AuthenticatorLockGateState

    data object Unlocked : AuthenticatorLockGateState

    /** [canAuthenticate] 为 false 时说明设备当前没有任何可用认证方式，需要给出关闭锁的出口。 */
    data class Locked(val canAuthenticate: Boolean) : AuthenticatorLockGateState
}

/**
 * 导出流程闸门的 ViewModel（每个导航 entry 一个）。
 *
 * 只负责「开关 × 会话 × 设备能力」的合成；生物识别弹窗由 UI 层发起，
 * 结果通过 [onAuthSucceeded] 回写，因此本类不依赖任何 Android 类型，可 JVM 单测。
 */
@HiltViewModel
class AuthenticatorLockViewModel @Inject constructor(
    private val settings: AuthenticatorLockSettings,
    private val session: AuthenticatorLockSession,
    private val capability: BiometricCapability,
) : ViewModel() {

    init {
        // 新 entry 创建时结算「离开导出流程是否已超过宽限期」：放在属性初始化之前，
        // 保证闸门的首次状态已经是正确的一侧，不会先渲染一帧内容。
        session.onGateEntered()
    }

    private val enabled: StateFlow<Boolean?> = settings.observeEnabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * 设备能力缓存：认证弹窗报「无可用认证方式」时翻成 false；
     * 回到前台（ON_START）再重新探测一次，避免用户中途改了锁屏设置后一直卡在不可用态。
     */
    private val canAuthenticate = MutableStateFlow(capability.canAuthenticate())

    /**
     * 闸门状态。
     *
     * 用 `Eagerly` 而不是 `WhileSubscribed`：VM 随导航 entry 存活，若上游在离开页面 5s 后停止，
     * 期间「退后台 → 会话锁定」不会写回 state；重新进入时会先闪一帧旧的「已解锁」验证码。
     */
    val state: StateFlow<AuthenticatorLockGateState> = combine(
        enabled,
        session.unlocked,
        canAuthenticate,
    ) { isEnabled, isUnlocked, canAuth ->
        when {
            isEnabled == null -> AuthenticatorLockGateState.Loading
            !isEnabled -> AuthenticatorLockGateState.Unlocked
            isUnlocked -> AuthenticatorLockGateState.Unlocked
            else -> AuthenticatorLockGateState.Locked(canAuthenticate = canAuth)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AuthenticatorLockGateState.Loading)

    fun onGateAttached() = session.onGateAttached()

    fun onGateDetached() = session.onGateDetached()

    fun onAuthSucceeded() = session.unlock()

    fun onAppBackground() = session.onAppBackground()

    fun onAppForeground() = session.onAppForeground()

    /** ON_START 已同步结算会话；不等派生 Flow 更新即可拒绝前台首帧或迟到的渲染回调。 */
    internal fun canRenderExport(): Boolean = when (enabled.value) {
        null -> false
        false -> true
        true -> session.unlocked.value
    }

    fun refreshCapability() {
        canAuthenticate.value = capability.canAuthenticate()
    }

    fun onAuthenticatorUnavailable() {
        canAuthenticate.value = false
    }

    /** 设备没有可用认证方式时的唯一出口：关闭锁，否则用户永远进不来。 */
    fun disableLock() {
        viewModelScope.launch {
            if (!settings.setEnabled(false)) {
                android.util.Log.w("AuthenticatorLock", "disableLock write failed")
            }
        }
    }
}
