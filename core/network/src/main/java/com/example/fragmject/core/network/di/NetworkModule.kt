package com.example.fragmject.core.network.di

import android.content.Context
import com.example.fragmject.core.data.contract.remote.ArticleRemoteDataSource
import com.example.fragmject.core.data.contract.remote.CacheFillDataSource
import com.example.fragmject.core.data.contract.remote.CommonRemoteDataSource
import com.example.fragmject.core.data.contract.remote.DownloadRemoteDataSource
import com.example.fragmject.core.data.contract.remote.MyRemoteDataSource
import com.example.fragmject.core.data.contract.remote.ProjectRemoteDataSource
import com.example.fragmject.core.data.contract.remote.UserRemoteDataSource
import com.example.fragmject.core.domain.session.SessionCacheCleaner
import com.example.fragmject.core.domain.session.SessionHosts
import com.example.fragmject.core.network.BuildConfig
import com.example.fragmject.core.network.OkHttpFileDownloader
import com.example.fragmject.core.network.http.AssetsFallbackInterceptor
import com.example.fragmject.core.network.http.GsonUtils
import com.example.fragmject.core.network.http.OkHttpClients
import com.example.fragmject.core.network.http.OkHttpSessionCacheCleaner
import com.example.fragmject.core.network.http.SessionExpiryInterceptor
import com.example.fragmject.core.network.service.ArticleService
import com.example.fragmject.core.network.service.CommonService
import com.example.fragmject.core.network.service.MyService
import com.example.fragmject.core.network.service.ProjectService
import com.example.fragmject.core.network.service.UserService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Qualifier
import javax.inject.Singleton

/** 下载专用 OkHttpClient 的 qualifier。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadOkHttpClient

/** 图片加载（Coil）专用 OkHttpClient 的 qualifier。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ImageOkHttpClient

/**
 * 网络层 Hilt 模块：集中提供 OkHttpClient、Retrofit、下载器与各数据源。
 *
 * client 一律经 [OkHttpClients] 构建并以 @Singleton 持有，取代原 OkUtils 的静态缓存。
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * 业务站点域名从 API baseUrl 派生：换域名只改 `baseUrl`，
     * 不再在 core:domain / core:webview 里写死 wanandroid.com。
     */
    @Provides
    @Singleton
    fun provideSessionHosts(): SessionHosts = SessionHosts.fromBaseUrl(BuildConfig.BASE_URL)

    @Provides
    @Singleton
    fun provideAssetsFallbackInterceptor(
        @ApplicationContext context: Context,
    ): AssetsFallbackInterceptor = AssetsFallbackInterceptor(context)

    @Provides
    @Singleton
    fun provideOkHttpClient(
        clients: OkHttpClients,
        fallbackInterceptor: AssetsFallbackInterceptor,
        sessionExpiryInterceptor: SessionExpiryInterceptor,
    ): OkHttpClient = clients.http().newBuilder()
        // assets 兜底只在 debug 生效：release 不装这层拦截器，
        // 避免线上保留「请求失败后读 assets」的分支。
        .apply { if (BuildConfig.DEBUG) addInterceptor(fallbackInterceptor) }
        // 业务失败仍是 HTTP 200，会话失效只能从响应体识别；放在应用拦截器链最后，
        // 保证 Retrofit 拿到的 body 已被 peek 过但不被消费。
        .addInterceptor(sessionExpiryInterceptor)
        .build()

    /** 把 OkHttp 缓存清理器加入会话清理集合（与 core:webview 的实现一起注入）。 */
    @Provides
    @IntoSet
    fun provideOkHttpSessionCacheCleaner(
        cleaner: OkHttpSessionCacheCleaner,
    ): SessionCacheCleaner = cleaner

    @Provides
    @Singleton
    @DownloadOkHttpClient
    fun provideDownloadClient(clients: OkHttpClients): OkHttpClient = clients.noCache()

    /**
     * 缓存填充专用下载器：client 不挂 CookieJar。
     *
     * WebView 的「匿名」缓存条目必须与身份无关；共享 client 会自动补 Cookie，
     * 因此这里单独构建一条链路。带凭据的填充由调用方显式传 `Cookie` 头。
     */
    @Provides
    @Singleton
    @CacheFillDataSource
    fun provideCacheFillDownloader(clients: OkHttpClients): DownloadRemoteDataSource =
        OkHttpFileDownloader(clients.cacheFill())

    @Provides
    @Singleton
    @ImageOkHttpClient
    fun provideImageClient(clients: OkHttpClients): OkHttpClient = clients.noCache()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.BASE_URL)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create(GsonUtils.gson))
        .build()

    @Provides
    @Singleton
    fun provideDownloader(
        @DownloadOkHttpClient client: OkHttpClient,
    ): DownloadRemoteDataSource = OkHttpFileDownloader(client)

    @Provides
    @Singleton
    fun provideArticleDataSource(retrofit: Retrofit): ArticleRemoteDataSource =
        retrofit.create(ArticleService::class.java)

    @Provides
    @Singleton
    fun provideProjectDataSource(retrofit: Retrofit): ProjectRemoteDataSource =
        retrofit.create(ProjectService::class.java)

    @Provides
    @Singleton
    fun provideCommonDataSource(retrofit: Retrofit): CommonRemoteDataSource =
        retrofit.create(CommonService::class.java)

    @Provides
    @Singleton
    fun provideUserRemoteDataSource(retrofit: Retrofit): UserRemoteDataSource =
        retrofit.create(UserService::class.java)

    @Provides
    @Singleton
    fun provideMyRemoteDataSource(retrofit: Retrofit): MyRemoteDataSource =
        retrofit.create(MyService::class.java)
}
