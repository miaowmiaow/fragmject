package com.example.fragmject.core.webview.pool

import android.content.Context
import android.webkit.WebView

/**
 * WebView 池生命周期契约。
 *
 * 定义在 core:webview：app 层、article/impl 与其他 WebView 消费方仅依赖本接口，
 * 不再直接依赖 WebViewPoolManager 具体实现，从而切断「组件 → 实现」耦合。
 *
 * 缓存与加载优化职责已拆至 [com.example.fragmject.core.webview.cache.WebResourceCache]，与池生命周期解耦。
 * 实现见 core:webview 的 [WebViewPoolManager]（由 Hilt 以单例提供）。
 */
interface WebViewPool {
    /**
     * 进程级装配：由实现自行注册内存压力回调（`onTrimMemory` / `onLowMemory` 的档位映射
     * 属于池的内部策略，组合根不再感知）、按需开启调试、并做启动预热。
     *
     * 组合根（`:app`）只负责在 `Application.onCreate` 调一次，之后不再有池相关代码；
     * 整个进程只应调用一次，重复调用由实现忽略。
     *
     * @param debuggable 是否开启 WebView 远程调试。仅可调试包传 true，
     *   release 传 false（`BuildConfig.DEBUG` 在 release 为常量 false，R8 会折叠掉该分支）。
     */
    fun install(debuggable: Boolean)

    /** 获取一个 WebView 实例（keep-alive 命中 → 空闲位 → 全新创建）。 */
    fun obtain(context: Context, url: String): WebView

    /** 回收 WebView：解绑回调、切回 ApplicationContext，视情况进入 keep-alive 池或销毁。 */
    fun recycle(webView: WebView)

    /** 内存吃紧时清空 keep-alive 池，仅保留一个空闲热身实例。 */
    fun trimToSpare()

    /** 极端缺内存时彻底释放所有 WebView。 */
    fun releaseAll()
}
