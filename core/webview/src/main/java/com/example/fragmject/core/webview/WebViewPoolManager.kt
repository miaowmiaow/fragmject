package com.example.fragmject.core.webview

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.fragmject.core.android.platform.app.AppCoroutineScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.WeakHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * WebView 管理器：维护 WebView 池的完整生命周期。
 * - 维护一个空闲 WebView 实例做热身复用，使用 [MutableContextWrapper] 在 Activity 之间安全切换 baseContext，
 *   不再以 url 为 key 持有多个实例，避免内存堆积与回调闭包泄漏。
 * - 维护 keep-alive 池，实现「详情页返回时不重新加载、不丢失操作」。
 * - 以 [ComponentCallbacks2] 的形式自管内存压力回收：`onTrimMemory` / `onLowMemory` 的档位映射
 *   属于池的内部策略，不再散落到组合根 [android.app.Application] 与 Activity。
 * - **只在主进程装配与创建 WebView**（见 [WebViewProcess]）：非主进程直接跳过，避免 Chromium
 *   数据目录被多个进程同时使用而崩溃。
 *
 * 缓存与加载优化职责已拆至 [WebResourceCacheManager]。
 */
@SuppressLint("SetJavaScriptEnabled")
@Singleton
class WebViewPoolManager @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val appScope: AppCoroutineScope,
) : WebViewPool, ComponentCallbacks2 {

    companion object {
        private const val TAG = "WebViewPoolManager"

        /** 预热兜底延迟：主线程长时间无空闲时强制执行，避免预热永不发生。 */
        private const val WARMUP_FALLBACK_DELAY_MS = 4_000L
    }

    /**
     * 空闲位：当前最多缓存一个"未与任何 url 绑定"的 WebView 实例，用于下次 obtain 时的热身复用，
     * 节省首屏 WebView 初始化耗时。
     *
     * 静态字段持有 WebView 看似存在 Context 泄漏风险，但本类的不变式是：
     * 放入此字段的 WebView 其 [MutableContextWrapper] 的 baseContext 一定已经被切回 ApplicationContext
     * （见 [warmupSpareWebView]），因此不会真的泄漏 Activity。
     */
    @SuppressLint("StaticFieldLeak")
    private var spareWebView: WebView? = null

    /**
     * keep-alive 池容量，按设备内存等级自适应（低端 2 / 中端 4 / 高端 8），
     * 避免低端机因常驻过多 WebView（单实例 30~80MB）而内存吃紧。
     */
    private val keepAliveCapacity: Int = calculateKeepAliveCapacity(appContext)

    /**
     * keep-alive 池：以 url 为 key 缓存最近使用的 WebView 实例（含其内部状态），实现
     * "详情页返回时不重新加载、不丢失操作"。
     *
     * 使用 [LinkedHashMap] 的 access-order 模式天然形成 LRU；超过 [keepAliveCapacity] 时
     * 淘汰最久未用的实例并 destroy。同样通过 [isSafeForSparePool] 不变式保证不会泄漏 Activity。
     */
    @SuppressLint("StaticFieldLeak")
    private val keepAlivePool: LinkedHashMap<String, WebView> =
        LinkedHashMap(keepAliveCapacity, 0.75f, true)

    /**
     * 会话代次：[releaseAll] 时自增（登出 / 换号 / 会话失效）。
     *
     * [recycle] 时若实例的代次落后，说明它承载的是**清理前那个会话**的页面（DOM 与 JS 上下文都在），
     * 直接销毁而不入池。没有这层判断时存在一个窄窗口：`releaseAll()` 先清空池，随后组合里那个
     * 尚未释放的 WebView 才正常回调 [recycle]，旧页面又回到池中；下一个账号打开同 URL 时
     * [obtain] 会命中它并直接复用（不重新加载），等于把上一账号的页面原样显示出来。
     */
    private var sessionEpoch = 0

    /**
     * 每个实例在 [obtain] 时所属的代次。
     *
     * 用弱引用：实例被 destroy 后条目自动消失，不额外持有 WebView。
     * 读写在主线程（obtain / recycle / releaseAll 都只从主线程调用）。
     */
    private val obtainedEpoch = WeakHashMap<WebView, Int>()

    private fun create(context: Context): WebView {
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

    /** [install] 只装配一次：重复调用会重复注册进程回调，也会让首轮预热白跑。 */
    private var installed = false

    /**
     * 预热失败标记：WebView provider 缺失/损坏时置位，避免 4s 兜底任务与后续补位反复重试，
     * 把一次可恢复的启动失败放大成崩溃或日志刷屏。
     */
    private var warmupFailed = false

    /** 空闲位补位失败后不再自动重试；按需 [obtain] 仍可正常创建。 */
    private var spareRefillDisabled = false

    /**
     * 进程级装配（见 [WebViewPool.install]）：把三件「进程级」的事一次做完，
     * 组合根（`:app`）因此不再持有任何池策略。
     *
     * 1. 注册内存压力回调（[onTrimMemory] / [onLowMemory]）；
     * 2. 可调试包开启 WebView 远程调试（`WebView.setWebContentsDebuggingEnabled` 是静态进程开关）；
     * 3. 预创建一个空闲 WebView（[warmUp]）。
     *
     * 这里只往主线程 post 任务，真正的 `new WebView` 发生在主线程**空闲点**，
     * 因此放在 `Application.onCreate` 不会把 WebView 初始化挪进冷启动关键路径。
     * 回调不反注册：单例与进程同寿，注销只在进程退出时才有意义。
     */
    override fun install(debuggable: Boolean) {
        if (installed) return
        if (!WebViewProcess.isMainProcess(appContext)) {
            // 非主进程不装配：WebView / CookieManager 的 Chromium 数据目录按进程初始化，
            // 两个进程共用同一目录会直接抛 RuntimeException（见 WebViewProcess）。
            Log.w(TAG, "skip WebView pool install in secondary process")
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Log.e(TAG, "install must be called on the main thread")
            return
        }
        installed = true
        appContext.registerComponentCallbacks(this)
        // 只在 true 时调用：release 下连 `WebView` 类的加载都推迟到空闲预热，避免给冷启动
        // 额外增加一次 WebView provider 装载（false 是平台默认值，不调用等价）。
        if (debuggable) {
            runCatchingWebViewInit { WebView.setWebContentsDebuggingEnabled(true) }
                .onFailure { Log.w(TAG, "setWebContentsDebuggingEnabled failed", it) }
        }
        warmUp()
    }

    /**
     * 系统内存压力回调：把 WebView 池按档位分级释放。
     *
     * - UI 隐藏（应用切到后台）：先把 keep-alive 池清空，仅保留 1 个空闲热身实例，
     *   既显著降低后台内存占用，又能让用户回到前台时秒开。
     * - 应用进程已被放进 LRU 后台名单且系统资源紧张：彻底释放，避免被系统直接 kill。
     * - 前台运行但系统内存紧张：同上，按等级降级保活策略。
     *
     * WebView 单实例约 30~80MB，keep-alive 池上限为 8 个，在低端机上前台峰值可达数百 MB。
     * 主动响应 onTrimMemory 可在系统承压前释放资源，比被动等待 GC/被 kill 友好得多。
     *
     * 只在 [install] 之后才会被系统回调；状态全是进程级，因此不依赖任何 Activity 存活。
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        when (level) {
            // UI 完全隐藏：用户切到后台/锁屏；保留 spare，清空 keep-alive。
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> trimToSpare()
            // 进程仍在前台，但系统内存紧张：先做温和回收。
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> trimToSpare()
            // 进程已进入后台 LRU，且系统内存严重不足：彻底释放，争取不被 kill。
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> releaseAll()

            else -> Unit
        }
    }

    @Deprecated("Deprecated in Java", ReplaceWith("releaseAll()"))
    override fun onLowMemory() {
        // 老接口的极端兜底：直接释放全部 WebView。
        releaseAll()
    }

    /** 池不关心配置变更，实现该接口只为拿到内存压力回调。 */
    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    /**
     * 用 ApplicationContext 预创建一个空闲 WebView，下次 obtain 直接复用，省掉首屏 WebView 初始化耗时。
     */
    private fun warmUp() {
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
        runCatchingWebViewInit { create(appContext) }
            .onSuccess { spareWebView = it }
            .onFailure {
                warmupFailed = true
                Log.e(TAG, "warmupSpareWebView failed", it)
            }
    }

    /**
     * 获取一个 WebView 实例。优先级：
     * 1. keep-alive 池中存在与 [url] 完全匹配的实例 —— 命中后直接复用，**保留页面内部状态**
     *    （滚动位置、表单输入、JS 上下文等），用户从详情页返回时无需重新加载；
     * 2. 空闲位中的预热实例；
     * 3. 全新创建。
     */
    override fun obtain(context: Context, url: String): WebView {
        val cached = keepAlivePool.remove(url)
        val webView: WebView
        val reuseFromKeepAlive: Boolean
        if (cached != null) {
            webView = cached
            reuseFromKeepAlive = true
        } else {
            webView = spareWebView?.also {
                spareWebView = null
                // 取走后异步补充一个新的热身实例，保证下次 obtain 仍能秒开
                val appCtx = it.context.applicationContext
                appScope.launch(Dispatchers.Main) {
                    if (spareWebView == null && !spareRefillDisabled) {
                        runCatchingWebViewInit { create(appCtx) }
                            .onSuccess { spareWebView = it }
                            .onFailure {
                                spareRefillDisabled = true
                                Log.e(TAG, "autoFillSpare failed", it)
                            }
                    }
                }
            } ?: create(context)
            reuseFromKeepAlive = false
        }
        (webView.context as? MutableContextWrapper)?.baseContext = context
        if (webView.parent != null) {
            (webView.parent as ViewGroup).removeView(webView)
        }
        // 复用前清掉残留的回调闭包，避免上一个页面的 client 污染当前页
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.setOnLongClickListener(null)
        webView.setDownloadListener(null)
        if (!reuseFromKeepAlive && webView.url != url) {
            // 仅在"非 keep-alive 复用"路径上才清历史；keep-alive 命中时保留 WebView 现有状态
            webView.stopLoading()
            webView.clearHistory()
        }
        // 记录本实例属于当前会话代次；登出后回收的旧实例会因代次落后被丢弃
        obtainedEpoch[webView] = sessionEpoch
        return webView
    }

    /**
     * 回收 WebView：
     * - 解绑所有 Activity/Composable 相关的回调闭包，避免长期持有；
     * - 把 [MutableContextWrapper] 的 baseContext 切回 ApplicationContext；
     * - 若 WebView 当前 url 有效，则进入 keep-alive 池保留页面状态（滚动位置/表单/JS 上下文），
     *   下次同 url obtain 时直接复用，不再重新加载；
     * - 否则放回空闲位（仅一席）作为下次新页面的热身实例；
     * - 池满或不满足安全不变式时直接 destroy。
     */
    override fun recycle(webView: WebView) {
        try {
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.setOnLongClickListener(null)
            webView.setDownloadListener(null)
            if (webView.parent != null) {
                (webView.parent as ViewGroup).removeView(webView)
            }
            (webView.context as? MutableContextWrapper)?.let { wrapper ->
                wrapper.baseContext = wrapper.baseContext.applicationContext
            }
            // 代次落后 = 承载的是已清理会话的页面，直接销毁（原因见 sessionEpoch）
            if (!isSafeForSparePool(webView) || isFromClearedSession(webView)) {
                webView.stopLoading()
                webView.removeAllViews()
                webView.destroy()
                return
            }
            val currentUrl = webView.url
            if (!currentUrl.isNullOrBlank() && currentUrl != "about:blank") {
                // 关键：不再 loadUrl("about:blank")、不再清历史，原样保留 WebView 状态进入 keep-alive 池
                val previous = keepAlivePool.put(currentUrl, webView)
                if (previous != null && previous !== webView) {
                    // 同 url 旧实例淘汰
                    destroyQuietly(previous)
                }
                trimKeepAlivePool()
            } else if (spareWebView == null) {
                webView.stopLoading()
                spareWebView = webView
            } else {
                webView.stopLoading()
                webView.removeAllViews()
                webView.destroy()
            }
        } catch (e: Exception) {
            Log.e(TAG, "recycle failed", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "recycle failed (linkage)", e)
        }
    }

    /** 超过容量时淘汰最久未访问的 WebView 实例。 */
    private fun trimKeepAlivePool() {
        while (keepAlivePool.size > keepAliveCapacity) {
            val iterator = keepAlivePool.entries.iterator()
            if (!iterator.hasNext()) break
            val eldest = iterator.next().value
            iterator.remove()
            destroyQuietly(eldest)
        }
    }

    private fun destroyQuietly(webView: WebView) {
        try {
            if (webView.parent != null) {
                (webView.parent as ViewGroup).removeView(webView)
            }
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.removeAllViews()
            webView.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "destroyQuietly failed", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "destroyQuietly failed (linkage)", e)
        }
    }

    /**
     * 取出并比较代次：实例属于**已被清理的会话**时返回 true，调用方必须销毁而不是复用。
     *
     * 表中没有记录的实例（非 [obtain] 产出，或已因其他路径 destroy）视为非陈旧。
     */
    private fun isFromClearedSession(webView: WebView): Boolean {
        val epoch = obtainedEpoch.remove(webView) ?: return false
        return epoch != sessionEpoch
    }

    /**
     * 校验 WebView 当前的 baseContext 是否已切回 ApplicationContext，仅当满足该不变式时才允许进入空闲池。
     * 这是防止意外引入 Activity 引用的最后一道兜底。
     */
    private fun isSafeForSparePool(webView: WebView): Boolean {
        val ctx = webView.context
        val base = if (ctx is ContextWrapper) ctx.baseContext else ctx
        return base === base.applicationContext
    }

    /**
     * 释放全部实例（极端缺内存，或登出 / 换号后的会话清理）。
     *
     * 会话清理场景下会先自增 [sessionEpoch]：此后任何旧实例的回调 [recycle] 都只会被销毁，
     * 不会把上一个会话的页面重新放回池中。
     */
    override fun releaseAll() {
        try {
            sessionEpoch++
            spareWebView?.let { destroyQuietly(it) }
            spareWebView = null
            keepAlivePool.values.forEach { destroyQuietly(it) }
            keepAlivePool.clear()
        } catch (e: Exception) {
            Log.e(TAG, "releaseAll failed", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "releaseAll failed (linkage)", e)
        }
    }

    /**
     * 中等内存压力时调用：清空 keep-alive 池中所有缓存的 WebView，仅保留一个空闲热身实例。
     *
     * 主要应对 [onTrimMemory] 的 TRIM_MEMORY_BACKGROUND / TRIM_MEMORY_RUNNING_LOW 等档位：
     * 此时仍有继续使用的可能，因此保留 spare 让下一次 obtain 仍可秒开；
     * 但已经堆积的 keep-alive 实例（每个约 30~80MB）应当主动释放，给系统腾出内存。
     */
    override fun trimToSpare() {
        try {
            if (keepAlivePool.isEmpty()) return
            // 拷贝一份再清，避免遍历期间结构修改
            val snapshot = keepAlivePool.values.toList()
            keepAlivePool.clear()
            snapshot.forEach { destroyQuietly(it) }
        } catch (e: Exception) {
            Log.e(TAG, "trimToSpare failed", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "trimToSpare failed (linkage)", e)
        }
    }

    /**
     * 按设备内存等级计算 keep-alive 池容量：
     * - 低端（<256MB）：2 个，峰值约 160MB；
     * - 中端（256~511MB）：4 个，峰值约 320MB；
     * - 高端（≥512MB）：8 个，峰值约 640MB。
     *
     * 仅在前台内存充裕时才可能占满；一旦触发 onTrimMemory 会立即 trimToSpare/releaseAll 释放。
     *
     * 【业务取舍，非疏漏】keep-alive 保的是「返回文章页不重新加载、不丢滚动位置」，这是明确的
     * 业务收益；8 个是「尽可能多保留」的偏激进取值，不是漏配。若要下调，请按「回看 N 篇内不重载」
     * 反推，而不是按「看起来太多」随意改。
     */
    private fun calculateKeepAliveCapacity(context: Context): Int {
        val memoryClass =
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).memoryClass
        return when {
            memoryClass < 256 -> 2
            memoryClass < 512 -> 4
            else -> 8
        }
    }
}