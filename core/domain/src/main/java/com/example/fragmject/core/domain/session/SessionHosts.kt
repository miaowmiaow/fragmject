package com.example.fragmject.core.domain.session

import java.net.URI

/**
 * 业务站点域名配置。
 *
 * 不在 domain/webview 里写死 `wanandroid.com`：生产图由 `core:network` 用
 * `BuildConfig.BASE_URL` 派生并注入。`DEFAULT` 只作为直接构造（测试）的兜底。
 */
data class SessionHosts(
    /** 完整 host 与去掉 `www.` 的主域；Cookie 在两个域下可能各存一份。 */
    val hosts: List<String>,
    /** 用于读取/撤销会话 Cookie 的完整 URL。 */
    val cookieUrls: List<String>,
) {
    companion object {
        /**
         * 直接构造时的兜底（当前站点）。生产由 Hilt 注入 [fromBaseUrl] 的派生值，
         * 因此换域名只需改 `baseUrl`，不用动 domain/webview 代码。
         */
        val DEFAULT: SessionHosts = fromBaseUrl("https://www.wanandroid.com/")

        /** 从 API baseUrl 派生站点 host 与 Cookie URL；非法/空 URL 返回空配置。 */
        fun fromBaseUrl(baseUrl: String): SessionHosts {
            val uri = runCatching { URI(baseUrl) }.getOrNull()
            val host = uri?.host?.lowercase()?.takeIf { it.isNotBlank() }
                ?: return SessionHosts(emptyList(), emptyList())
            val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "https"
            val root = host.removePrefix("www.")
            val hosts = listOf(host, root).filter { it.isNotBlank() }.distinct()
            return SessionHosts(
                hosts = hosts,
                cookieUrls = hosts.map { "$scheme://$it/" },
            )
        }
    }
}
