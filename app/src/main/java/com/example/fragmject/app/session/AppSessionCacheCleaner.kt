package com.example.fragmject.app.session

import android.content.Context
import coil3.SingletonImageLoader
import com.example.fragmject.core.domain.session.SessionCacheCleaner
import com.example.fragmject.core.domain.system.HttpImageCacheCleaner
import com.example.fragmject.core.webview.WebSessionCacheCleaner
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * 会话残留缓存清理的组合实现（组合根专属）。
 *
 * WebView 的磁盘缓存 / 池 / WebStorage 在 `core:webview`，OkHttp 磁盘缓存在 `core:network`，
 * Coil 内存与磁盘缓存由 `:app` 装配；三者没有共同的下层模块，只能由组合根组合。
 *
 * 逐项尝试并保留首个失败：前一项失败不应导致后一项完全不清。取消信号原样抛出。
 * 所有清理切到 IO：Cookie 撤销之后这里可能涉及大量文件删除，不能占主线程。
 */
@Singleton
class AppSessionCacheCleaner @Inject constructor(
    private val webViewCleaner: WebSessionCacheCleaner,
    private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context,
) : SessionCacheCleaner {

    override suspend fun clearSessionCaches() {
        withContext(Dispatchers.IO) {
            var failure: Exception? = null

            suspend fun attempt(block: suspend () -> Unit) {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = failure?.apply { addSuppressed(e) } ?: e
                }
            }

            attempt { webViewCleaner.clearSessionCaches() }
            attempt { okHttpClient.cache?.evictAll() }
            attempt {
                val imageLoader = SingletonImageLoader.get(context)
                imageLoader.memoryCache?.clear()
                imageLoader.diskCache?.clear()
            }
            failure?.let { throw it }
        }
    }
}

/**
 * 把组合实现绑定到 `core:domain` 的 [SessionCacheCleaner] 端口。
 *
 * 绑定从 `core:webview` 移到组合根：只有这里同时看得到 WebView、OkHttp 与 Coil。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SessionCleanerModule {

    @Binds
    @Singleton
    abstract fun bindSessionCacheCleaner(impl: AppSessionCacheCleaner): SessionCacheCleaner

    @Binds
    @Singleton
    abstract fun bindHttpImageCacheCleaner(
        impl: AppHttpImageCacheCleaner,
    ): HttpImageCacheCleaner
}
