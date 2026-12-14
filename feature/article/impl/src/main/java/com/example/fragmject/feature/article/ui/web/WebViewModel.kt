package com.example.fragmject.feature.article.ui.web

import com.example.fragmject.core.webview.WebViewCommons
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fragmject.core.domain.repository.HistoryRepository
import com.example.fragmject.core.domain.repository.MediaRepository
import com.example.fragmject.core.domain.system.WebLinkOpenSettings
import com.example.fragmject.core.model.History
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Web 页的 ViewModel：承载书签状态、浏览历史写入与媒体交互编排。
 *
 * 图片保存的 repository 调用收拢到这里，
 * Composable 只负责对话框状态与 Toast 反馈，不再直接触碰领域端口。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WebViewModel @Inject constructor(
    private val historyRepo: HistoryRepository,
    private val mediaRepository: MediaRepository,
    webLinkOpenSettings: WebLinkOpenSettings,
) : ViewModel() {

    private val _bookmark = MutableStateFlow<History?>(null)
    val bookmark: StateFlow<History?> = _bookmark.asStateFlow()

    /** 网页内链接打开方式：新开页（默认）或原地跳转。 */
    val openInNewPage: StateFlow<Boolean> = webLinkOpenSettings.openInNewPage

    private val currentUrl = MutableStateFlow("")

    init {
        viewModelScope.launch {
            currentUrl
                .filter { it.isNotBlank() }
                .flatMapLatest { url -> historyRepo.observeBookmark(url) }
                .collect { _bookmark.value = it }
        }
    }

    fun init(url: String) {
        if (currentUrl.value == url) return
        currentUrl.value = url
    }

    fun toggleBookmark(title: String, url: String) {
        viewModelScope.launch {
            val current = _bookmark.value
            if (current != null) historyRepo.deleteHistory(current)
            else historyRepo.setBookmark(title, url)
        }
    }

    private var lastRecordedTitle: String? = null
    private var lastRecordedUrl: String? = null

    /**
     * 记录浏览历史。
     *
     * WebChromeClient 的 `onReceivedTitle` 在页面加载过程中可能回调多次（SPA 改标题也会再触发）；
     * 同标题同 URL 的重复写入只会让 History 表整体失效、触发所有历史 Flow 重查，因此在这里去重。
     * 标题真正变化时仍会覆盖写入，保留最新标题。
     */
    fun recordBrowseVisit(title: String, url: String) {
        if (title == lastRecordedTitle && url == lastRecordedUrl) return
        lastRecordedTitle = title
        lastRecordedUrl = url
        viewModelScope.launch { historyRepo.recordBrowseVisit(title, url) }
    }

    /** 保存图片：URL 走下载保存，base64 走解码保存，结果通过 [onResult] 回传。 */
    fun saveImage(extra: String?, onResult: (Boolean) -> Unit) {
        if (extra == null) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            val result = if (WebViewCommons.isHttpUrl(extra)) {
                mediaRepository.saveImageToAlbum(extra)
            } else {
                mediaRepository.saveBase64ImageToAlbum(extra)
            }
            onResult(result.success)
        }
    }
}