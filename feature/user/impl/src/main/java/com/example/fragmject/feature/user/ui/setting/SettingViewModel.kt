package com.example.fragmject.feature.user.ui.setting

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fragmject.core.domain.repository.FontScaleRepository
import com.example.fragmject.core.domain.repository.ThemeRepository
import com.example.fragmject.core.domain.repository.UserRepository
import com.example.fragmject.core.ui.text.UiText
import com.example.fragmject.feature.user.impl.R
import com.example.fragmject.core.domain.system.SystemStorage
import com.example.fragmject.core.domain.text.FontScale
import com.example.fragmject.core.domain.usecase.LogoutResult
import com.example.fragmject.core.domain.usecase.LogoutUseCase
import com.example.fragmject.core.model.User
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
    data object Loading : SettingUiState
    data class Success(
        val user: User? = null,
        val darkTheme: Boolean = false,
        val bodyFontSp: Float = FontScale.DEFAULT_BODY_SP,
    ) : SettingUiState
}

sealed interface SettingEvent {
    data object LogoutSucceeded : SettingEvent

    /** 远端已退出但本地清理失败：留在当前页提示，不按「完全成功」导航。 */
    data object LogoutPartiallySucceeded : SettingEvent

    data object LogoutFailed : SettingEvent
    data class CacheClearFailed(val message: UiText) : SettingEvent
}

// Screen accessors
val SettingUiState.user get() = (this as? SettingUiState.Success)?.user
val SettingUiState.darkTheme get() = (this as? SettingUiState.Success)?.darkTheme ?: false
val SettingUiState.bodyFontSp get() = (this as? SettingUiState.Success)?.bodyFontSp ?: FontScale.DEFAULT_BODY_SP
val SettingUiState.isLoading get() = this is SettingUiState.Loading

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

    private val _events = Channel<SettingEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** 缓存大小展示文本；读写经由 [SystemStorage]，UI 不接触缓存目录。 */
    val cacheSizeText: StateFlow<String> get() = systemStorage.cacheSizeText

    /** 是否正在清理缓存：用于禁用入口，避免重复触发清理。 */
    val isClearing: StateFlow<Boolean> get() = systemStorage.isClearing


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
        viewModelScope.launch { themeRepo.setDarkTheme(darkTheme) }
    }

    /** 正文字号：滑块松手时提交，越界夹紧由 FontScaleRepository 兜住。 */
    fun updateBodyFontSp(sp: Float) {
        viewModelScope.launch { fontScaleRepo.setBodyFontSp(sp) }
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
                _events.send(SettingEvent.CacheClearFailed(message))
            }
        }
    }

    fun logout() {
        _uiState.update { SettingUiState.Loading }
        viewModelScope.launch {
            try {
                when (logoutUseCase()) {
                    LogoutResult.COMPLETE -> {
                        restoreSuccessState()
                        _events.send(SettingEvent.LogoutSucceeded)
                    }
                    LogoutResult.REMOTE_ONLY -> {
                        restoreSuccessState()
                        _events.send(SettingEvent.LogoutPartiallySucceeded)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 不只 catch IOException：本地清理可能抛 SQLiteException / IllegalStateException，
                // 漏掉会让页面永久停在 Loading，甚至让异常冒泡到 viewModelScope 导致崩溃。
                Log.e(TAG, "logout failed", e)
                restoreSuccessState()
                _events.send(SettingEvent.LogoutFailed)
            }
        }
    }

    private fun restoreSuccessState() {
        _uiState.updateSuccess { it }
    }

    private companion object {
        const val TAG = "SettingViewModel"
    }
}

/** 仅服务本 ViewModel 的状态更新：Loading 时先回退到空 Success 再执行 block。 */
private inline fun MutableStateFlow<SettingUiState>.updateSuccess(
    block: (SettingUiState.Success) -> SettingUiState.Success,
) {
    update { block(it as? SettingUiState.Success ?: SettingUiState.Success()) }
}
