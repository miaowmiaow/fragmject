package com.example.fragmject.feature.user.ui.websetting

import androidx.lifecycle.ViewModel
import com.example.fragmject.core.domain.system.WebLinkOpenSettings
import com.example.fragmject.core.webview.settings.WebCacheSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** 网页设置页：登录态资源缓存、链接打开方式、登录页面 HTML 缓存。 */
@HiltViewModel
class WebSettingViewModel @Inject constructor(
    private val webCacheSettings: WebCacheSettings,
    private val webLinkOpenSettings: WebLinkOpenSettings,
) : ViewModel() {

    val credentialedCacheEnabled: StateFlow<Boolean> = webCacheSettings.credentialedCachingEnabled
    val privatePageCachingEnabled: StateFlow<Boolean> = webCacheSettings.privatePageCachingEnabled
    val openInNewPage: StateFlow<Boolean> = webLinkOpenSettings.openInNewPage

    fun setCredentialedCacheEnabled(enabled: Boolean) {
        webCacheSettings.setCredentialedCachingEnabled(enabled)
    }

    fun setPrivatePageCachingEnabled(enabled: Boolean) {
        webCacheSettings.setPrivatePageCachingEnabled(enabled)
    }

    fun setOpenInNewPage(value: Boolean) {
        webLinkOpenSettings.setOpenInNewPage(value)
    }
}
