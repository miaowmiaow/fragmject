package com.example.fragmject.core.network.http

import android.util.Log
import com.example.fragmject.core.domain.session.CookieStore
import okhttp3.Cookie
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp 与 WebView 的 Cookie 桥接。
 *
 * 经 core:domain 的 [CookieStore] 端口读写，使 core:network 无需（也不允许）
 * 反向依赖 core:webview，同时便于用 fake 实现做单测。
 */
@Singleton
class CookieJar @Inject constructor(
    private val store: CookieStore,
) : okhttp3.CookieJar {

    // Http 发送请求前回调，Request 中设置 Cookie
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        // CookieStore.getCookie() 期望完整 URL（含 scheme），传 host 在部分系统上可能取不到 Cookie
        val cookiesStr = store.getCookie(url.toString()).orEmpty()
        if (cookiesStr.isEmpty()) return emptyList()
        // 用字符重载而非 ";" .toRegex()：toRegex() 每次都会 Pattern.compile，
        // 而 loadForRequest 是 OkHttp 每请求必调的回调
        return cookiesStr.split(';').mapNotNull { Cookie.parse(url, it.trim()) }
    }

    // Http 请求结束，Response 中有 Cookie 时候回调
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        try {
            // 一次批量提交：N 个 Set-Cookie 不再串行等待 N 次主线程回调。
            // 写入失败会原样向上抛：认证编排据此回滚，避免「服务端已登录、本地没有会话」的半登录态。
            store.setCookies(url.toString(), cookies.map { it.toString() })
        } finally {
            // 持久化失败不抛：Cookie 已在内存中生效，下一次 flush 会再尝试；
            // 抛出去会让一次成功的登录请求变成 IOException，诱导用户重复登录。
            try {
                store.flush()
            } catch (e: Exception) {
                Log.e(TAG, "cookie flush failed", e)
            }
        }
    }

    private companion object {
        const val TAG = "CookieJar"
    }
}
