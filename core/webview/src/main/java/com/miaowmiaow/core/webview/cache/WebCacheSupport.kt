package com.miaowmiaow.core.webview.cache

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.File

/**
 * 用缓存文件构造 HTML 响应：回填 `Content-Type`（含 charset）。
 *
 * 这一步不是可选优化——缓存命中时原始响应头已丢失，缺 charset 会让 GBK 等非 UTF-8 页面乱码。
 * 同时**不回放 `Set-Cookie`**：缓存页不应写 Cookie，否则可能复活上一会话的凭证。
 */
internal fun buildHtmlResponse(cachePath: String, fileName: String, file: File): WebResourceResponse {
    val parsed = WebCachePolicy.parseContentType(WebHtmlCacheMeta.read(cachePath, fileName))
    val mimeType = parsed.mimeType.ifEmpty { DEFAULT_HTML_MIME }
    return WebResourceResponse(mimeType, parsed.charset, file.inputStream())
}

/**
 * 找出可命中的缓存条目。
 *
 * 带凭据条目（`.cred`）只在**同源**请求下参与命中：内容可能属于当前账号，
 * 交给其他站点读取就是跨站泄露。匿名条目与身份无关，任何来源都可命中。
 *
 * 同源时优先取带凭据条目（更贴近当前账号），没有再退到匿名条目。
 */
internal fun firstCachedEntry(
    anonymousDir: File,
    credentialedDir: File?,
    url: String,
    referer: String?,
    request: WebResourceRequest,
): File? {
    val sameHost = WebCachePolicy.isSameHost(referer ?: request.headerValue("Origin"), url)
    val credentialed = credentialedDir?.takeIf { sameHost }
        ?.let { File(it, WebCachePolicy.resourceEntryName(url, credentialed = true)) }
    return credentialed?.takeIf { it.isFile && it.length() > 0L }
        ?: File(anonymousDir, WebCachePolicy.resourceEntryName(url, credentialed = false))
            .takeIf { it.isFile && it.length() > 0L }
}

/**
 * 用缓存文件构造静态资源响应。
 *
 * 命中时原始响应头已丢失，必须补回 CORS 头，否则 `crossorigin` 图片 / 跨域 `@font-face`
 * 会被浏览器判为 CORS 失败（页面表现为图片一直转圈）。
 *
 * 口径见 [WebCachePolicy.corsHeaders]：识别出合法 `Origin` 就精确回显，识别不出来（缺失 /
 * `null` / 非法值）降级为 `*`——**fail-open**。因为 `Origin` 是否出现在拦截层属 WebView 实现细节，
 * 按「看不到就当非 CORS」处理会重新踩回「二次进入图片转圈」的坑。
 */
internal fun buildResourceResponse(
    request: WebResourceRequest,
    file: File,
): WebResourceResponse {
    val response = WebResourceResponse(request.getMimeTypeFromUrl(), null, file.inputStream())
    response.responseHeaders = WebCachePolicy.corsHeaders(request.headerValue("Origin"))
    return response
}

/**
 * HTML 落盘闸门：源站策略 + 必须是 HTML 文档。
 *
 * `allowPrivate` 由用户设置决定：显式开启后才允许缓存 private HTML，no-store 始终拒绝。
 */
internal fun isStorableHtml(headers: Map<String, String>, allowPrivate: Boolean): Boolean =
    WebCachePolicy.allowsStorage(
        cacheControl = headers.headerValue("Cache-Control"),
        vary = headers.headerValue("Vary"),
        allowPrivate = allowPrivate,
    ) && WebCachePolicy.isStorableHtml(headers.headerValue("Content-Type"))

/**
 * HTML 主文档的缓存填充请求头。
 *
 * 与资源不同，HTML 允许带 Cookie：它的缓存键含 Cookie（[WebCachePolicy.htmlCacheKey]），
 * 本身就是**按身份隔离**的，不存在「匿名条目被跨源复用」的问题。
 * 请求头仍走白名单（[WebCachePolicy.cacheFillHeaders]），不再原样透传全部字段。
 */
internal fun htmlFillHeaders(
    request: WebResourceRequest,
    cookie: String?,
): Map<String, String> =
    WebCachePolicy.cacheFillHeaders(
        source = request.requestHeaders,
        referer = null,
        cookie = cookie,
    )
