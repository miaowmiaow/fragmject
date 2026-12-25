package com.miaowmiaow.core.webview

import android.content.Context
import android.net.Uri
import android.webkit.PermissionRequest
import com.miaowmiaow.core.webview.cache.WebCacheFiles
import com.miaowmiaow.core.webview.cache.WebHtmlCacheMeta
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import com.miaowmiaow.core.webview.settings.SharedPreferencesWebCacheSettings
import com.miaowmiaow.core.webview.ui.PooledWebChromeClient
import com.miaowmiaow.core.webview.ui.WebViewCallbacks
import com.miaowmiaow.core.webview.ui.answerDeny
import com.miaowmiaow.core.webview.ui.handleDownload
import java.io.File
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebViewSupportEdgeCaseTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `shared preferences cache settings persist toggles and notice`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("web_cache_settings", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val files = WebCacheFiles(context)
        val settings = SharedPreferencesWebCacheSettings(prefs, this, files)
        assertTrue(settings.webCacheEnabled.value)
        assertTrue(settings.credentialedCachingEnabled.value)
        assertFalse(settings.privatePageCachingEnabled.value)
        assertFalse(settings.credentialedNotice.value)

        settings.setWebCacheEnabled(false)
        settings.setCredentialedCachingEnabled(false)
        settings.setPrivatePageCachingEnabled(true)
        assertFalse(settings.webCacheEnabled.value)
        assertFalse(settings.credentialedCachingEnabled.value)
        assertTrue(settings.privatePageCachingEnabled.value)

        runCurrent()
        val restored = SharedPreferencesWebCacheSettings(prefs, this, files)
        assertFalse(restored.webCacheEnabled.value)
        assertFalse(restored.credentialedCachingEnabled.value)
        assertTrue(restored.privatePageCachingEnabled.value)

        settings.notifyCredentialedCacheUsed()
        assertFalse(settings.credentialedNotice.value)
        settings.setWebCacheEnabled(true)
        settings.setCredentialedCachingEnabled(true)
        runCurrent()
        settings.notifyCredentialedCacheUsed()
        assertTrue(settings.credentialedNotice.value)
        settings.consumeCredentialedNotice()
        assertFalse(settings.credentialedNotice.value)
    }

    @Test
    fun `html cache meta writes reads and deletes sidecar file`() {
        val dir = temporaryFolder.newFolder("html")
        WebHtmlCacheMeta.write(dir.path, "page", "text/html; charset=gbk")
        assertEquals("text/html; charset=gbk", WebHtmlCacheMeta.read(dir.path, "page"))
        assertTrue(WebHtmlCacheMeta.file(dir.path, "page").isFile)

        WebHtmlCacheMeta.write(dir.path, "blank", null)
        assertNull(WebHtmlCacheMeta.read(dir.path, "blank"))

        WebHtmlCacheMeta.delete(dir.path, "page")
        assertFalse(WebHtmlCacheMeta.file(dir.path, "page").exists())
        assertNull(WebHtmlCacheMeta.read(dir.path, "missing"))

        val notDir = File(temporaryFolder.root, "not-dir").apply { writeText("x") }
        WebHtmlCacheMeta.write(notDir.path, "page", "text/html")
        assertNull(WebHtmlCacheMeta.read(notDir.path, "page"))
        assertNull(WebHtmlCacheMeta.read(dir.path, "corrupt"))
    }

    @Test
    fun `web media permission requests are always denied`() {
        val client = PooledWebChromeClient(WebViewCallbacks(url = "https://example.com"))
        val video = FakePermissionRequest(
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE, PermissionRequest.RESOURCE_AUDIO_CAPTURE),
        )
        client.onPermissionRequest(video)
        assertTrue(video.denied)

        // 失效请求应答抛异常时不能影响页面加载
        val failing = FakePermissionRequest(
            arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE),
            failOnAnswer = true,
        )
        client.onPermissionRequest(failing)
        failing.answerDeny()
        assertFalse(failing.denied)
    }

    @Test
    fun `download handler only launches http and https`() {
        val app = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(app)

        handleDownload(app, "file:///data/secret")
        handleDownload(app, "javascript:alert(1)")
        assertNull(shadow.nextStartedActivity)

        handleDownload(app, "https://example.com/a.zip")
        val started = shadow.nextStartedActivity
        assertEquals(android.content.Intent.ACTION_VIEW, started.action)
        assertEquals("https://example.com/a.zip", started.dataString)
        assertTrue(started.hasCategory(android.content.Intent.CATEGORY_BROWSABLE))
        assertTrue((started.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    private class FakePermissionRequest(
        private val resourceList: Array<String>,
        private val failOnAnswer: Boolean = false,
    ) : PermissionRequest() {
        var denied = false

        override fun getOrigin(): Uri? = null

        override fun getResources(): Array<String> = resourceList

        override fun grant(resources: Array<String>) {
            if (failOnAnswer) throw IllegalStateException("grant failed")
        }

        override fun deny() {
            if (failOnAnswer) throw IllegalStateException("deny failed")
            denied = true
        }
    }
}
