package com.example.fragmject.feature.user.ui.websetting

import com.example.fragmject.core.domain.system.WebLinkOpenSettings
import com.example.fragmject.core.webview.settings.WebCacheSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网页设置页：三个开关的默认值与写入透传。 */
class WebSettingViewModelTest {

    @Test
    fun `defaults preserve current behavior with private pages off`() {
        val viewModel = WebSettingViewModel(
            webCacheSettings = FakeWebCacheSettings(),
            webLinkOpenSettings = FakeWebLinkOpenSettings(),
        )

        assertTrue(viewModel.credentialedCacheEnabled.value)
        assertTrue(viewModel.openInNewPage.value)
        assertFalse(viewModel.privatePageCachingEnabled.value)
    }

    @Test
    fun `switches forward to their stores`() {
        val cacheSettings = FakeWebCacheSettings()
        val linkSettings = FakeWebLinkOpenSettings()
        val viewModel = WebSettingViewModel(cacheSettings, linkSettings)

        viewModel.setCredentialedCacheEnabled(false)
        viewModel.setPrivatePageCachingEnabled(true)
        viewModel.setOpenInNewPage(false)

        assertFalse(cacheSettings.credentialedCachingEnabled.value)
        assertTrue(cacheSettings.privatePageCachingEnabled.value)
        assertFalse(linkSettings.openInNewPage.value)
    }
}

private class FakeWebCacheSettings : WebCacheSettings {
    private val credentialed = MutableStateFlow(true)
    private val privatePage = MutableStateFlow(false)

    override val credentialedCachingEnabled: StateFlow<Boolean> = credentialed
    override val privatePageCachingEnabled: StateFlow<Boolean> = privatePage

    override val credentialedNotice: StateFlow<Boolean> = MutableStateFlow(false)

    override fun setCredentialedCachingEnabled(enabled: Boolean) {
        credentialed.value = enabled
    }

    override fun setPrivatePageCachingEnabled(enabled: Boolean) {
        privatePage.value = enabled
    }

    override fun consumeCredentialedNotice() = Unit

    override fun notifyCredentialedCacheUsed() = Unit
}

private class FakeWebLinkOpenSettings : WebLinkOpenSettings {
    private val state = MutableStateFlow(true)
    override val openInNewPage: StateFlow<Boolean> = state

    override fun setOpenInNewPage(value: Boolean) {
        state.value = value
    }
}
