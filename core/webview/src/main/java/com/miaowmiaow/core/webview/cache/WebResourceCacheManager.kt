package com.miaowmiaow.core.webview.cache

import android.content.Context
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.miaowmiaow.core.android.platform.app.AppCoroutineScope
import com.miaowmiaow.core.android.platform.log.LogSanitizer
import com.miaowmiaow.core.domain.repository.CacheFillDownload
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.domain.system.WebCacheCleaner
import com.miaowmiaow.core.webview.settings.SharedPreferencesWebCacheSettings
import com.miaowmiaow.core.webview.settings.WebCacheSnapshot
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 应用自管的静态资源与 HTML 缓存。返回响应前在共享闸门内打开文件；已交付的流不可撤回。 */
@Singleton
internal class WebResourceCacheManager internal constructor(
    private val downloader: DownloadRepository,
    private val cookieStore: CookieStore,
    private val fetcher: WebResourceFetcher,
    private val settings: SharedPreferencesWebCacheSettings,
    private val files: WebCacheFiles,
    private val appScope: CoroutineScope,
    private val ioContext: CoroutineContext,
) : WebResourceCache, WebCacheCleaner {

    @Inject
    constructor(
        @CacheFillDownload downloader: DownloadRepository,
        cookieStore: CookieStore,
        fetcher: WebResourceFetcher,
        settings: SharedPreferencesWebCacheSettings,
        files: WebCacheFiles,
        appScope: AppCoroutineScope,
    ) : this(downloader, cookieStore, fetcher, settings, files, appScope, Dispatchers.IO)

    private val inFlightDownloads = ConcurrentHashMap<String, Job>()
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)

    override fun borrowSession(): Long? = settings.borrowSession()

    override suspend fun awaitSession(): Long = settings.awaitSession()

    override fun isCacheableHtml(request: WebResourceRequest): Boolean =
        settings.snapshot().web && WebCachePolicy.isCacheableHtml(
            method = request.method,
            isForMainFrame = request.isForMainFrame,
            url = request.url.toString(),
            accept = request.headerValue("Accept"),
        )

    override fun cacheHtmlRequest(request: WebResourceRequest, session: Long?): WebResourceResponse? {
        val url = request.url.toString()
        val cookie = try {
            // CookieManager 可能跨线程等待；只在闸门外读取，打开文件前重新验证借用与设置。
            cookieStore.getCookie(url)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "Could not obtain HTML cache key: ${LogSanitizer.url(url)}", e)
            return null
        }
        return intercept(url, session) { snapshot ->
            val dir = files.html(snapshot.generations)
            val name = WebCachePolicy.htmlCacheKey(url, cookie)
            val file = File(dir, name)
            val age = System.currentTimeMillis() - file.lastModified()
            val hasBody = file.isFile && file.length() > 0L
            if (!hasBody || age >= HTML_HARD_EXPIRE_MS || !WebHtmlCacheMeta.file(dir.path, name).isFile) {
                file.delete()
                WebHtmlCacheMeta.delete(dir.path, name)
                scheduleHtmlDownload(HtmlFill(snapshot, dir, name, url, htmlFillHeaders(request, cookie)))
                null
            } else {
                if (age >= HTML_MIN_REFRESH_INTERVAL_MS) {
                    scheduleHtmlDownload(HtmlFill(snapshot, dir, name, url, htmlFillHeaders(request, cookie)))
                }
                buildHtmlResponse(dir.path, name, file)
            }
        }
    }

    override fun isCacheableResource(request: WebResourceRequest): Boolean =
        settings.snapshot().web && WebCachePolicy.isCacheableResource(
            method = request.method,
            extension = request.getExtensionFromUrl(),
            accept = request.headerValue("Accept"),
        )

    override fun cacheResourceRequest(
        request: WebResourceRequest,
        referer: String?,
        session: Long?,
    ): WebResourceResponse? {
        val url = request.url.toString()
        return intercept(url, session) { snapshot ->
            val anonymousDir = files.anonymous(snapshot.generations)
            val credentialedDir = if (snapshot.credentialed) files.credentialed(snapshot.generations) else null
            val file = firstCachedEntry(anonymousDir, credentialedDir, url, referer, request)
            if (file == null) {
                val fill = WebResourceFill(snapshot, url, referer, request.requestHeaders, request.url.host.orEmpty())
                val key = "resource:${snapshot.generations.anonymous}:${credentialedDir?.name}:$url"
                launchDeduped(key) { downloadSemaphore.withPermit { fetcher.fetch(fill) } }
                null
            } else {
                val now = System.currentTimeMillis()
                if (now - file.lastModified() > MTIME_TOUCH_INTERVAL_MS) file.setLastModified(now)
                buildResourceResponse(request, file)
            }
        }
    }

    private inline fun intercept(
        url: String,
        session: Long?,
        action: (WebCacheSnapshot) -> WebResourceResponse?,
    ): WebResourceResponse? = try {
        synchronized(settings.gate) {
            val snapshot = settings.snapshot()
            if (session == null || session != settings.borrowSession() || !snapshot.web) null else action(snapshot)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Cache intercept failed: ${LogSanitizer.url(url)}", e)
        null
    }

    override fun prefetchDns(url: String) {
        val host = runCatching { URI(url).host }.getOrNull() ?: return
        appScope.launch {
            runCatching { InetAddress.getByName(host) }
        }
    }

    override fun evictByMtimeIfNeeded(context: Context) {
        appScope.launch {
            val snapshot = settings.snapshot()
            if (!snapshot.web) return@launch
            WebCacheEviction.byMtime(
                listOf(files.anonymous(snapshot.generations), files.credentialed(snapshot.generations)),
                WEB_CACHE_MAX_FILES,
                WEB_CACHE_MAX_BYTES,
                settings.gate,
            )
            evictHtml(snapshot)
        }
    }

    override suspend fun clearWebCaches() = clearAll()

    override suspend fun clearAll() {
        val oldJobs = synchronized(settings.gate) {
            settings.retireAll()
            inFlightDownloads.values.toList()
        }
        // 正确性由代次保证，不等待无法及时取消的网络任务。
        oldJobs.forEach { it.cancel() }
        withContext(ioContext) {
            val saveFailure = if (!settings.persist()) IOException("Could not save retired WebView cache generations") else null
            try {
                settings.sweep()
            } catch (e: IOException) {
                if (saveFailure == null) throw e
                saveFailure.addSuppressed(e)
            }
            saveFailure?.let { throw it }
        }
    }

    override suspend fun <T> endSession(cleanup: suspend () -> T): T {
        settings.beginSessionCleanup()
        return try {
            cleanup()
        } finally {
            settings.finishSessionCleanup()
        }
    }

    private fun launchDeduped(key: String, block: suspend () -> Unit) {
        val job = appScope.launch(start = CoroutineStart.LAZY) { block() }
        if (inFlightDownloads.putIfAbsent(key, job) != null) {
            job.cancel()
            return
        }
        // invokeOnCompletion 也处理任务尚未开始就被取消的情况。
        job.invokeOnCompletion { inFlightDownloads.remove(key, job) }
        job.start()
    }

    private fun scheduleHtmlDownload(fill: HtmlFill) {
        launchDeduped(File(fill.dir, fill.name).path) {
            val temp = File(fill.dir, "${fill.name}.${UUID.randomUUID()}$HTML_TMP_SUFFIX")
            try {
                val resource = withTimeoutOrNull(WEB_CACHE_FILL_TIMEOUT_MS.milliseconds) {
                    downloadSemaphore.withPermit {
                        if (!fill.canCommit(settings.snapshot())) return@withPermit null
                        downloader.downloadResource(fill.url, fill.dir.path, temp.name, fill.headers)
                    }
                }.takeIfDownloaded(temp) ?: return@launchDeduped
                currentCoroutineContext().ensureActive()
                val type = resource.responseHeaders.headerValue("Content-Type")
                if (!WebHtmlCacheMeta.write(fill.dir.path, temp.name, type)) return@launchDeduped
                val stored = synchronized(settings.gate) {
                    val current = settings.snapshot()
                    if (!fill.canCommit(current) || !isStorableHtml(resource.responseHeaders, current.privatePage)) {
                        return@synchronized false
                    }
                    val target = File(fill.dir, fill.name)
                    val meta = WebHtmlCacheMeta.file(fill.dir.path, fill.name)
                    // 先撤掉旧旁注：即使进程在两次 rename 间退出，也不会用旧 charset 读取新正文。
                    if (meta.exists() && !meta.delete()) return@synchronized false
                    if (!temp.renameTo(target)) return@synchronized false
                    if (!WebHtmlCacheMeta.file(fill.dir.path, temp.name).renameTo(meta)) {
                        target.delete()
                        WebHtmlCacheMeta.delete(fill.dir.path, fill.name)
                        return@synchronized false
                    }
                    target.setLastModified(System.currentTimeMillis())
                    true
                }
                if (stored) evictHtml(fill.snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "HTML fill failed: ${LogSanitizer.url(fill.url)}", e)
            } finally {
                temp.delete()
                WebHtmlCacheMeta.delete(fill.dir.path, temp.name)
            }
        }
    }

    private fun evictHtml(snapshot: WebCacheSnapshot) = WebCacheEviction.byMtime(
        listOf(files.html(snapshot.generations)), HTML_CACHE_MAX_FILES, HTML_CACHE_MAX_BYTES, settings.gate,
    )

    private data class HtmlFill(
        val snapshot: WebCacheSnapshot,
        val dir: File,
        val name: String,
        val url: String,
        val headers: Map<String, String>,
    ) {
        fun canCommit(current: WebCacheSnapshot) = current.web && current.session == snapshot.session &&
            current.generations.html == snapshot.generations.html
    }

    private companion object {
        const val TAG = "WebResourceCache"
    }
}
