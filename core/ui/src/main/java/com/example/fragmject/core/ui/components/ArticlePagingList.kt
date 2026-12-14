package com.example.fragmject.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.ui.mapper.rememberArticleFeedData

/**
 * 文章分页列表的公共骨架：下拉刷新 + 分页脚注 + FeedCard。
 *
 * 页面级差异（标题栏、搜索框、Tab、内容态）留在各自 Screen；导航一律通过回调传入，
 * 避免 core:ui 反向依赖 navigation。
 */
@Composable
fun ArticlePagingList(
    pagingItems: LazyPagingItems<Article>,
    collectInteraction: CollectInteraction,
    onArticleClick: (String) -> Unit,
    onUserClick: (String) -> Unit,
    onFooterClick: (String) -> Unit,
    onCoverClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onRefresh: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(10.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    headerContent: (LazyListScope.() -> Unit)? = null,
    itemModifier: Modifier = Modifier,
) {
    PagingSwipeRefreshBox(
        pagingItems = pagingItems,
        modifier = modifier,
        listState = listState,
        onRefresh = onRefresh,
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        keyWithIndex = { index, item -> "${item.id}_$index" },
        contentType = { "article" },
        headerContent = headerContent,
    ) { item ->
        FeedCard(
            data = rememberArticleFeedData(item, collectInteraction.overrides),
            onItemClick = onArticleClick,
            onUserClick = onUserClick,
            onFooterClick = onFooterClick,
            onToggleClick = collectInteraction.onToggleClick,
            onCoverClick = onCoverClick,
            modifier = itemModifier,
        )
    }
}
