package com.miaowmiaow.feature.collection.ui.share

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.miaowmiaow.core.domain.repository.MyRepository
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.collection.impl.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShareArticleUiState(
    val isLoading: Boolean = false,
    val title: String = "",
    val link: String = "",
)

sealed interface ShareArticleUiEffect {
    data object Shared : ShareArticleUiEffect
    data class ShowError(val message: UiText) : ShareArticleUiEffect
}

@HiltViewModel
class ShareArticleViewModel @Inject constructor(
    private val myRepository: MyRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShareArticleUiState())

    val uiState: StateFlow<ShareArticleUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ShareArticleUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun updateTitle(title: String) {
        _uiState.update { it.copy(title = title) }
    }

    fun updateLink(link: String) {
        _uiState.update { it.copy(link = link) }
    }

    /**
     * 提交分享：表单校验（标题 / 链接判空）下沉到 ViewModel，
     * 校验失败时通过 [ShareArticleUiEffect.ShowError] 反馈，由 UI 层 Snackbar 展示。
     */
    fun submit() {
        val current = _uiState.value
        if (current.title.isBlank()) {
            _effects.trySend(
                ShareArticleUiEffect.ShowError(UiText.Res(R.string.collection_share_title_required)),
            )
            return
        }
        if (current.link.isBlank()) {
            _effects.trySend(
                ShareArticleUiEffect.ShowError(UiText.Res(R.string.collection_share_link_required)),
            )
            return
        }
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val response = myRepository.shareArticle(current.title, current.link)
            _uiState.update { it.copy(isLoading = false) }
            if (response.success) {
                _effects.send(ShareArticleUiEffect.Shared)
            } else {
                // 失败分支必须兜底文案：空消息会让 UI Snackbar 显示空白
                val message = if (response.message.isBlank()) {
                    UiText.Res(R.string.collection_share_failed_default)
                } else {
                    UiText.Raw(response.message)
                }
                _effects.send(ShareArticleUiEffect.ShowError(message))
            }
        }
    }
}
