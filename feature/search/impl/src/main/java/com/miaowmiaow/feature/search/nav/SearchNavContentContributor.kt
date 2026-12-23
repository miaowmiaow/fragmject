package com.miaowmiaow.feature.search.nav

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.search.SearchNavKey
import com.miaowmiaow.feature.search.ui.search.SearchScreen

/**
 * Search Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object SearchNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<SearchNavKey> { navKey ->
            SearchScreen(key = navKey.key)
        }
    }
}
