package com.example.fragmject.core.webview.di

import com.example.fragmject.core.domain.session.SessionCacheCleaner
import com.example.fragmject.core.domain.system.WebCacheCleaner
import com.example.fragmject.core.domain.system.WebLinkOpenSettings
import com.example.fragmject.core.webview.cache.WebResourceCache
import com.example.fragmject.core.webview.cache.WebResourceCacheManager
import com.example.fragmject.core.webview.pool.WebViewPool
import com.example.fragmject.core.webview.pool.WebViewPoolManager
import com.example.fragmject.core.webview.session.WebSessionCacheCleaner
import com.example.fragmject.core.webview.settings.SharedPreferencesWebCacheSettings
import com.example.fragmject.core.webview.settings.SharedPreferencesWebLinkOpenSettings
import com.example.fragmject.core.webview.settings.WebCacheSettings
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/**
 * WebView Hilt 绑定：
 * - 把 [WebViewPoolManager] 单例绑定到 core:webview 的 [WebViewPool] 契约（池生命周期）；
 * - 把 [WebResourceCacheManager] 单例绑定到 [WebResourceCache] 契约（资源缓存与加载优化）；
 * - 同时绑定为 [WebCacheCleaner]（设置页清缓存：取消在途下载 + 删除资源/HTML 缓存）；
 * - WebSessionCacheCleaner 通过 @IntoSet 加入 SessionCacheCleaner 集合：
 *   登出清理需要同时覆盖 WebView 与 OkHttp，由 AuthSessionCoordinator 注入的集合聚合。
 * 使消费方只依赖接口而非具体实现。
 *
 * 会话清理只覆盖 WebView 侧的磁盘缓存、池化实例与 WebStorage；OkHttp 由
 * `OkHttpSessionCacheCleaner` 负责，Coil 缓存不参与登出清理。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class WebViewModule {

    @Binds
    @Singleton
    abstract fun bindWebViewPool(impl: WebViewPoolManager): WebViewPool

    @Binds
    @Singleton
    abstract fun bindWebResourceCache(impl: WebResourceCacheManager): WebResourceCache

    @Binds
    @Singleton
    abstract fun bindWebCacheSettings(impl: SharedPreferencesWebCacheSettings): WebCacheSettings

    @Binds
    @Singleton
    abstract fun bindWebCacheCleaner(impl: WebResourceCacheManager): WebCacheCleaner

    @Binds
    @IntoSet
    @Singleton
    abstract fun bindSessionCacheCleaner(impl: WebSessionCacheCleaner): SessionCacheCleaner

    @Binds
    @Singleton
    abstract fun bindWebLinkOpenSettings(
        impl: SharedPreferencesWebLinkOpenSettings,
    ): WebLinkOpenSettings
}

/**
 * 供 Compose 组件（WebViewContainer.kt / WebScreen.kt）获取契约实例的 Hilt EntryPoint。
 *
 * Composable 无法直接使用 @Inject 构造注入，故通过 [dagger.hilt.android.EntryPointAccessors]
 * 从 ApplicationContext 获取已由 Hilt 管理的单例；这里暴露接口而非具体实现，
 * 使 WebView 组件只依赖 core:webview 契约，进一步切断对具体实现的耦合。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WebViewPoolEntryPoint {
    fun webViewPool(): WebViewPool

    fun webResourceCache(): WebResourceCache

    /** 缓存策略设置（设置页开关与首次使用提示）。 */
    fun webCacheSettings(): WebCacheSettings
}
