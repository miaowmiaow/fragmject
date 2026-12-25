package com.miaowmiaow.core.webview.session

import android.content.Context
import android.util.Log
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import com.miaowmiaow.core.domain.session.SessionCacheCleaner
import com.miaowmiaow.core.domain.session.runAllCleanupSteps
import com.miaowmiaow.core.webview.cache.WebResourceCache
import com.miaowmiaow.core.webview.pool.WebViewPool
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [SessionCacheCleaner] 的 WebView 部分实现。
 *
 * 登出 / 换号时清除三类残留：
 * 1. **磁盘缓存**（[WebResourceCache.clearAll]）：`web_cache` / `web_html_cache`，
 *    同时取消在途下载，避免删除后又被写回；
 * 2. **池化 WebView 实例**（[WebViewPool.releaseAll]）：keep-alive 池里的实例保留着
 *    上一会话已渲染的 DOM 与 JS 上下文，同 URL 再次打开会被直接复用（不重新加载），
 *    等于把上一账号的页面显示给下一个人；
 * 3. **WebStorage / 表单数据 / HTTP 认证凭据**：localStorage、保存的表单与 Basic Auth
 *    同样可能带上一账号的内容。
 *
 * 先撤销应用自管缓存借用，再维持现有顺序：清缓存、释放池、清 WebStorage。
 * 不撤回现有实例已显示的 DOM 或已交付的缓存流。
 *
 * WebView 必须在创建它的主线程销毁（`destroy()` 亦然），因此释放池与平台存储清理切到 Main。
 * 本实现只覆盖 WebView 侧残留；OkHttp 磁盘缓存由 `OkHttpSessionCacheCleaner` 负责，
 * Coil 缓存仍不参与登出清理。
 */
@Singleton
class WebSessionCacheCleaner @Inject constructor(
    private val cache: WebResourceCache,
    private val pool: WebViewPool,
    @ApplicationContext private val context: Context,
) : SessionCacheCleaner {

    override suspend fun clearSessionCaches(): Unit = cache.endSession {
        // 三步全部执行完再统一抛出：单步失败不跳过后续（否则旧账号的池实例 / storage 可能残留）
        val failure = runAllCleanupSteps(
            listOf(
                { cache.clearAll() },
                {
                    withContext(Dispatchers.Main.immediate) {
                        val innerFailure = runAllCleanupSteps(
                            listOf(
                                { pool.releaseAll() },
                                { clearWebStorage() },
                            ),
                        )
                        if (innerFailure != null) throw innerFailure
                    }
                },
            ),
        )
        if (failure != null) throw failure
        Log.d(TAG, "web session caches cleared")
    }

    /**
     * 清除 WebStorage / 表单 / Basic Auth 凭据。
     *
     * 应用内 WebView 只承载本站与文章页，登出时清空全部源是预期；
     * 若将来变成通用浏览器，需要改为按业务源定向清理。
     */
    @Suppress("DEPRECATION")
    private fun clearWebStorage() {
        WebStorage.getInstance().deleteAllData()
        // 表单与 Basic Auth 凭据是另一份独立存储，deleteAllData 不会清
        val database = WebViewDatabase.getInstance(context)
        database.clearFormData()
        database.clearHttpAuthUsernamePassword()
    }

    private companion object {
        const val TAG = "WebSessionCache"
    }
}
