package com.miaowmiaow.feature.article

import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import kotlinx.serialization.Serializable

/**
 * Article Feature — 文章域路由表。
 *
 * WebView 文章详情（跨域共享入口）。
 */
@Serializable
data class ArticleWebNavKey(val url: String) : DetailPaneNavKey