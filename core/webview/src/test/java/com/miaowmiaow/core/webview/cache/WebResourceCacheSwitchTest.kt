package com.miaowmiaow.core.webview.cache

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.WebResourceRequest
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.webview.settings.SharedPreferencesWebCacheSettings
import com.miaowmiaow.core.webview.settings.WebCacheSaveState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebResourceCacheSwitchTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `master switch off bypasses cache reads and fills`() = runTest {
        val cache = fixture()
        val session = cache.manager.borrowSession()
        assertTrue(cache.manager.isCacheableHtml(htmlRequest))
        assertTrue(cache.manager.isCacheableResource(imageRequest))

        cache.settings.setWebCacheEnabled(false)

        assertFalse(cache.manager.isCacheableHtml(htmlRequest))
        assertFalse(cache.manager.isCacheableResource(imageRequest))
        assertNull(cache.manager.cacheHtmlRequest(htmlRequest, session))
        assertNull(cache.manager.cacheResourceRequest(imageRequest, REFERER, session))
        runCurrent()
        assertTrue(cache.downloader.calls.isEmpty())
    }

    @Test
    fun `cookie lookup failure falls back without scheduling html fill`() = runTest {
        val cache = fixture()
        val failingCookies = object : CookieStore by TestCookieStore {
            override fun getCookie(url: String): String = error("test cookie store failure")
        }
        val manager = createManager(cache.settings, cache.files, cache.downloader, failingCookies)
        assertNull(manager.cacheHtmlRequest(htmlRequest, manager.borrowSession()))
        runCurrent()
        assertTrue(cache.downloader.calls.isEmpty())
    }

    @Test
    fun `credentialed hit stops before sweep but anonymous and private html still open`() = runTest {
        val cache = fixture()
        cache.settings.setPrivatePageCachingEnabled(true)
        runCurrent()
        val session = cache.manager.borrowSession()
        val generations = cache.settings.snapshot().generations
        val old = cache.seedResource(generations, credentialed = true, "credentialed")
        cache.seedResource(generations, credentialed = false, "anonymous")
        assertNull(cache.manager.cacheHtmlRequest(htmlRequest, session))
        runCurrent()
        assertEquals("html", cache.manager.cacheHtmlRequest(htmlRequest, session)?.data?.bufferedReader()?.use { it.readText() })
        assertEquals("credentialed", cache.readImage(session))
        assertEquals("anonymous", cache.readImage(session, "https://other.example/"))

        cache.settings.setCredentialedCachingEnabled(false)

        assertTrue("physical deletion is asynchronous", old.exists())
        assertEquals("anonymous", cache.readImage(session))
        assertEquals("html", cache.manager.cacheHtmlRequest(htmlRequest, session)?.data?.bufferedReader()?.use { it.readText() })
        assertTrue(cache.settings.snapshot().privatePage)
        runCurrent()
        assertFalse(old.exists())
    }

    @Test
    fun `failed close stays closed and same value retry persists generation despite deletion failure`() = runTest {
        val cache = fixture(failDeletion = true)
        val session = cache.manager.borrowSession()
        val old = cache.seedResource(cache.settings.snapshot().generations, credentialed = true, "old")
        assertEquals("old", cache.readImage(session))
        cache.prefs.failCommit = true

        cache.settings.setCredentialedCachingEnabled(false)
        assertNull(cache.readImage(session))
        assertEquals(WebCacheSaveState.SAVING, cache.settings.saveState.value)
        runCurrent()
        assertEquals(WebCacheSaveState.FAILED, cache.settings.saveState.value)
        assertFalse(cache.settings.snapshot().credentialed)
        assertTrue("retired file survived deletion", old.exists())
        cache.prefs.failCommit = false

        cache.settings.setCredentialedCachingEnabled(false)
        runCurrent()
        assertEquals(WebCacheSaveState.SAVED, cache.settings.saveState.value)
        val restored = SharedPreferencesWebCacheSettings(cache.prefs, this, cache.files)
        assertFalse(restored.snapshot().credentialed)
        assertEquals(cache.settings.snapshot().generations, restored.snapshot().generations)
        restored.setCredentialedCachingEnabled(true)
        runCurrent()
        assertTrue(restored.snapshot().credentialed)
        assertFalse(cache.files.credentialed(restored.snapshot().generations) == old.parentFile)
        assertTrue(old.exists())
        val fresh = createManager(restored, cache.files, cache.downloader)
        assertNull(fresh.cacheResourceRequest(imageRequest, REFERER, fresh.borrowSession()))
    }

    @Test
    fun `session cleanup invalidates old views while new hosts wait even when disk deletion fails`() = runTest {
        val cache = fixture(failDeletion = true)
        val oldSession = cache.manager.borrowSession()
        val old = cache.seedResource(cache.settings.snapshot().generations, credentialed = true, "old")
        var waiting: kotlinx.coroutines.Deferred<Long>? = null

        cache.manager.endSession {
            waiting = async { cache.manager.awaitSession() }
            runCurrent()
            assertNull(cache.manager.borrowSession())
            assertFalse(waiting.isCompleted)
            assertNull(cache.readImage(oldSession))
            val failure = runCatching { cache.manager.clearAll() }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertTrue(old.exists())
        }

        val newSession = checkNotNull(waiting).await()
        cache.seedResource(cache.settings.snapshot().generations, credentialed = true, "new")
        assertNull(cache.readImage(oldSession))
        assertEquals("new", cache.readImage(newSession))
        val manualFailure = runCatching { cache.manager.clearWebCaches() }.exceptionOrNull()
        assertTrue(manualFailure is IOException)
        assertEquals(newSession, cache.manager.borrowSession())
        assertNull(cache.readImage(newSession))
    }

    private fun TestScope.fixture(failDeletion: Boolean = false): Fixture {
        val root = temporaryFolder.newFolder()
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getCacheDir(): File = File(root, "internal").apply { mkdirs() }
            override fun getExternalCacheDir(): File = File(root, "external").apply { mkdirs() }
        }
        val prefs = GatedPrefs(context.getSharedPreferences(root.name, Context.MODE_PRIVATE))
        val files = if (failDeletion) WebCacheFiles(context) { throw IOException("test deletion failure") }
        else WebCacheFiles(context)
        val settings = SharedPreferencesWebCacheSettings(prefs, this, files)
        val downloader = RecordingDownloader()
        val manager = createManager(settings, files, downloader)
        runCurrent()
        return Fixture(files, settings, prefs, downloader, manager)
    }

    private fun TestScope.createManager(
        settings: SharedPreferencesWebCacheSettings,
        files: WebCacheFiles,
        downloader: RecordingDownloader,
        cookieStore: CookieStore = TestCookieStore,
    ): WebResourceCacheManager {
        val fetcher = WebResourceFetcher(downloader, cookieStore, settings, files)
        return WebResourceCacheManager(
            downloader, cookieStore, fetcher, settings, files, this,
            coroutineContext.minusKey(kotlinx.coroutines.Job),
        )
    }

    private data class Fixture(
        val files: WebCacheFiles,
        val settings: SharedPreferencesWebCacheSettings,
        val prefs: GatedPrefs,
        val downloader: RecordingDownloader,
        val manager: WebResourceCacheManager,
    ) {
        fun seedResource(generations: WebCacheGenerations, credentialed: Boolean, body: String): File {
            val dir = (if (credentialed) files.credentialed(generations) else files.anonymous(generations)).apply { mkdirs() }
            return File(dir, WebCachePolicy.resourceEntryName(IMAGE_URL, credentialed)).apply { writeText(body) }
        }

        fun readImage(session: Long?, referer: String = REFERER): String? =
            manager.cacheResourceRequest(imageRequest, referer, session)?.data?.bufferedReader()?.use { it.readText() }
    }

    private class GatedPrefs(private val prefs: SharedPreferences) : SharedPreferences by prefs {
        var failCommit = false
        override fun edit(): SharedPreferences.Editor {
            val editor = prefs.edit()
            return object : SharedPreferences.Editor by editor {
                // 保持 Editor 链经过此代理；commit 失败模拟未落盘。
                override fun putBoolean(key: String?, value: Boolean) = apply { editor.putBoolean(key, value) }
                override fun putString(key: String?, value: String?) = apply { editor.putString(key, value) }
                override fun commit(): Boolean = !failCommit && editor.commit()
            }
        }
    }

    private class RecordingDownloader : DownloadRepository {
        val calls = mutableListOf<String>()

        override suspend fun download(url: String, savePath: String, fileName: String, headers: Map<String, String>) =
            downloadResource(url, savePath, fileName, headers).result

        override suspend fun downloadResource(
            url: String,
            savePath: String,
            fileName: String,
            headers: Map<String, String>,
        ): DownloadResource {
            calls += url
            if (url != HTML_URL) return DownloadResource(SimpleResult(success = false))
            File(savePath).mkdirs()
            File(savePath, fileName).writeText("html")
            return DownloadResource(SimpleResult(success = true), mapOf("Content-Type" to "text/html", "Cache-Control" to "private"))
        }
    }

    private companion object {
        const val IMAGE_URL = "https://cdn.example.com/a.png"
        const val HTML_URL = "https://www.wanandroid.com/blog/show/2"
        const val REFERER = "https://cdn.example.com/page"
        val htmlRequest = FakeWebResourceRequest(HTML_URL, true, mapOf("Accept" to "text/html"))
        val imageRequest = FakeWebResourceRequest(IMAGE_URL, false, emptyMap())
    }
}

private class FakeWebResourceRequest(
    private val url: String,
    private val mainFrame: Boolean,
    private val headers: Map<String, String>,
) : WebResourceRequest {
    override fun getUrl(): Uri = Uri.parse(url)
    override fun isForMainFrame(): Boolean = mainFrame
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = "GET"
    override fun getRequestHeaders(): MutableMap<String, String> = headers.toMutableMap()
}

internal object TestCookieStore : CookieStore {
    override fun getCookie(url: String): String = "session=synthetic"
    override fun setCookie(url: String, value: String) = Unit
    override fun flush() = Unit
    override suspend fun clearSession() = Unit
}
