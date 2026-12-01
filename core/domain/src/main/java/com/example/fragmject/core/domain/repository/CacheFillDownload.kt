package com.example.fragmject.core.domain.repository

import javax.inject.Qualifier

/**
 * 缓存填充专用下载端口。
 *
 * WebView 资源缓存按「匿名 / 带凭据」分级，匿名条目必须与身份无关，因此该端口背后的
 * HTTP client **不得挂 CookieJar**：需要凭据时只能由调用方显式写入 `Cookie` 请求头。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CacheFillDownload
