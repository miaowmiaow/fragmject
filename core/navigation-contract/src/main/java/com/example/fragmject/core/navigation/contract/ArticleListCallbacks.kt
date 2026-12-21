package com.example.fragmject.core.navigation.contract

/**
 * 文章列表卡片的四类导航回调集合。
 *
 * 各 feature 的文章列表页共用同一组跳转（文章详情 / 用户主页 / 体系树 / 封面预览），
 * 收敛到 [Navigators.articleListCallbacks] 避免每页重复四段 remember 封装。
 * 纯 Kotlin 类型，不引入 Compose/Material 依赖。
 */
data class ArticleListCallbacks(
    val onArticleClick: (String) -> Unit,
    val onUserClick: (String) -> Unit,
    val onFooterClick: (String) -> Unit,
    val onCoverClick: (String) -> Unit,
)

fun Navigators.articleListCallbacks(): ArticleListCallbacks = ArticleListCallbacks(
    onArticleClick = article::openArticle,
    onUserClick = user::openUserProfile,
    onFooterClick = home::openSystemTree,
    onCoverClick = { url -> picture.openPicturePreview(listOf(url)) },
)
