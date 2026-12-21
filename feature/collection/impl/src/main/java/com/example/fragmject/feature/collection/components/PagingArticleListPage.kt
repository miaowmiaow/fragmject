package com.example.fragmject.feature.collection.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.domain.CollectState
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.contract.articleListCallbacks
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.ArticlePagingList
import com.example.fragmject.core.ui.components.PagingContentBox
import com.example.fragmject.core.ui.components.TitleScaffold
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
    val navigators = LocalNavigators.current
    val callbacks = remember(navigators) { navigators.articleListCallbacks() }
    val onNavigateUp = LocalOnNavigateUp.current
    val collectInteraction = rememberCollectInteraction(collectState)
    TitleScaffold(title = title, onNavigateUp = onNavigateUp) { innerPadding ->
        PagingContentBox(
            pagingItems = pagingItems,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            minShowMillis = NAV_TRANSITION_DURATION_MS,
        ) {
            ArticlePagingList(
                pagingItems = pagingItems,
                collectInteraction = collectInteraction,
                onArticleClick = callbacks.onArticleClick,
                onUserClick = callbacks.onUserClick,
                onFooterClick = callbacks.onFooterClick,
                onCoverClick = callbacks.onCoverClick,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            )
        }
    }
}
