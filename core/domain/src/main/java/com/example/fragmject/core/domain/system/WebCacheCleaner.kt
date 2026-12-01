package com.example.fragmject.core.domain.system

/**
 * WebView 自定义磁盘缓存清理端口。
 *
 * 只负责取消在途下载并删除 `web_cache` / `web_html_cache`，
 * 不涉及 Cookie、WebStorage 或 WebView 原生 HTTP 缓存。
 */
interface WebCacheCleaner {
    suspend fun clearWebCaches()
}
