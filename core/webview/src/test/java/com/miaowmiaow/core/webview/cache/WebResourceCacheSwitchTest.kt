package com.miaowmiaow.core.webview.cache

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import com.miaowmiaow.core.android.platform.app.AppCoroutineScope
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.webview.settings.WebCacheSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 网页缓存总开关关闭后，拦截链必须直接放行给 WebView：不判定可缓存、不读命中、不触发填充。
 * 缓存填充侧的开关检查见 [WebResourceFetcherTest]。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebResourceCacheSwitchTest {

    @Test
    fun `master switch off bypasses cache reads and fills`() {
        val context = RuntimeEnvironment.getApplication()
        val settings = SwitchSettings()
        val manager = createManager(context, settings)

        assertTrue(manager.isCacheableHtml(htmlRequest()))
        assertTrue(manager.isCacheableResource(imageRequest()))

        settings.webCache.value = false
        assertFalse(manager.isCacheableHtml(htmlRequest()))
        assertFalse(manager.isCacheableResource(imageRequest()))
        assertNull(manager.cacheHtmlRequest(context, htmlRequest()))
        assertNull(manager.cacheResourceRequest(context, imageRequest(), referer = null))
    }

    private fun createManager(context: Context, settings: WebCacheSettings): WebResourceCacheManager {
        val downloader = NoopDownloadRepository()
        val cookieStore = NoopCookieStore()
        return WebResourceCacheManager(
            appContext = context,
            downloader = downloader,
            cookieStore = cookieStore,
            fetcher = WebResourceFetcher(downloader, cookieStore, settings),
            settings = settings,
            appScope = AppCoroutineScope(),
        )
    }

    private fun htmlRequest(): WebResourceRequest = FakeWebResourceRequest(
        url = "https://www.wanandroid.com/blog/show/2",
        isForMainFrame = true,
        headers = mapOf("Accept" to "text/html,application/xhtml+xml"),
    )

    private fun imageRequest(): WebResourceRequest = FakeWebResourceRequest(
        url = "https://cdn.example.com/a.png",
        isForMainFrame = false,
        headers = emptyMap(),
    )
}

private class FakeWebResourceRequest(
    private val url: String,
    private val isForMainFrame: Boolean,
    private val headers: Map<String, String>,
) : WebResourceRequest {
    override fun getUrl(): Uri = Uri.parse(url)
    override fun isForMainFrame(): Boolean = isForMainFrame
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = "GET"
    override fun getRequestHeaders(): MutableMap<String, String> = headers.toMutableMap()
}

private class SwitchSettings : WebCacheSettings {
    val webCache = MutableStateFlow(true)
    override val webCacheEnabled: StateFlow<Boolean> = webCache
    override val credentialedCachingEnabled: StateFlow<Boolean> = MutableStateFlow(true)
    override val privatePageCachingEnabled: StateFlow<Boolean> = MutableStateFlow(false)
    override val credentialedNotice: StateFlow<Boolean> = MutableStateFlow(false)
    override fun setWebCacheEnabled(enabled: Boolean) {
        webCache.value = enabled
    }
    override fun setCredentialedCachingEnabled(enabled: Boolean) = Unit
    override fun setPrivatePageCachingEnabled(enabled: Boolean) = Unit
    override fun consumeCredentialedNotice() = Unit
    override fun notifyCredentialedCacheUsed() = Unit
}

private class NoopDownloadRepository : DownloadRepository {
    override suspend fun download(
        url: String,
        savePath: String,
        fileName: String,
        headers: Map<String, String>,
    ): SimpleResult = SimpleResult(success = false)

    override suspend fun downloadResource(
        url: String,
        savePath: String,
        fileName: String,
        headers: Map<String, String>,
    ): DownloadResource = DownloadResource(SimpleResult(success = false))
}

private class NoopCookieStore : CookieStore {
    override fun getCookie(url: String): String? = null
    override fun setCookie(url: String, value: String) = Unit
    override fun flush() = Unit
    override suspend fun clearSession() = Unit
}
