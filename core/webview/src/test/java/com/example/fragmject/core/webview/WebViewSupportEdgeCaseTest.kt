package com.example.fragmject.core.webview

import android.Manifest
import android.content.Context
import android.net.Uri
import android.webkit.PermissionRequest
import com.example.fragmject.core.webview.cache.WebHtmlCacheMeta
import com.example.fragmject.core.webview.settings.SharedPreferencesWebCacheSettings
import com.example.fragmject.core.webview.ui.WEB_PERMISSIONS
import com.example.fragmject.core.webview.ui.WEB_PERMISSION_LABELS
import com.example.fragmject.core.webview.ui.WebPermissionHost
import com.example.fragmject.core.webview.ui.answerDeny
import com.example.fragmject.core.webview.ui.answerGrant
import com.example.fragmject.core.webview.ui.handleDownload
import com.example.fragmject.core.webview.ui.hasTrustedOrigin
import com.example.fragmject.core.webview.ui.supportedWebResources
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebViewSupportEdgeCaseTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `shared preferences cache settings persist toggles and notice`() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("web_cache_settings", Context.MODE_PRIVATE).edit().clear().commit()

        val settings = SharedPreferencesWebCacheSettings(context)
        assertTrue(settings.credentialedCachingEnabled.value)
        assertFalse(settings.privatePageCachingEnabled.value)
        assertFalse(settings.credentialedNotice.value)

        settings.setCredentialedCachingEnabled(false)
        settings.setPrivatePageCachingEnabled(true)
        assertFalse(settings.credentialedCachingEnabled.value)
        assertTrue(settings.privatePageCachingEnabled.value)

        val restored = SharedPreferencesWebCacheSettings(context)
        assertFalse(restored.credentialedCachingEnabled.value)
        assertTrue(restored.privatePageCachingEnabled.value)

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
    fun `permission helpers filter resources and enforce trusted origins`() {
        val video = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE, "unknown"),
        )
        val audio = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE),
        )
        val http = FakePermissionRequest(Uri.parse("http://example.com"), arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        val noHost = FakePermissionRequest(Uri.parse("https://"), arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        val noOrigin = FakePermissionRequest(null, arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))

        assertEquals(listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE), video.supportedWebResources())
        assertTrue(video.hasTrustedOrigin())
        assertFalse(http.hasTrustedOrigin())
        assertFalse(noHost.hasTrustedOrigin())
        assertFalse(noOrigin.hasTrustedOrigin())
        assertEquals(2, WEB_PERMISSIONS.size)
        assertEquals(2, WEB_PERMISSION_LABELS.size)

        video.answerGrant(video.supportedWebResources())
        assertEquals(listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE), video.granted?.toList())
        audio.answerDeny()
        assertTrue(audio.denied)

        val failing = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
            failOnAnswer = true,
        )
        failing.answerGrant(failing.supportedWebResources())
        failing.answerDeny()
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

    @Test
    fun `permission host tracks single pending request and answers`() {
        val host = WebPermissionHost()
        val request = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
        )

        host.accept(request)
        assertSame(request, host.pending)
        assertFalse(request.denied)

        val second = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
        )
        host.accept(second)
        assertTrue(second.denied)
        assertSame(request, host.pending)

        host.markConfirmed()
        assertTrue(host.confirmed)
        host.cancel(
            FakePermissionRequest(
                Uri.parse("https://example.com"),
                arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
            ),
        )
        assertSame(request, host.pending)

        host.onSystemPermissionResult(mapOf(Manifest.permission.CAMERA to false))
        assertTrue(request.denied)
        assertNull(host.pending)
        assertFalse(host.confirmed)

        val granted = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
        )
        host.accept(granted)
        host.onSystemPermissionResult(mapOf(Manifest.permission.CAMERA to true))
        assertEquals(listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE), granted.granted?.toList())
        assertNull(host.pending)

        val denied = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
        )
        host.accept(denied)
        host.deny()
        assertTrue(denied.denied)
        assertNull(host.pending)

        val cancelled = FakePermissionRequest(
            Uri.parse("https://example.com"),
            arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
        )
        host.accept(cancelled)
        host.cancel(cancelled)
        assertNull(host.pending)

        val untrusted = FakePermissionRequest(Uri.parse("http://example.com"), arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        host.accept(untrusted)
        assertTrue(untrusted.denied)

        val unsupported = FakePermissionRequest(Uri.parse("https://example.com"), arrayOf("unknown"))
        host.accept(unsupported)
        assertTrue(unsupported.denied)

        host.onSystemPermissionResult(emptyMap())
    }

    private class FakePermissionRequest(
        private val originUri: Uri?,
        private val resourceList: Array<String>,
        private val failOnAnswer: Boolean = false,
    ) : PermissionRequest() {
        var granted: Array<String>? = null
        var denied = false

        override fun getOrigin(): Uri? = originUri

        override fun getResources(): Array<String> = resourceList

        override fun grant(resources: Array<String>) {
            if (failOnAnswer) throw IllegalStateException("grant failed")
            granted = resources
        }

        override fun deny() {
            if (failOnAnswer) throw IllegalStateException("deny failed")
            denied = true
        }
    }
}
