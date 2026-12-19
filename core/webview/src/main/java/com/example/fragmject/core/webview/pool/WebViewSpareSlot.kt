package com.example.fragmject.core.webview.pool

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import com.example.fragmject.core.android.platform.app.AppCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "WebViewPoolManager"

/** 预热兜底延迟：主线程长时间无空闲时强制执行，避免预热永不发生。 */
private const val WARMUP_FALLBACK_DELAY_MS = 4_000L

/**
 * 池的空闲位：当前最多缓存一个"未与任何 url 绑定"的 WebView 实例，用于下次 obtain 时的热身复用，
 * 节省首屏 WebView 初始化耗时。
 *
 * 静态字段持有 WebView 看似存在 Context 泄漏风险，但本类的不变式是：
 * 放入此字段的 WebView 其 [android.content.MutableContextWrapper] 的 baseContext 一定已经被切回
 * ApplicationContext（见 [warmUp]），因此不会真的泄漏 Activity。
 *
 * 从 `WebViewPoolManager` 抽出，使池管理器只保留 keep-alive 池与内存压力策略。
 */
internal class WebViewSpareSlot(
    private val appContext: Context,
    private val appScope: AppCoroutineScope,
) {

    @SuppressLint("StaticFieldLeak")
    private var spareWebView: WebView? = null

    /**
     * 预热失败标记：WebView provider 缺失/损坏时置位，避免 4s 兜底任务与后续补位反复重试，
     * 把一次可恢复的启动失败放大成崩溃或日志刷屏。
     */
    private var warmupFailed = false

    /** 空闲位补位失败后不再自动重试；按需 [WebViewPool.obtain] 仍可正常创建。 */
    private var spareRefillDisabled = false

    /**
     * 用 ApplicationContext 预创建一个空闲 WebView，下次 obtain 直接复用，省掉首屏 WebView 初始化耗时。
     */
    fun warmUp() {
        val handler = Handler(appContext.mainLooper)
        val warmup = Runnable { warmupSpareWebView() }
        // 用 IdleHandler 把预热放到主线程**真正空闲**时：new WebView 会触发 provider/so
        // 加载与渲染进程预热，典型 50–300ms 主线程停顿；固定 postDelayed(500) 无法保证
        // 那一刻主线程是空闲的，往往正好落在首屏加载/骨架屏期间造成掉帧。
        // 延迟任务仅作兜底：主线程长时间不空闲时强制执行（重复执行由 spareWebView 判空吸收）。
        handler.post {
            Looper.myQueue().addIdleHandler {
                warmup.run()
                false // 只执行一次
            }
            handler.postDelayed(warmup, WARMUP_FALLBACK_DELAY_MS)
        }
    }

    private fun warmupSpareWebView() {
        if (spareWebView != null || warmupFailed) return
        // 用 ApplicationContext 创建，保证空闲实例从一开始就不持有 Activity。
        // 预热是可放弃的优化：WebView provider 损坏时（常见 ExceptionInInitializerError）
        // 不能让主线程 IdleHandler 崩溃，只记录并停止重试。
        runCatchingWebViewInit { createConfiguredWebView(appContext) }
            .onSuccess { spareWebView = it }
            .onFailure {
                warmupFailed = true
                Log.e(TAG, "warmupSpareWebView failed", it)
            }
    }

    /** 取出空闲实例；取走后异步补充一个新的热身实例，保证下次 obtain 仍能秒开。 */
    fun take(): WebView? {
        val webView = spareWebView ?: return null
        spareWebView = null
        val appCtx = webView.context.applicationContext
        appScope.launch(Dispatchers.Main) {
            if (spareWebView == null && !spareRefillDisabled) {
                runCatchingWebViewInit { createConfiguredWebView(appCtx) }
                    .onSuccess { spareWebView = it }
                    .onFailure {
                        spareRefillDisabled = true
                        Log.e(TAG, "autoFillSpare failed", it)
                    }
            }
        }
        return webView
    }

    /** 仅当空闲位为空时放入；返回 false 表示调用方应销毁该实例。 */
    fun storeIfEmpty(webView: WebView): Boolean {
        if (spareWebView != null) return false
        spareWebView = webView
        return true
    }

    /** 取出并清空当前空闲实例，供释放路径销毁。 */
    fun clear(): WebView? {
        val current = spareWebView
        spareWebView = null
        return current
    }
}
