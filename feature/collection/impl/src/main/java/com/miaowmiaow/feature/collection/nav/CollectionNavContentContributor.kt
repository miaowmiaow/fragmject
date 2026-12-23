package com.miaowmiaow.feature.collection.nav

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.feature.collection.MyCollectNavKey
import com.miaowmiaow.feature.collection.MyShareNavKey
import com.miaowmiaow.feature.collection.ShareArticleNavKey
import com.miaowmiaow.feature.collection.ui.mycollection.MyCollectScreen
import com.miaowmiaow.feature.collection.ui.myshare.MyShareScreen
import com.miaowmiaow.feature.collection.ui.share.ShareArticleScreen

/**
 * Collection Feature 导航内容贡献者：注册本域 NavKey → 渲染器映射。
 */
object CollectionNavContentContributor : NavContentContributor {
    override fun contribute(registry: NavContentRegistry) {
        registry.register<MyCollectNavKey> {
            MyCollectScreen()
        }
        registry.register<MyShareNavKey> {
            MyShareScreen()
        }
        registry.register<ShareArticleNavKey> {
            ShareArticleScreen()
        }
    }
}
