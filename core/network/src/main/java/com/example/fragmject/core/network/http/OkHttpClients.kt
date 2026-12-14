package com.example.fragmject.core.network.http

import android.content.Context
import com.example.fragmject.core.android.platform.cache.CacheDirs
import com.example.fragmject.core.android.platform.cache.CacheUtils
import com.example.fragmject.core.data.contract.http.SslConfig
import com.example.fragmject.core.network.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext

/**
 * OkHttpClient 构建器（无静态状态，可注入、可替换）。
 *
 * 取代原 `OkUtils` 的 object + @Volatile 静态缓存（该类已移除）：
 * - 不再持有可变静态状态与「配置变更后失效」逻辑（原 setSslConfig 为死代码）；
 * - CookieJar 由外部注入，便于单测与替换；
 * - SSL 配置作为构建方法的可选参数传入（默认 null = 系统默认校验），不进入 DI 图，
 *   避免 Hilt 试图构造含 Array<InputStream> 的配置对象。
 *
 * 工厂统一拥有连接池、线程池与磁盘缓存，调用方以 Hilt @Singleton 持有派生 client。
 */
@Singleton
class OkHttpClients internal constructor(
    /** 仅在属性初始化器里消费（[sharedCache]），故不作为属性持有。 */
    cacheFactory: () -> Cache,
    private val cookieJar: CookieJar,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        cookieJar: CookieJar,
    ) : this(
        // 固定 internal cache：外置 cache 在部分 ROM 上 evictAll 可能失败，
        // 且对 shell/备份工具可读；HTTP 缓存不应落在外部存储。
        { Cache(CacheUtils.getInternalDirFile(context, CacheDirs.OKHTTP), CACHE_SIZE_BYTES) },
        cookieJar,
    )

    private val sharedClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(MAX_IDLE_CONNECTIONS, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES))
        .build()
    private val sharedCache by lazy(cacheFactory)
    private val privateApiCacheInterceptor = PrivateApiCacheInterceptor()
    private val defaultHttpClient by lazy {
        baseBuilder(null)
            .cache(sharedCache)
            .addInterceptor(privateApiCacheInterceptor)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
    private val defaultNoCacheClient by lazy { buildNoCache(null) }

    private fun baseBuilder(ssl: SslConfig?, logResponseBody: Boolean = true): OkHttpClient.Builder {
        val builder = sharedClient.newBuilder()
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // 显式声明 HTTP/2 优先，明确连接复用预期；服务端不支持时 OkHttp 会自动降级到 HTTP/1.1
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .cookieJar(cookieJar)

        // 仅当存在有效 SSL 配置时才启用自定义 SSL；否则使用系统默认实现，
        // 避免在未配置证书时传入 null trustManager 或做无意义的 SSLContext 构建。
        if (ssl != null && hasSslConfig(ssl)) {
            val keyManagers = HttpsUtils.prepareKeyManager(ssl.clientCertificate, ssl.clientCertificatePwd)
            val trustManager = HttpsUtils.prepareX509TrustManager(ssl.serverCertificates)
            if (trustManager != null) {
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(keyManagers, arrayOf(trustManager), null)
                builder.sslSocketFactory(sslContext.socketFactory, trustManager)
            }
        }

        // 仅在 Debug 包添加日志拦截器；Release 包完全不添加，避免每个请求上的
        // 日志字符串拼接与拦截器链开销，同时从根上防止账号 / Cookie 等敏感数据经日志泄露。
        //
        // 用 [DebugHttpLogger] 而不是 HttpLoggingInterceptor.BODY：后者的 BODY 级会把请求体原文
        // 打进 logcat，而登录 / 注册的密码就在表单体里。日志口径见该类的 KDoc：
        // 请求体永不打印，凭据端点额外屏蔽响应体，敏感头一律打码。
        //
        // 挂在应用拦截器（addInterceptor）：请求侧看不到 CookieJar 注入的 Cookie，
        // 响应侧已由 BridgeInterceptor 完成 gzip 解压（网络拦截器拿到的是压缩流）。
        if (BuildConfig.DEBUG) {
            builder.addInterceptor(DebugHttpLogger(logResponseBody = logResponseBody))
        }
        return builder
    }

    /** 业务请求 client：带共享磁盘缓存、总调用超时与 Debug 日志。 */
    fun http(ssl: SslConfig? = null): OkHttpClient =
        if (ssl == null) {
            defaultHttpClient
        } else {
            baseBuilder(ssl)
                .cache(sharedCache)
                .addInterceptor(privateApiCacheInterceptor)
                // 只给 API 调用加总超时；下载/图片走 noCache，大文件不能被 30s 误杀
                .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        }

    /** 图片加载 / 流式下载复用连接池与线程池，不创建磁盘缓存。 */
    fun noCache(ssl: SslConfig? = null): OkHttpClient =
        if (ssl == null) defaultNoCacheClient else buildNoCache(ssl)

    /**
     * 缓存填充专用 client：**不带 CookieJar**。
     *
     * WebView 资源缓存的匿名探测依赖「请求里确实没有 Cookie」。共享 client 挂了 CookieJar，
     * OkHttp 的 `BridgeInterceptor` 会在请求没有 `Cookie` 头时自动补上会话 Cookie，
     * 使「匿名」条目实际带身份，进而被跨源命中。
     *
     * 需要凭据的填充由调用方显式传 `Cookie` 头，不依赖 CookieJar。
     */
    fun cacheFill(): OkHttpClient = buildNoCache(null)
        .newBuilder()
        .cookieJar(okhttp3.CookieJar.NO_COOKIES)
        .build()

    /**
     * 清空共享磁盘缓存；登出 / 换号时由 [OkHttpSessionCacheCleaner] 调用。
     *
     * 只清条目，不关闭也不删除目录：client 是进程级单例，登出后仍要能继续发请求。
     */
    internal fun clearCache() {
        sharedCache.evictAll()
    }

    /** 流式下载 / 图片加载：只保留请求行与头部日志，不取响应体预览（大文件会刷屏）。 */
    private fun buildNoCache(ssl: SslConfig?): OkHttpClient =
        baseBuilder(ssl, logResponseBody = false).build()

    /** 智能判断：仅当服务端证书非空，或客户端证书 + 密码齐全时才返回 true。 */
    private fun hasSslConfig(ssl: SslConfig): Boolean {
        return (ssl.serverCertificates?.isNotEmpty() == true) ||
            (ssl.clientCertificate != null && !ssl.clientCertificatePwd.isNullOrBlank())
    }

    private companion object {
        /** OkHttp 磁盘缓存大小：50MB */
        const val CACHE_SIZE_BYTES: Long = 50L * 1024 * 1024

        /** 网络超时：连接/读/写均放宽到 15s，对弱网更友好 */
        const val TIMEOUT_SECONDS: Long = 15L

        /** API 总调用超时：读/写超时只管单次 IO，重定向 + 重试叠加仍可能长时间挂住 */
        const val CALL_TIMEOUT_SECONDS: Long = 30L

        /** 连接池：默认 5 条对首屏并发偏紧，提升到 8 让同源接口更易复用 TLS 连接 */
        const val MAX_IDLE_CONNECTIONS: Int = 8
        const val KEEP_ALIVE_MINUTES: Long = 5L
    }
}
