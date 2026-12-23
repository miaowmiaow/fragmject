package com.miaowmiaow.core.webview.ui

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.miaowmiaow.core.webview.WebViewCommons
import com.miaowmiaow.core.webview.assets.WebViewAssetInterceptor
import com.miaowmiaow.core.webview.cache.WebResourceCache

/**
 * WebView 池化用的 Client 实现：ChromeClient 负责权限注入，WebViewClient 负责资源拦截与下载。
 */
internal class WebViewCallbacks(
    var url: String,
    var onProgress: (Float) -> Unit = {},
    var onTitle: (String?) -> Unit = {},
    /** 全屏视图回调：view 非空时展示全屏层；exit 用于请求退出全屏（调用 onCustomViewHidden）。 */
    var onCustomView: (view: View?, exit: () -> Unit) -> Unit = { _, _ -> },
    var onPermissionRequest: (PermissionRequest?) -> Unit = {},
    var onPermissionRequestCanceled: (PermissionRequest?) -> Unit = {},
    var shouldOverrideUrl: (String) -> Unit = {},
    var scriptsProvider: () -> List<String> = { emptyList() },
    var onLongPressImage: ((String?) -> Unit)? = null,
    var onReceivedError: (errorCode: Int, description: String, failingUrl: String?) -> Unit = { _, _, _ -> },
    /** true：业务层拦截用户链接并自行处理；false：交给 WebView 原地加载。 */
    var interceptUserNavigation: Boolean = true,
    var onUrlChanged: (String) -> Unit = {},
    var onCanGoBackChanged: (Boolean) -> Unit = {},
)

internal class PooledWebChromeClient(
    private val callbacks: WebViewCallbacks,
) : WebChromeClient() {

    /** 每个 url 仅注入一次脚本，避免 onProgress 反复回调时重复注入。 */
    private var injectedForUrl: String? = null

    /** 当前全屏视图的退出回调；只在「展示 → 隐藏」之间有效，取出后立即置空保证只调一次。 */
    private var customViewCallback: CustomViewCallback? = null

    fun resetInjection() {
        injectedForUrl = null
    }

    /**
     * 主动退出全屏：取出并清空保存的回调，再调用 onCustomViewHidden。
     * 幂等：没有正在展示的全屏视图时为空操作。
     */
    fun exitCustomView() {
        val callback = customViewCallback ?: return
        customViewCallback = null
        callback.onCustomViewHidden()
    }

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        callbacks.onProgress((newProgress / 100f).coerceIn(0f, 1f))
        if (newProgress > 80 && injectedForUrl != view.url) {
            callbacks.scriptsProvider().forEach { script ->
                view.evaluateJavascript(script) {}
            }
            injectedForUrl = view.url
        }
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        callbacks.onTitle(title)
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        super.onShowCustomView(view, callback)
        customViewCallback = callback
        callbacks.onCustomView(view) { exitCustomView() }
    }

    override fun onHideCustomView() {
        super.onHideCustomView()
        // 页面或系统主动退出全屏（如视频控件上的按钮）：只清空保存的回调，
        // 不再回调 onCustomViewHidden（避免回声），并通知 UI 移除全屏层。
        customViewCallback = null
        callbacks.onCustomView(null) {}
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        callbacks.onPermissionRequest(request)
    }

    override fun onPermissionRequestCanceled(request: PermissionRequest?) {
        callbacks.onPermissionRequestCanceled(request)
    }
}

/** 网页可申请的资源与对应系统权限；不在表内的资源（如 DRM、MIDI）一律不授予。 */

internal class PooledWebViewClient(
    private val callbacks: WebViewCallbacks,
    private val webResourceCache: WebResourceCache,
    private val onReset: () -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        if (view != null && request != null) {
            val context = view.context
            val response: WebResourceResponse? = when {
                webResourceCache.isCacheableHtml(request) ->
                    webResourceCache.cacheHtmlRequest(context, request)

                WebViewAssetInterceptor.isAssetsResource(request) ->
                    WebViewAssetInterceptor.assetsResourceRequest(context, request)

                webResourceCache.isCacheableResource(request) ->
                    webResourceCache.cacheResourceRequest(context, request, callbacks.url)

                else -> null
            }
            if (response != null) return response
        }
        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?
    ): Boolean {
        if (view == null || request == null) return false
        val requestUrl = request.url.toString()
        // ① 手势触发的 http(s) 导航：交给业务决定是否新开页
        val isUserNavigation = request.hasGesture() &&
            !request.isRedirect &&
            WebViewCommons.isHttpUrl(requestUrl)
        if (isUserNavigation && requestUrl != callbacks.url) {
            if (!callbacks.interceptUserNavigation) return false
            callbacks.shouldOverrideUrl(requestUrl)
            return true
        }
        // ② 白名单：http(s) 与应用内置 assets 页面直接放行
        if (WebViewCommons.isLoadableUrl(requestUrl)) return false
        // ③ 外部 scheme 白名单（仅放行用户手势触发的 tel / mailto / sms）
        if (WebViewCommons.isExternalIntentAllowed(requestUrl, request.hasGesture())) {
            try {
                view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
            } catch (e: Exception) {
                Log.e("WebView", "external intent failed: ${request.url.scheme}", e)
            }
            return true
        }
        // ④ 子帧额外放行 about / data / blob，避免破坏网页内嵌 iframe
        if (!request.isForMainFrame) {
            when (request.url.scheme?.lowercase()) {
                "about", "data", "blob" -> return false
            }
        }
        // ⑤ 其余（javascript: / file: / content: / intent: / 主帧 about: 等）一律拦截
        Log.w("WebView", "拒绝导航 scheme：${request.url.scheme}")
        return true
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onReset()
        val current = url ?: view.url.orEmpty()
        // callbacks.url 跟随当前页更新，供 Referer 与手势/原地跳转判断使用
        callbacks.url = current
        callbacks.onUrlChanged(current)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        val current = url ?: view.url.orEmpty()
        callbacks.url = current
        callbacks.onCanGoBackChanged(view.canGoBack())
        callbacks.onUrlChanged(current)
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
    ) {
        if (request?.isForMainFrame == true && error != null) {
            callbacks.onReceivedError(
                error.errorCode,
                error.description?.toString() ?: "未知错误",
                request.url?.toString(),
            )
        }
    }
}

