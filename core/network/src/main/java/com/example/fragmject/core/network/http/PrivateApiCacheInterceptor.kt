package com.example.fragmject.core.network.http

import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 带身份的接口禁用 HTTP 磁盘缓存。
 *
 * 业务 client 挂了 50MB Cache；`lg/`、`user/lg/` 前缀与 `user/logout` 的响应与 Cookie
 * 相关，不能跨会话复用。登出时还会 `evictAll`（见 [OkHttpSessionCacheCleaner]），
 * 这里再加一道请求侧防线：即使源站返回可缓存头，也不写入、不命中缓存。
 */
internal class PrivateApiCacheInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!isPrivateApiPath(request.url.encodedPath)) {
            return chain.proceed(request)
        }
        val noStore = CacheControl.Builder().noStore().noCache().build()
        return chain.proceed(request.newBuilder().cacheControl(noStore).build())
    }
}

/**
 * 需要登录才能访问的接口前缀。
 *
 * - `lg/` 前缀：收藏、积分、分享等；
 * - `user/lg/` 前缀：我的文章等；
 * - `user/logout`：GET 请求，绝不能被缓存命中而跳过远端登出。
 *
 * `user/login` / `user/register` 是 POST，OkHttp 本身不缓存，无需列进来。
 */
internal fun isPrivateApiPath(path: String): Boolean =
    path.startsWith("/lg/") ||
        path.startsWith("/user/lg/") ||
        path.startsWith("/user/logout")
