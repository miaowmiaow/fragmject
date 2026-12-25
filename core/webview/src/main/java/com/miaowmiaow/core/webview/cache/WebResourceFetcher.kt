package com.miaowmiaow.core.webview.cache

import android.util.Log
import com.miaowmiaow.core.android.platform.log.LogSanitizer
import com.miaowmiaow.core.domain.repository.CacheFillDownload
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.DownloadResource
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.webview.settings.SharedPreferencesWebCacheSettings
import com.miaowmiaow.core.webview.settings.WebCacheSnapshot
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal const val WEB_CACHE_FILL_TIMEOUT_MS = 8_000L

/** 匿名优先；失败时才允许用显式 Cookie 重试。下载 client 不挂 CookieJar。 */
@Singleton
internal class WebResourceFetcher @Inject constructor(
    @CacheFillDownload private val downloader: DownloadRepository,
    private val cookieStore: CookieStore,
    private val settings: SharedPreferencesWebCacheSettings,
    private val files: WebCacheFiles,
) {
    // 只在共享闸门内读写。匿名结论也按凭据代次隔离，否则关开期间的探测会抑制重试。
    private var decisionGeneration: String? = null
    private val hostDecisions = mutableMapOf<String, Boolean>()

    suspend fun fetch(fill: WebResourceFill): Boolean {
        val hostKey = fill.host.lowercase()
        if (hostKey.isEmpty()) return false
        val known = synchronized(settings.gate) {
            val current = settings.snapshot()
            if (!fill.canCommit(current, credentialed = false)) return false
            if (decisionGeneration != current.generations.credentialed) {
                hostDecisions.clear()
                decisionGeneration = current.generations.credentialed
            }
            if (fill.canCommit(current, credentialed = true)) hostDecisions[hostKey] else null
        }
        val cookie = cookieStore.getCookie(fill.url)?.takeIf { it.isNotBlank() }
        if (known == true && cookie != null) {
            return download(fill, cookie, hostKey)
        }
        if (download(fill, null, hostKey)) return true
        if (known != null || cookie == null) return false
        return download(fill, cookie, hostKey)
    }

    private suspend fun download(fill: WebResourceFill, cookie: String?, host: String): Boolean {
        val credentialed = cookie != null
        if (!fill.canCommit(settings.snapshot(), credentialed)) return false
        val generations = fill.snapshot.generations
        val dir = if (credentialed) files.credentialed(generations) else files.anonymous(generations)
        val entry = WebCachePolicy.resourceEntryName(fill.url, credentialed)
        val temp = File(dir, "$entry.${UUID.randomUUID()}.part")
        return try {
            val resource = withTimeoutOrNull(WEB_CACHE_FILL_TIMEOUT_MS.milliseconds) {
                downloader.downloadResource(
                    url = fill.url,
                    savePath = dir.path,
                    fileName = temp.name,
                    headers = WebCachePolicy.cacheFillHeaders(fill.headers, fill.referer, cookie),
                )
            }
            currentCoroutineContext().ensureActive()
            val downloaded = resource.takeIfDownloaded(temp)
            synchronized(settings.gate) {
                val current = settings.snapshot()
                if (!fill.canCommit(current, credentialed) || downloaded == null ||
                    !isStorable(downloaded.responseHeaders) || !temp.renameTo(File(dir, entry))
                ) return false

                if (fill.canCommit(current, credentialed = true) &&
                    decisionGeneration == fill.snapshot.generations.credentialed
                ) {
                    if (credentialed) {
                        if (hostDecisions.put(host, true) != true) settings.notifyCredentialedCacheUsed()
                    } else {
                        hostDecisions.putIfAbsent(host, false)
                    }
                }
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "download failed: ${LogSanitizer.url(fill.url)}", e)
            false
        } finally {
            temp.delete()
        }
    }

    private fun isStorable(headers: Map<String, String>): Boolean =
        WebCachePolicy.allowsStorage(
            cacheControl = headers.headerValue("Cache-Control"),
            vary = headers.headerValue("Vary"),
        ) && WebCachePolicy.isStorableResource(headers.headerValue("Content-Type"))

    private companion object {
        const val TAG = "WebResourceFetcher"
    }
}

internal data class WebResourceFill(
    val snapshot: WebCacheSnapshot,
    val url: String,
    val referer: String?,
    val headers: Map<String, String>,
    val host: String,
) {
    fun canCommit(current: WebCacheSnapshot, credentialed: Boolean): Boolean =
        current.web && snapshot.web && current.session == snapshot.session &&
            if (credentialed) {
                current.credentialed && snapshot.credentialed &&
                    current.generations.credentialed == snapshot.generations.credentialed
            } else {
                current.generations.anonymous == snapshot.generations.anonymous
            }
}

/** 下载产出了可用的完整文件时返回结果，否则返回 null。 */
internal fun DownloadResource?.takeIfDownloaded(file: File): DownloadResource? =
    this?.takeIf { it.result.success && file.isFile && file.length() > 0L }
