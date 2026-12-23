package com.miaowmiaow.feature.article.nav

import androidx.compose.runtime.key
import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.article.ui.web.ArticleWebScreen

/**
 * Article Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object ArticleNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<ArticleWebNavKey> { navKey ->
            key(navKey.url) {
                ArticleWebScreen(url = navKey.url)
            }
        }
    }
}