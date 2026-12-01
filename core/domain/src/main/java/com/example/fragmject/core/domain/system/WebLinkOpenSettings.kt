package com.example.fragmject.core.domain.system

import kotlinx.coroutines.flow.StateFlow

/**
 * 网页内链接的打开方式。
 *
 * - `true`：保持当前行为，业务 WebView 拦截链接并新开文章页；
 * - `false`：原地跳转，由 WebView 自己加载并维护内部返回栈。
 */
interface WebLinkOpenSettings {
    val openInNewPage: StateFlow<Boolean>

    fun setOpenInNewPage(value: Boolean)
}
