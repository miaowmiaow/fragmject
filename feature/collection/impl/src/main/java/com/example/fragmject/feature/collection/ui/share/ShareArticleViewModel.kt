package com.example.fragmject.feature.collection.ui.share

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.example.fragmject.core.domain.repository.MyRepository
import com.example.fragmject.core.ui.text.UiText
import com.example.fragmject.feature.collection.impl.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShareArticleUiState(
    val isLoading: Boolean = false,
    val success: Boolean = false,
    val message: UiText? = null,
    val title: String = "",
    val link: String = "",
)

@HiltViewModel
class ShareArticleViewModel @Inject constructor(
    private val myRepository: MyRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShareArticleUiState())

    val uiState: StateFlow<ShareArticleUiState> = _uiState.asStateFlow()

    fun resetMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun updateTitle(title: String) {
        _uiState.update { it.copy(title = title) }
    }

    fun updateLink(link: String) {
        _uiState.update { it.copy(link = link) }
    }

    /**
     * 提交分享：表单校验（标题 / 链接判空）下沉到 ViewModel，
     * 校验失败时通过 [ShareArticleUiState.message] 反馈，由 UI 层 Snackbar 展示。
     */
    fun submit() {
        val current = _uiState.value
        if (current.title.isBlank()) {
            _uiState.update { it.copy(message = UiText.Res(R.string.collection_share_title_required)) }
            return
        }
        if (current.link.isBlank()) {
            _uiState.update { it.copy(message = UiText.Res(R.string.collection_share_link_required)) }
            return
        }
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val response = myRepository.shareArticle(current.title, current.link)
            _uiState.update {
                if (response.success) {
                    // 成功：显式置 success=true，空消息回退默认文案
                    it.copy(
                        isLoading = false,
                        success = true,
                        message = if (response.message.isBlank()) {
                            UiText.Res(R.string.collection_share_success)
                        } else {
                            UiText.Raw(response.message)
                        },
                    )
                } else {
                    // 失败分支同样要兜底文案：空消息会让 UI Snackbar 显示空白
                    it.copy(
                        isLoading = false,
                        success = false,
                        message = if (response.message.isBlank()) {
                            UiText.Res(R.string.collection_share_failed_default)
                        } else {
                            UiText.Raw(response.message)
                        },
                    )
                }
            }
        }
    }
}
