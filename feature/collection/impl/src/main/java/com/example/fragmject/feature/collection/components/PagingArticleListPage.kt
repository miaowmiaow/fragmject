package com.example.fragmject.feature.collection.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.domain.CollectState
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.ArticlePagingList
import com.example.fragmject.core.ui.components.ContentStateBox
import com.example.fragmject.core.ui.components.TitleBar
import com.example.fragmject.core.ui.components.contentPhase
import com.example.fragmject.core.ui.components.rememberCollectInteraction

/**
 * 公共「文章列表页」Paging 版：统一 MyShareScreen 等页面重复的
 * 「标题栏 + ContentStateBox + ArticlePagingList」骨架。
 */
@Composable
fun PagingArticleListPage(
    title: String,
    pagingItems: LazyPagingItems<Article>,
    collectState: CollectState,
) {
    val articleNavigator = LocalNavigators.current.article
    val userNavigator = LocalNavigators.current.user
    val homeNavigator = LocalNavigators.current.home
    val pictureNavigator = LocalNavigators.current.picture
    val onNavigateUp = LocalOnNavigateUp.current
    val collectInteraction = rememberCollectInteraction(collectState)
    Scaffold(
        topBar = {
            TitleBar(
                title = title,
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        ContentStateBox(
            phase = pagingItems.contentPhase(),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            minShowMillis = NAV_TRANSITION_DURATION_MS,
            onRetry = { pagingItems.retry() },
        ) {
            ArticlePagingList(
                pagingItems = pagingItems,
                collectInteraction = collectInteraction,
                onArticleClick = articleNavigator::openArticle,
                onUserClick = userNavigator::openUserProfile,
                onFooterClick = homeNavigator::openSystemTree,
                onCoverClick = { url -> pictureNavigator.openPicturePreview(listOf(url)) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            )
        }
    }
}
