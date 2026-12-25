package com.miaowmiaow.core.webview.cache

import android.content.ContextWrapper
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.webview.settings.SharedPreferencesWebCacheSettings
import java.io.File
import kotlinx.coroutines.CompletableDeferred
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
class WebResourceFetcherTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `disabled switch is not bypassed by a previous credentialed host decision`() = runTest {
        val cache = fixture()
        assertTrue(cache.fetcher.fetch(cache.fill()))
        assertTrue(cache.downloader.calls.any { it.containsKey("Cookie") })

        cache.settings.setCredentialedCachingEnabled(false)

        assertFalse(cache.fetcher.fetch(cache.fill()))
        assertNull(cache.downloader.calls.last()["Cookie"])
    }

    @Test
    fun `master switch off skips any cache fill`() = runTest {
        val cache = fixture()
        cache.settings.setWebCacheEnabled(false)

        assertFalse(cache.fetcher.fetch(cache.fill()))
        assertTrue(cache.downloader.calls.isEmpty())
    }

    @Test
    fun `late credentialed download cannot publish a file notice or host conclusion after rapid close and reopen`() = runTest {
        val downloader = CredentialOnlyDownloader()
        val cache = fixture(downloader)
        val oldFill = cache.fill()
        val releaseOld = CompletableDeferred<Unit>()
        downloader.beforeWriting = { releaseOld.await() }
        val late = async { cache.fetcher.fetch(oldFill) }
        runCurrent()
        assertEquals(1, downloader.writes)

        cache.settings.setCredentialedCachingEnabled(false)
        cache.settings.setCredentialedCachingEnabled(true)
        runCurrent()
        assertTrue(cache.settings.snapshot().credentialed)
        releaseOld.complete(Unit)

        assertFalse(late.await())
        assertFalse(cache.settings.credentialedNotice.value)
        val entryName = WebCachePolicy.resourceEntryName(URL, credentialed = true)
        assertFalse(File(cache.files.credentialed(oldFill.snapshot.generations), entryName).exists())
        assertFalse(File(cache.files.credentialed(cache.fill().snapshot.generations), entryName).exists())

        val before = downloader.calls.size
        assertTrue(cache.fetcher.fetch(cache.fill()))
        assertNull("new generation re-probes anonymously", downloader.calls[before]["Cookie"])
        assertTrue(cache.settings.credentialedNotice.value)
        assertEquals("2", File(cache.files.credentialed(cache.fill().snapshot.generations), entryName).readText())
    }

    @Test
    fun `a late anonymous fill can commit without granting old credentialed work any new rights`() = runTest {
        val releaseAnonymous = CompletableDeferred<Unit>()
        val downloader = CredentialOnlyDownloader(acceptAnonymous = true).apply {
            beforeWriting = { releaseAnonymous.await() }
        }
        val cache = fixture(downloader)
        val late = async { cache.fetcher.fetch(cache.fill()) }
        runCurrent()
        assertEquals(1, downloader.writes)

        cache.settings.setCredentialedCachingEnabled(false)
        cache.settings.setCredentialedCachingEnabled(true)
        runCurrent()
        releaseAnonymous.complete(Unit)

        assertTrue(late.await())
        assertFalse(cache.settings.credentialedNotice.value)
        val entry = WebCachePolicy.resourceEntryName(URL, credentialed = false)
        assertTrue(File(cache.files.anonymous(cache.fill().snapshot.generations), entry).isFile)
    }

    private fun TestScope.fixture(downloader: CredentialOnlyDownloader = CredentialOnlyDownloader()): Fixture {
        val root = temporaryFolder.newFolder()
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getCacheDir() = File(root, "internal").apply { mkdirs() }
            override fun getExternalCacheDir() = File(root, "external").apply { mkdirs() }
        }
        val files = WebCacheFiles(context)
        val settings = SharedPreferencesWebCacheSettings(context.getSharedPreferences(root.name, 0), this, files)
        runCurrent()
        return Fixture(files, settings, downloader, WebResourceFetcher(downloader, TestCookieStore, settings, files))
    }

    private data class Fixture(
        val files: WebCacheFiles,
        val settings: SharedPreferencesWebCacheSettings,
        val downloader: CredentialOnlyDownloader,
        val fetcher: WebResourceFetcher,
    ) {
        fun fill() = WebResourceFill(settings.snapshot(), URL, null, emptyMap(), "cdn.example.com")
    }

    private class CredentialOnlyDownloader(private val acceptAnonymous: Boolean = false) : DownloadRepository {
        val calls = mutableListOf<Map<String, String>>()
        var writes = 0
        var beforeWriting: suspend () -> Unit = {}

        override suspend fun download(url: String, savePath: String, fileName: String, headers: Map<String, String>) =
            downloadResource(url, savePath, fileName, headers).result

        override suspend fun downloadResource(
            url: String,
            savePath: String,
            fileName: String,
            headers: Map<String, String>,
        ): DownloadResource {
            calls += headers
            val allowed = acceptAnonymous || headers.containsKey("Cookie")
            if (allowed) {
                val attempt = ++writes
                beforeWriting()
                File(savePath).mkdirs()
                File(savePath, fileName).writeText(attempt.toString())
            }
            return DownloadResource(SimpleResult(success = allowed), mapOf("Content-Type" to "text/css"))
        }
    }

    private companion object {
        const val URL = "https://cdn.example.com/app.css"
    }
}
