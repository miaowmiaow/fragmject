package com.example.fragmject.feature.collection.ui.mycollection

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.feature.collection.components.PagingArticleListPage
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.collection.impl.R

@Composable
fun MyCollectScreen(
    viewModel: MyCollectViewModel = hiltViewModel(),
) {
    val pagingItems = viewModel.pagingFlow.collectAsLazyPagingItems()
    PagingArticleListPage(
        title = stringResource(R.string.collection_my_collect_title),
        pagingItems = pagingItems,
        collectState = viewModel.collectState,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun MyCollectScreenPreview() {
    AppTheme { MyCollectScreen() }
}
