package com.miaowmiaow.feature.home.ui.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.miaowmiaow.core.model.Tree
import com.miaowmiaow.core.navigation.contract.LocalNavigators
import com.miaowmiaow.core.navigation.contract.articleListCallbacks
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.components.ArticlePagingList
import com.miaowmiaow.core.ui.components.ContentStateBox
import com.miaowmiaow.core.ui.components.EmptyContent
import com.miaowmiaow.core.ui.components.PagingContentBox
import com.miaowmiaow.core.ui.components.TitleScaffold
import com.miaowmiaow.core.ui.components.refreshablePhaseOf
import com.miaowmiaow.core.ui.components.rememberCollectInteraction
import com.miaowmiaow.core.ui.utils.dataOrEmpty

@Composable
fun SystemScreen(
    cid: String,
    systemViewModel: SystemViewModel = hiltViewModel(),
) {
    val navigators = LocalNavigators.current
    val callbacks = remember(navigators) { navigators.articleListCallbacks() }
    val onNavigateUp = LocalOnNavigateUp.current
    val treeState by systemViewModel.treeState.collectAsStateWithLifecycle()
    val treeResult = treeState.dataOrEmpty()
    val collectInteraction = rememberCollectInteraction(systemViewModel.collectState)
    // getTree 会遍历整个 treeResult 查找 cid；用 remember(cid, treeResult) 缓存，
    // 避免 SystemScreen 因分页加载/翻页等高频重组时重复执行 O(n*m) 遍历。
    val treeData = remember(cid, treeResult) { treeResult.getTree(cid) }
    // pageCount 用 lambda 读取，确保 treeData 异步加载完成后 PagerState 能感知到新的 size；
    // 由于 rememberPagerState 的 initialPage 仅在首次创建时生效，treeData 加载完后
    // 需要通过下面的 LaunchedEffect 主动 scrollToPage 才能正确高亮 / 翻到目标 index。
    val pagerState = rememberPagerState(initialPage = treeData.first) { treeData.third.size }
    LaunchedEffect(treeData.first, treeData.third.size) {
        val targetPage = treeData.first
        if (treeData.third.isNotEmpty() && pagerState.currentPage != targetPage) {
            pagerState.scrollToPage(targetPage)
        }
    }
    TitleScaffold(title = treeData.second, onNavigateUp = onNavigateUp) { innerPadding ->
        // 体系树来自 Room 异步加载，加载中/失败/确实无数据都必须有明确状态，
        // 否则 HorizontalPager 在 0 页时只会渲染空白页（首次进入且缓存为空时必现）。
        ContentStateBox(
            phase = refreshablePhaseOf(treeState) { it.isEmpty() },
            modifier = Modifier.padding(innerPadding),
            onRetry = systemViewModel::retryTree,
        ) {
            if (treeData.third.isEmpty()) {
                // 树已加载但未命中 cid（如旧文章的章节 id 已下线），避免继续渲染空白 Pager。
                EmptyContent(modifier = Modifier.padding(innerPadding))
            } else {
                Column(modifier = Modifier.padding(innerPadding)) {
                    HorizontalPager(state = pagerState, beyondViewportPageCount = 1) { page ->
                        val pageCid = treeData.third[page].id
                        val listState = rememberLazyListState()
                        val pagingItems = remember(pageCid) {
                            systemViewModel.pagingFlow(pageCid)
                        }.collectAsLazyPagingItems()
                        PagingContentBox(
                            pagingItems = pagingItems,
                            modifier = Modifier.fillMaxSize(),
                            minShowMillis = NAV_TRANSITION_DURATION_MS,
                        ) {
                            ArticlePagingList(
                                pagingItems = pagingItems,
                                collectInteraction = collectInteraction,
                                onArticleClick = callbacks.onArticleClick,
                                onUserClick = callbacks.onUserClick,
                                onFooterClick = callbacks.onFooterClick,
                                onCoverClick = callbacks.onCoverClick,
                                modifier = Modifier.fillMaxSize(),
                                listState = listState,
                                contentPadding = PaddingValues(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            )
                        }
                    }
                }
            }
        }
    }

}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun SystemScreenPreview() {
    AppTheme { SystemScreen("") }
}

/**
 * 在体系树中按 cid 定位：返回 (目标子项下标, 目标子项名, 兄弟子项列表)。
 * 未命中时返回默认 (0, "体系", 空列表)。
 */
private fun List<Tree>.getTree(cid: String): Triple<Int, String, List<Tree>> {
    forEach { tree ->
        val children = tree.children ?: return@forEach
        children.forEachIndexed { index, data ->
            if (data.id == cid) return Triple(index, data.name, children)
        }
    }
    return Triple(0, "体系", emptyList())
}