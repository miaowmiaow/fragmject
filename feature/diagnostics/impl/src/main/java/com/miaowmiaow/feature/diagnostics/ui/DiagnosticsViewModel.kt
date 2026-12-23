package com.miaowmiaow.feature.diagnostics.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLogDetail
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsRepository
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsState
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.diagnostics.impl.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DiagnosticsUiEffect {
    data class ShowMessage(val message: UiText) : DiagnosticsUiEffect
}

/**
 * 诊断页状态与动作。
 *
 * 只依赖领域端口：开关、清除、读取摘要/详情均在 IO 侧完成；当前版本没有上传动作。
 * 预览详情放在独立 [StateFlow] 中，关闭弹窗即清空，避免把整段堆栈长期留在 UI 状态。
 */
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val repository: DiagnosticsRepository,
) : ViewModel() {

    val state: StateFlow<DiagnosticsState> = repository.state

    /** 最近一次刷新是否失败（页面可据此展示错误态）。 */
    val loadFailed: StateFlow<Boolean> = repository.state
        .map { it.loadFailed }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _detail = MutableStateFlow<DiagnosticsLogDetail?>(null)
    val detail: StateFlow<DiagnosticsLogDetail?> = _detail.asStateFlow()

    private val _effects = Channel<DiagnosticsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                repository.refresh()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                _effects.send(
                    DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_load_failed)),
                )
            }
        }
    }

    fun setCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                val result = repository.setCaptureEnabled(enabled)
                if (!result.success) {
                    _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_toggle_failed)))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_toggle_failed)))
            }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            try {
                val result = repository.clearAll()
                val message = if (result.success) {
                    R.string.user_diagnostics_clear_success
                } else {
                    R.string.user_diagnostics_clear_failed
                }
                _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(message)))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_clear_failed)))
            }
        }
    }

    fun openDetail(id: String) {
        viewModelScope.launch {
            try {
                val loaded = repository.readDetail(id)
                if (loaded == null) {
                    _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_read_failed)))
                } else {
                    _detail.value = loaded
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                _effects.send(DiagnosticsUiEffect.ShowMessage(UiText.res(R.string.user_diagnostics_read_failed)))
            }
        }
    }

    fun dismissDetail() {
        _detail.value = null
    }
}
