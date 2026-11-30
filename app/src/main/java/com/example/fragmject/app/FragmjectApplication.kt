package com.example.fragmject.app

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import coil3.svg.SvgDecoder
import coil3.video.VideoFrameDecoder
import com.example.security.SecurityCheck
import com.example.security.SecurityConfig
import com.example.security.SecurityGuard
import com.example.fragmject.core.webview.WebViewPool
import com.example.fragmject.core.domain.system.SystemStorage
// 登记过的架构例外（ArchitectureTest 规则 21 白名单）：app 组合根不应引用数据实现层，
// 但 Coil 需要 core:network 里「图片专用」OkHttpClient 的 qualifier。
// 彻底消除需把 ImageLoader 装配下沉到同时可见 coil 与 network 的 core 模块，勿在此新增同类引用。
import com.example.fragmject.core.network.di.ImageOkHttpClient
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class FragmjectApplication : Application(), SingletonImageLoader.Factory {

    /**
     * 尽早启动安全防护。
     *
     * ============================ 为什么选 attachBaseContext ============================
     * Application 的启动顺序是：
     *   attachBaseContext → onCreate → ContentProvider.onCreate → Activity.onCreate
     *
     * 安全防护必须在「任何业务代码/第三方 SDK 初始化」之前完成两件事：
     *   1. ptrace 占坑（先占住 tracer，后续调试器 attach 会失败）；
     *   2. 首轮检测（判断进程在启动窗口内是否已被附加/注入）。
     * 放到 onCreate 或更晚，就会给攻击者留出「启动窗口」；放到 ContentProvider 更晚，
     * 且 Hilt 等框架的 ContentProvider 可能已经做了大量初始化。
     *
     * ============================ 为什么这里用 this 是安全的 ============================
     * [attachBaseContext] 阶段 Application 实例已创建，但 Context 尚未完全 attach。
     * [SecurityGuard.install] 只做两件事会用到 Context：
     *   - 判断 `context is Application` 以注册 Activity 生命周期回调；
     *   - 异步签名校验时读取 PackageManager。
     * 两者都不依赖「资源已 attach」的前提，因此在此时调用是安全的。
     *
     * ============================ 代价与 debug 包 ============================
     * 首轮检测是**同步**执行的（几十毫秒量级），会略微增加冷启动耗时；
     * 这是「尽早发现」与「启动速度」之间的有意取舍。
     * debug 包不安装防护（见 [attachBaseContext]），不影响本地开发调试。
     *
     * ============================ 为什么不再传 debugBypass / buildType ============================
     * 旧实现把「是 debug 包」「是采集变体」作为 `SecurityConfig` 参数传入库，由库决定跳过。
     * 这两个值是 dex 中的常量，apktool 改一个就能让签名校验整体不执行，因此已移除。
     * 现在：debug 包在本类中直接不调用 install（`BuildConfig.DEBUG` 在 release 中是常量 false，
     * R8 折叠掉该分支，release dex 中不存在跳过开关）。
     *
     * 签名期望摘要由 `:security` 在构建期编译进 native（`SEC_EXPECTED_SIG_SHA256`），不经过本类，
     * 也不进入 dex（见 `SecurityIntegrityChecks.signatureHit`）。
     */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (BuildConfig.DEBUG) return
        SecurityGuard.install(
            this,
            SecurityConfig(
                // PLT/GOT 检测默认关闭（误报会直接杀用户）；矩阵构建用 -PenablePltCheck=true 打开，
                // 目的是在 4 个系统版本上拿「hooks=0」的数据，作为能否默认开启的依据。
                checks = if (BuildConfig.ENABLE_PLT_CHECK) {
                    SecurityCheck.ALL
                } else {
                    SecurityCheck.DEFAULT
                },
                // native 不可用（so 缺失或加载失败）即阻断。否则 native 侧的签名守护与 CRC 全部失效，
                // 而签名比对会退化为 JVM 回退路径（期望集合为空，会放行）。
                requireNative = true,
            ),
        )
    }

    @Inject
    lateinit var webViewPool: WebViewPool

    @Inject
    lateinit var systemStorage: SystemStorage

    @Inject
    @ImageOkHttpClient
    lateinit var imageClient: OkHttpClient

    override fun onCreate() {
        // Hilt 在 super.onCreate() 内完成 @Inject 字段注入，webViewPool 必须在它之后使用
        super.onCreate()
        // WebView 池是进程级资源：装配（注册内存压力回调）、调试开关、启动预热都由池自己负责，
        // 组合根这里只决定「何时开始」，不再出现 onTrimMemory 档位映射之类的池策略。
        // 安全阻断时进程会在 ~1.2s 内被 native SIGKILL，跳过预热以免白建 WebView、拖慢提示页首帧。
        if (!SecurityGuard.isBlocked()) {
            webViewPool.install(debuggable = BuildConfig.DEBUG)
        }
    }

    /**
     * 单例 [ImageLoader]（Coil 3：Application 实现 [SingletonImageLoader.Factory] 即被自动识别）。
     *
     * **刻意关闭 [serviceLoaderEnabled]**：Coil 3 默认会通过 ServiceLoader 自动注册 classpath 上所有
     * 官方 fetcher / decoder，其中网络层会用一个「默认」`OkHttpClient`。本工程的图片请求必须走
     * [ImageOkHttpClient]（统一的网络安全配置），所以网络层、GIF / SVG / 视频解码器都在
     * `components` 里显式登记，不留自动注册的口子。新增 Coil 扩展模块时记得在这里手动 `add`。
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .serviceLoaderEnabled(false)
            .crossfade(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.10)
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .diskCache {
                DiskCache.Builder()
                    .directory(systemStorage.cacheDirectory())
                    .maxSizeBytes(50L * 1024 * 1024)
                    .build()
            }
            .components {
                add(OkHttpNetworkFetcherFactory(imageClient))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            .build()
    }
}
