package com.miaowmiaow.core.webview.settings

import kotlinx.coroutines.flow.StateFlow

enum class WebCacheSaveState { SAVED, SAVING, FAILED }

/**
 * WebView 缓存策略的用户可调设置。
 *
 * 与 [com.miaowmiaow.core.webview.cache.WebResourceCache] 分开定义的理由：缓存实现是重对象（磁盘、并发、拦截链），
 * 而设置只被「设置页」和「首次使用提示」消费；UI 不该为了读一个开关而依赖整个缓存契约。
 *
 * 开关：
 * - [webCacheEnabled]：总开关（默认开启）。关闭后拦截链不再读写本地缓存（请求直接交给 WebView），
 *   并清空已有缓存；用于对比「开/关缓存」的真实收益，也可作为隐私兜底；
 * - [credentialedCachingEnabled]：静态资源缓存键只按 URL，带身份的内容不能跨源复用，
 *   实现上分「匿名 / 带凭据」两级条目，带凭据条目仅同源命中。此开关控制是否生成带凭据条目，
 *   关闭后仍缓存匿名内容，只损失「需要登录才能拿到」的命中；
 * - [privatePageCachingEnabled]：是否允许缓存 `Cache-Control: private` 的 HTML 页面（默认关闭）。
 */
interface WebCacheSettings {

    /** 控制缓存策略的设置已保存、正在保存，或需要重试。 */
    val saveState: StateFlow<WebCacheSaveState>

    fun retrySave()

    /** 网页资源缓存总开关，默认开启。关闭后不读不写缓存并清空已有缓存。 */
    val webCacheEnabled: StateFlow<Boolean>

    fun setWebCacheEnabled(enabled: Boolean)

    /** 是否允许用登录态（Cookie）填充第三方资源缓存。默认开启。 */
    val credentialedCachingEnabled: StateFlow<Boolean>

    /** 关闭立刻阻断新的命中/提交，随后异步持久化并清理旧代；保存失败可重试。 */
    fun setCredentialedCachingEnabled(enabled: Boolean)

    /**
     * 是否允许缓存 `Cache-Control: private` 的 HTML 页面。默认关闭。
     *
     * 开启后登录页会以明文写入 internal `web_html_cache`（key 含 Cookie、登出会清），
     * 换取重启后直接命中；风险见设置页确认框。
     */
    val privatePageCachingEnabled: StateFlow<Boolean>

    fun setPrivatePageCachingEnabled(enabled: Boolean)

    /**
     * 「刚刚用登录态缓存过内容」的一次性提示。
     *
     * UI 展示后必须调用 [consumeCredentialedNotice] 复位，避免每次进页面都提示。
     */
    val credentialedNotice: StateFlow<Boolean>

    fun consumeCredentialedNotice()

    /** 供缓存实现标记首次使用；业务与 UI 不需要调用。 */
    fun notifyCredentialedCacheUsed()
}
