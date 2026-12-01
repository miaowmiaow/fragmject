package com.example.fragmject.core.data.repository.system

import android.content.Context
import android.util.Log
import com.example.fragmject.core.android.platform.cache.CacheDirs
import com.example.fragmject.core.android.platform.cache.CacheUtils
import com.example.fragmject.core.domain.result.SimpleResult
import com.example.fragmject.core.domain.system.HttpImageCacheCleaner
import com.example.fragmject.core.domain.system.SystemStorage
import com.example.fragmject.core.domain.system.WebCacheCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SystemStorage] 的 data 层实现。
 *
 * 缓存目录与清理范围等业务规则收敛在此，UI 不再直接接触 CacheUtils：
 * - 下载成品（应用专属外部文件目录）不在缓存目录内，天然不参与清理；
 * - [CacheDirs.PROTECTED] 中的常驻缓存由进程内单例长期持有，不能直接删目录，
 *   由 [HttpImageCacheCleaner] 走 `evictAll` / `clear` 清空条目；
 * - WebView 自定义缓存由 [WebCacheCleaner] 处理：先取消在途下载再删
 *   `web_cache` / `web_html_cache`，通用目录清理不再重复删除这两个目录。
 */
@Singleton
class SystemStorageImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val webCacheCleaner: WebCacheCleaner,
    private val httpImageCacheCleaner: HttpImageCacheCleaner,
) : SystemStorage {

    private val _cacheSizeText = MutableStateFlow("0KB")
    override val cacheSizeText: StateFlow<String> = _cacheSizeText.asStateFlow()

    private val _isClearing = MutableStateFlow(false)
    override val isClearing: StateFlow<Boolean> = _isClearing.asStateFlow()

    // 刻意不在 init 中统计缓存大小：本单例由 :app 组合根注入（用于 Coil 磁盘缓存目录），
    // 会在 Application 阶段被实例化，而 getTotalSize 要递归遍历 cacheDir + externalCacheDir
    // 并对每个文件做两次 stat（web_cache 上限 5000 文件 → 万级 stat），与冷启动首屏抢 IO。
    // 改由消费者按需触发：设置页进入时 SettingViewModel 会调 refreshCacheSize()。

    override fun cacheDirectory(): File = CacheUtils.getDirFile(context, CacheDirs.COIL)

    override suspend fun refreshCacheSize() = withContext(Dispatchers.IO) {
        _cacheSizeText.value = CacheUtils.getTotalSize(context)
    }

    override suspend fun clearCache(): SimpleResult {
        // 在调用方线程置位，保证 UI 能立即观察到「清理中」；
        // 用 try/finally 兜底：取消（页面退出）或异常时也必须复位，避免按钮永久禁用。
        _isClearing.value = true
        return try {
            withContext(Dispatchers.IO) {
                try {
                    // 先取消 WebView 在途下载并删除资源/HTML 缓存，再清其余目录；
                    // 顺序反了的话，在途下载可能在删除后又把 web_cache 写回来。
                    webCacheCleaner.clearWebCaches()
                    // Coil/OkHttp 由单例持有，不能删目录，只能走 API 清空条目；
                    // 目录仍保留在 PROTECTED，避免破坏其 journal/lock。
                    httpImageCacheCleaner.clearCaches()
                    // web 目录由上面的专用清理器负责，这里跳过，避免刚重建的空目录又被整体删除。
                    CacheUtils.clearAllCache(
                        context,
                        CacheDirs.PROTECTED + CacheDirs.WEB + CacheDirs.WEB_HTML,
                    )
                    _cacheSizeText.value = CacheUtils.getTotalSize(context)
                    SimpleResult(success = true)
                } catch (e: CancellationException) {
                    // 旧实现的 runCatching 会把取消吞成失败结果，破坏结构化并发
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "clearCache failed", e)
                    SimpleResult(success = false, message = "清除缓存失败，请重试")
                }
            }
        } finally {
            _isClearing.value = false
        }
    }

    private companion object {
        const val TAG = "SystemStorage"
    }

}
