package com.example.fragmject.core.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.paging.compose.LazyPagingItems

/** 统一的「TitleBar + Scaffold」页面外壳，收拢各页重复的 topBar 包装。 */
@Composable
fun TitleScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = { TitleBar(title = title, onNavigateUp = onNavigateUp, actions = actions) },
        snackbarHost = snackbarHost,
        content = content,
    )
}

/** Paging 版首屏四态容器：从 [LazyPagingItems] 推导 phase 并接好重试。 */
@Composable
fun <T : Any> PagingContentBox(
    pagingItems: LazyPagingItems<T>,
    modifier: Modifier = Modifier,
    minShowMillis: Int = 0,
    content: @Composable () -> Unit,
) {
    ContentStateBox(
        phase = pagingItems.contentPhase(),
        modifier = modifier,
        minShowMillis = minShowMillis,
        onRetry = { pagingItems.retry() },
        content = content,
    )
}
