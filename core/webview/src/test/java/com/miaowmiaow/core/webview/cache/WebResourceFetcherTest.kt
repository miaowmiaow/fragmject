package com.miaowmiaow.core.webview.cache

import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.webview.settings.WebCacheSettings
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 缓存填充的开关必须覆盖「已经判定需要登录态」的主机。
 *
 * 旧实现只在首次探测时检查开关；一旦某主机被记为 `true`，关闭开关后仍会继续带
 * Cookie 生成 `.cred` 条目，磁盘上留下上一账号的内容。同时，开关在启动时就是
 * false（上次退出前已关闭）也必须清理，不能只监听后续变化。
 */
class WebResourceFetcherTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `disabled switch is not bypassed by a previous credentialed host decision`() = runBlocking {
        val cacheDir = temporaryFolder.newFolder("web_cache")
        val settings = FakeSettings(enabled = true)
        val downloader = CredentialOnlyDownloader()
        val fetcher = WebResourceFetcher(
            downloader = downloader,
            cookieStore = FakeCookieStore("session=alice"),
            settings = settings,
        )
        val url = "https://cdn.example.com/app.css"
        val host = "cdn.example.com"

        // 第一次：匿名失败 → 带凭据成功，主机被记住为 true
        assertTrue(fetcher.fetch(cacheDir.path, url, null, emptyMap(), host))
        assertTrue("首次探测必须尝试过带凭据下载", downloader.calls.any { it["Cookie"] != null })

        // 关闭开关后：不能再用「主机需要登录态」的旧结论绕过开关
        settings.enabled.value = false
        assertFalse(fetcher.fetch(cacheDir.path, url, null, emptyMap(), host))
        assertNull("开关关闭时不得发送 Cookie", downloader.calls.last()["Cookie"])
    }

    @Test
    fun `master switch off skips any cache fill`() = runBlocking {
        val cacheDir = temporaryFolder.newFolder("web_cache_master_off")
        val settings = FakeSettings(enabled = true).apply { webCache.value = false }
        val downloader = CredentialOnlyDownloader()
        val fetcher = WebResourceFetcher(
            downloader = downloader,
            cookieStore = FakeCookieStore("session=alice"),
            settings = settings,
        )

        assertFalse(fetcher.fetch(cacheDir.path, "https://cdn.example.com/app.css", null, emptyMap(), "cdn.example.com"))
        assertTrue("总开关关闭时不应发起任何下载（含匿名探测）", downloader.calls.isEmpty())
        assertTrue("总开关关闭时不应落盘", cacheDir.listFiles().isNullOrEmpty())
    }
}

/** 只有带 Cookie 才成功的下载器：模拟需要登录态才能取到的资源。 */
private class CredentialOnlyDownloader : DownloadRepository {

    val calls = mutableListOf<Map<String, String>>()

    override suspend fun download(
        url: String,
        savePath: String,
        fileName: String,
        headers: Map<String, String>,
    ): SimpleResult = downloadResource(url, savePath, fileName, headers).result

    override suspend fun downloadResource(
        url: String,
        savePath: String,
        fileName: String,
        headers: Map<String, String>,
    ): DownloadResource {
        calls += headers
        val hasCookie = headers.containsKey("Cookie")
        if (hasCookie) {
            File(savePath, fileName).writeBytes(byteArrayOf(1))
        }
        return DownloadResource(
            result = SimpleResult(success = hasCookie),
            // 可缓存类型；Cache-Control / Vary 缺失时闸门默认放行
            responseHeaders = mapOf("Content-Type" to "text/css"),
        )
    }
}

private class FakeCookieStore(private val cookie: String?) : CookieStore {
    override fun getCookie(url: String): String? = cookie
    override fun setCookie(url: String, value: String) = Unit
    override fun flush() = Unit
    override suspend fun clearSession() = Unit
}

private class FakeSettings(enabled: Boolean) : WebCacheSettings {
    val enabled = MutableStateFlow(enabled)
    val webCache = MutableStateFlow(true)
    override val webCacheEnabled: StateFlow<Boolean> = this.webCache
    override val credentialedCachingEnabled: StateFlow<Boolean> = this.enabled
    override val credentialedNotice = MutableStateFlow(false)
    override val privatePageCachingEnabled: StateFlow<Boolean> = MutableStateFlow(false)

    override fun setWebCacheEnabled(enabled: Boolean) {
        this.webCache.value = enabled
    }

    override fun setCredentialedCachingEnabled(enabled: Boolean) {
        this.enabled.value = enabled
    }

    override fun setPrivatePageCachingEnabled(enabled: Boolean) = Unit

    override fun consumeCredentialedNotice() = Unit
    override fun notifyCredentialedCacheUsed() = Unit
}
