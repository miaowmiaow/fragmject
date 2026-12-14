package com.example.fragmject.core.network.http

import android.util.Log
import com.example.fragmject.core.domain.session.SessionCacheCleaner
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * OkHttp 磁盘缓存的会话清理实现。
 *
 * 与 `core:webview` 的 `WebSessionCacheCleaner` 一起通过 Hilt `@IntoSet` 聚合：登出 /
 * 换号时先撤 Cookie，再清 HTTP 缓存，避免上一账号的身份响应在下一会话被复用。
 *
 * `evictAll` 是阻塞 IO，切到 [Dispatchers.IO]；缓存目录本身不删除，client 仍可继续使用。
 */
@Singleton
class OkHttpSessionCacheCleaner @Inject constructor(
    private val clients: OkHttpClients,
) : SessionCacheCleaner {

    override suspend fun clearSessionCaches() = withContext(Dispatchers.IO) {
        try {
            clients.clearCache()
            Log.d(TAG, "okhttp cache evicted")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "okhttp cache evict failed", e)
            throw e
        }
        Unit
    }

    private companion object {
        const val TAG = "OkHttpSessionCache"
    }
}
