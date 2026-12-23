package com.miaowmiaow.core.webview.pool

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * 创建并配置池化 WebView 实例。
 *
 * 从 `WebViewPoolManager` 抽出，使池管理只负责生命周期与回收策略，
 * WebView 的平台配置（含安全开关）集中在本文件维护。
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun createConfiguredWebView(context: Context): WebView {
    check(WebViewProcess.isMainProcess(context)) {
        "WebView 仅允许在主进程创建；非主进程需先调用 WebView.setDataDirectorySuffix"
    }
    // 始终以 MutableContextWrapper 作为 baseContext，便于在 Activity 间切换而不持有 Activity 引用
    val wrapper = MutableContextWrapper(context)
    val webView = WebView(wrapper)
    webView.setBackgroundColor(Color.TRANSPARENT)
    webView.overScrollMode = WebView.OVER_SCROLL_NEVER
    webView.isVerticalScrollBarEnabled = false
    val webSettings = webView.settings
    webSettings.setSupportZoom(true)
    webSettings.allowFileAccess = false
    // 网页不可通过 content:// 访问本地/应用内容提供者（与 allowFileAccess=false 同一收敛面）
    webSettings.allowContentAccess = false
    webSettings.cacheMode = WebSettings.LOAD_DEFAULT
    webSettings.domStorageEnabled = true
    webSettings.javaScriptEnabled = true
    webSettings.loadWithOverviewMode = true
    webSettings.displayZoomControls = false
    webSettings.useWideViewPort = true
    webSettings.mediaPlaybackRequiresUserGesture = true
    // 【业务需要，勿收紧】第三方老博客大量使用 http 图片，改 MIXED_CONTENT_NEVER_ALLOW 会让
    // https 文章页内的 http 图片全部空白，对阅读器是硬伤。当前档位只放行图片/视频等被动内容，
    // 脚本 / iframe / XHR 仍被阻断，因此不构成「注入脚本」链路。
    webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    webView.setLayerType(WebView.LAYER_TYPE_HARDWARE, null)
    webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
    // 第三方 Cookie 开关需要 WebView 实例，故留在池内直接设置，不进入 CookieStore 领域契约。
    //
    // 置 false（平台默认值）：该开关**只作用于第三方上下文**——若页面是 wanandroid 站内页
    // （第一方），开关与否都不影响登录态；文章页的收藏/历史等能力全走 OkHttp，不经 WebView。
    // 因此关闭没有任何业务代价。
    //
    // 反之为 true 时是本项目唯一成立的会话凭证外泄面：第三方页面虽因域隔离**读不到**
    // wanandroid 的 Cookie，却可以**携带**它向 wanandroid.com 发请求（CSRF / 凭证外泄）。
    // 这也是这批 WebView 配置里唯一没有业务依据、属顺手全开的一项；改回 true 前请先给出业务依据。
    CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
    return webView
}
