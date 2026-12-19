package com.example.fragmject.core.webview.session

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import com.example.fragmject.core.domain.session.CookieStore
import com.example.fragmject.core.domain.session.SessionHosts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [CookieStore] 的 WebView 实现。
 *
 * [CookieManager.getInstance()] 是进程内单例，因此 OkHttp 与 WebView 必然共享同一份会话，
 * 这也是本实现放在 core:webview 的依据。
 *
 * 同步写入只允许在后台线程调用：提交到主线程并等待 CookieManager 回调确认，
 * 避免尚未完成 setCookie 就 flush。清理使用后台线程，按业务域/已知 Path 定向过期，
 * 不使用 removeAllCookies，避免影响用户浏览其他站点的会话。
 * CookieManager 不提供完整的 Domain/Path 枚举；历史未观察路径及其他业务子域不保证覆盖，
 * 也不负责撤销服务端令牌或阻止清理之后的迟到响应重新写入 Cookie。
 * 超时/中断会撤销未执行的排队任务，已提交 CookieManager 的写入不能撤回。
 *
 * 相关但不属于本端口的能力：`setAcceptThirdPartyCookies` 需要 android.webkit.WebView 实例，
 * 由 [com.example.fragmject.core.webview.pool.WebViewPoolManager] 在创建 WebView 时直接设置，避免 WebView 类型进入 domain 契约。
 * `CookieManager` 与 WebView 共用 Chromium 数据目录，因此**同样只在主进程使用**
 * （项目当前为单进程；见 [com.example.fragmject.core.webview.pool.WebViewProcess]）。
 * 该开关当前为 **false**：第一方（站内登录态）不受其影响，置 true 只会让第三方页面能携带
 * 会话 Cookie 向 wanandroid.com 发请求。详见 `WebViewFactory` 处注释。
 */
@Singleton
class WebViewCookieStore @Inject constructor(
    private val sessionHosts: SessionHosts,
) : CookieStore {

    private val cookieManager: CookieManager by lazy {
        CookieManager.getInstance().apply { setAcceptCookie(true) }
    }

    private val writeLock = Any()
    private val sessionPaths = ConcurrentSkipListSet<String>().apply { add("/") }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    override fun getCookie(url: String): String? = cookieManager.getCookie(url)

    override fun setCookie(url: String, value: String) = setCookies(url, listOf(value))

    override fun setCookies(url: String, values: List<String>) {
        requireBackgroundThread()
        if (values.isEmpty()) return
        synchronized(writeLock) {
            values.forEach { rememberPaths(url, it) }
            writeCookies(url, values)?.let { throw it }
        }
    }

    override fun flush() {
        requireBackgroundThread()
        synchronized(writeLock) { cookieManager.flush() }
    }

    override suspend fun clearSession(): Unit = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val paths = sessionPaths.toList()
            val names = collectSessionCookieNames(paths)
            // 先逐个过期，再统一 flush；任一环节失败都保留首个异常，其余挂 suppressed。
            var failure = expireSessionCookies(paths, names)
            flushCookies()?.let { failure = failure.record(it) }
            failure?.let { throw it }
            verifySessionCleared(paths)
        }
    }

    private fun collectSessionCookieNames(paths: List<String>): Set<String> {
        val names = linkedSetOf<String>()
        for (host in sessionHosts.hosts) {
            for (path in paths) {
                cookieManager.getCookie("https://$host$path")
                    ?.split(';')
                    ?.mapNotNullTo(names) { it.substringBefore('=').trim().takeIf(String::isNotEmpty) }
            }
        }
        return names
    }

    private fun expireSessionCookies(paths: List<String>, names: Set<String>): Exception? {
        var failure: Exception? = null
        for (host in sessionHosts.hosts) {
            for (path in paths) {
                for (name in names) {
                    failure = expireCookieForDomains(host, path, name, failure)
                }
            }
        }
        return failure
    }

    /** 同一域名可能以「无 Domain」「主域」「www 子域」三种形态各存一份，逐个过期。 */
    private fun expireCookieForDomains(
        host: String,
        path: String,
        name: String,
        failure: Exception?,
    ): Exception? {
        var current = failure
        val expired = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=$path; Secure; HttpOnly"
        // 域名从 SessionHosts 派生：换 baseUrl 后这里自动跟随，不再写死 wanandroid.com。
        // null 表示 host-only Cookie（不带 Domain 属性）。
        val domains = buildList {
            add(null)
            addAll(sessionHosts.hosts.filter { it.isNotBlank() })
            if (host.isNotBlank()) add(host)
        }.distinct()
        for (domain in domains) {
            try {
                writeCookie("https://$host$path", expired + (domain?.let { "; Domain=$it" }.orEmpty()))
            } catch (e: IOException) {
                current = current.record(e)
            } catch (e: IllegalStateException) {
                current = current.record(e)
            }
        }
        return current
    }

    private fun flushCookies(): Exception? = try {
        cookieManager.flush()
        null
    } catch (e: IOException) {
        e
    } catch (e: IllegalStateException) {
        e
    }

    private fun verifySessionCleared(paths: List<String>) {
        for (host in sessionHosts.hosts) {
            for (path in paths) {
                if (!cookieManager.getCookie("https://$host$path").isNullOrBlank()) {
                    throw IOException("业务会话 Cookie 清理未完成")
                }
            }
        }
    }

    /** 首个失败作为主因保留，后续失败挂到 suppressed，避免丢失任一异常。 */
    private fun Exception?.record(failure: Exception): Exception =
        this?.apply { addSuppressed(failure) } ?: failure

    private fun rememberPaths(url: String, value: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        if (uri.host !in sessionHosts.hosts) return
        val explicitPath = value.split(';')
            .firstOrNull { it.trim().startsWith("path=", ignoreCase = true) }
            ?.substringAfter('=')?.trim()?.takeIf { it.startsWith('/') }
        val requestPath = uri.rawPath.orEmpty()
        val defaultPath = requestPath.substringBeforeLast('/', "").ifEmpty { "/" }
        val path = explicitPath ?: defaultPath
        if (';' !in path) sessionPaths.add(path)
    }

    private fun writeCookie(url: String, value: String) {
        writeCookies(url, listOf(value))?.let { throw it }
    }

    /**
     * 批量写入并只等待一次。
     *
     * 每个 Cookie 的 [CookieManager.setCookie] 回调仍在主线程；latch 计数等于
     * `values.size`，全部回调（或异常）后统一返回。这样 N 个 `Set-Cookie` 只等一轮，
     * 而不是串行等待 N 次 10 秒超时。
     *
     * 返回需要向上抛出的异常，null 表示全部被系统接受。
     */
    private fun writeCookies(url: String, values: List<String>): Exception? {
        val done = CountDownLatch(values.size)
        val accepted = BooleanArray(values.size)
        var failure: Exception? = null
        val abandoned = AtomicBoolean(false)
        val write = Runnable {
            if (abandoned.get()) return@Runnable
            values.forEachIndexed { index, value ->
                try {
                    cookieManager.setCookie(url, value) { ok ->
                        accepted[index] = ok
                        done.countDown()
                    }
                } catch (e: IOException) {
                    failure = failure?.apply { addSuppressed(e) } ?: e
                    done.countDown()
                } catch (e: IllegalStateException) {
                    failure = failure?.apply { addSuppressed(e) } ?: e
                    done.countDown()
                }
            }
        }
        if (!mainHandler.post(write)) return IOException("Cookie 写入提交失败")
        try {
            if (!done.await(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                abandoned.set(true)
                mainHandler.removeCallbacks(write)
                return IOException("Cookie 写入确认超时")
            }
        } catch (e: InterruptedException) {
            abandoned.set(true)
            mainHandler.removeCallbacks(write)
            Thread.currentThread().interrupt()
            return IOException("Cookie 写入等待被中断", e)
        }
        failure?.let { return it }
        return if (accepted.all { it }) null else IOException("Cookie 写入被拒绝")
    }

    private fun requireBackgroundThread() {
        check(Looper.myLooper() != Looper.getMainLooper()) {
            "同步 Cookie 写入与持久化必须在后台线程调用"
        }
    }

    private companion object {
        const val WRITE_TIMEOUT_SECONDS = 10L
    }
}
