package com.miaowmiaow.feature.user.ui.setting

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.repository.FontScaleRepository
import com.miaowmiaow.core.domain.repository.ThemeRepository
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.user.impl.R
import com.miaowmiaow.core.domain.system.SystemStorage
import com.miaowmiaow.core.domain.text.FontScale
import com.miaowmiaow.core.domain.usecase.LogoutResult
import com.miaowmiaow.core.domain.usecase.LogoutUseCase
import com.miaowmiaow.core.model.User
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SettingUiState {
    data class Success(
        val user: User? = null,
        val darkTheme: Boolean = false,
        val bodyFontSp: Float = FontScale.DEFAULT_BODY_SP,
    ) : SettingUiState
}

sealed interface SettingUiEffect {
    data object LogoutSucceeded : SettingUiEffect

    /** 远端已退出但本地清理失败：留在当前页提示，不按「完全成功」导航。 */
    data object LogoutPartiallySucceeded : SettingUiEffect

    data object LogoutFailed : SettingUiEffect
    data class CacheClearFailed(val message: UiText) : SettingUiEffect

    /** 用户主动修改的设置写入失败（KV 写入返回 false）。 */
    data class SettingSaveFailed(val message: UiText) : SettingUiEffect
}

// Screen accessors
val SettingUiState.user get() = (this as? SettingUiState.Success)?.user
val SettingUiState.darkTheme get() = (this as? SettingUiState.Success)?.darkTheme ?: false
val SettingUiState.bodyFontSp get() = (this as? SettingUiState.Success)?.bodyFontSp ?: FontScale.DEFAULT_BODY_SP

@HiltViewModel
class SettingViewModel @Inject constructor(
    private val userRepo: UserRepository,
    private val logoutUseCase: LogoutUseCase,
    private val themeRepo: ThemeRepository,
    private val fontScaleRepo: FontScaleRepository,
    private val systemStorage: SystemStorage,
) : ViewModel() {

    private val _uiState = MutableStateFlow<SettingUiState>(SettingUiState.Success())
    val uiState: StateFlow<SettingUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SettingUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    /** 缓存大小展示文本；读写经由 [SystemStorage]，UI 不接触缓存目录。 */
    val cacheSizeText: StateFlow<String> get() = systemStorage.cacheSizeText

    /** 是否正在清理缓存：用于禁用入口，避免重复触发清理。 */
    val isClearing: StateFlow<Boolean> get() = systemStorage.isClearing

    /** 是否正在登出：独立于页面数据，避免 Loading 覆盖 user / 主题 / 字号等已展示内容。 */
    private val _isLoggingOut = MutableStateFlow(false)
    val isLoggingOut: StateFlow<Boolean> = _isLoggingOut.asStateFlow()


    init {
        viewModelScope.launch {
            userRepo.observeCurrentUser().collect { user ->
                _uiState.updateSuccess { it.copy(user = user) }
            }
        }
        viewModelScope.launch {
            themeRepo.observeDarkTheme().collect { dark ->
                _uiState.updateSuccess { it.copy(darkTheme = dark) }
            }
        }
        viewModelScope.launch {
            fontScaleRepo.observeBodyFontSp().collect { sp ->
                _uiState.updateSuccess { it.copy(bodyFontSp = sp) }
            }
        }
        viewModelScope.launch { systemStorage.refreshCacheSize() }
    }

    fun updateDarkTheme(darkTheme: Boolean) {
        viewModelScope.launch {
            if (!themeRepo.setDarkTheme(darkTheme)) {
                _effects.send(SettingUiEffect.SettingSaveFailed(UiText.Res(R.string.user_setting_save_failed)))
            }
        }
    }

    /** 正文字号：滑块松手时提交，越界夹紧由 FontScaleRepository 兜住。 */
    fun updateBodyFontSp(sp: Float) {
        viewModelScope.launch {
            if (!fontScaleRepo.setBodyFontSp(sp)) {
                _effects.send(SettingUiEffect.SettingSaveFailed(UiText.Res(R.string.user_setting_save_failed)))
            }
        }
    }


    /** 刷新缓存大小显示：读写经由 [SystemStorage]，UI 不接触缓存目录。 */
    fun refreshCacheSize() {
        viewModelScope.launch { systemStorage.refreshCacheSize() }
    }

    /** 清除缓存：清理范围等业务规则由 [SystemStorage] 实现承担。 */
    fun clearCache() {
        viewModelScope.launch {
            val result = systemStorage.clearCache()
            if (!result.success) {
                val message = if (result.message.isBlank()) {
                    UiText.Res(R.string.user_cache_clear_failed)
                } else {
                    UiText.Raw(result.message)
                }
                _effects.send(SettingUiEffect.CacheClearFailed(message))
            }
        }
    }

    fun logout() {
        // 防重：登出进行中重复点击直接忽略
        if (!_isLoggingOut.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                when (logoutUseCase()) {
                    LogoutResult.COMPLETE -> _effects.send(SettingUiEffect.LogoutSucceeded)
                    LogoutResult.REMOTE_ONLY -> _effects.send(SettingUiEffect.LogoutPartiallySucceeded)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 不只 catch IOException：本地清理可能抛 SQLiteException / IllegalStateException，
                // 漏掉会让异常冒泡到 viewModelScope 导致崩溃。
                Log.e(TAG, "logout failed", e)
                _effects.send(SettingUiEffect.LogoutFailed)
            } finally {
                // 成功 / 失败 / 取消都复位，避免按钮永久禁用
                _isLoggingOut.value = false
            }
        }
    }

    private companion object {
        const val TAG = "SettingViewModel"
    }
}

/** 仅服务本 ViewModel 的状态更新：保留已展示数据，不做空态回退。 */
private inline fun MutableStateFlow<SettingUiState>.updateSuccess(
    block: (SettingUiState.Success) -> SettingUiState.Success,
) {
    update { block(it as SettingUiState.Success) }
}
