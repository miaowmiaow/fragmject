package com.example.fragmject.feature.search.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexBoxConfig
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.History
import com.example.fragmject.core.model.HotKey
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.ArticlePagingList
import com.example.fragmject.core.ui.components.ClearTextField
import com.example.fragmject.core.ui.components.CollectInteraction
import com.example.fragmject.core.ui.components.ContentPhase
import com.example.fragmject.core.ui.components.ContentStateBox
import com.example.fragmject.core.ui.components.SkeletonRows
import com.example.fragmject.core.ui.components.contentPhase
import com.example.fragmject.core.ui.components.rememberCollectInteraction
import com.example.fragmject.feature.search.impl.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.res.stringResource

/** 顶部搜索框的交互回调。 */
@Stable
private class SearchBarActions(
    val onSubmit: (String) -> Unit,
    val onExit: () -> Unit,
    val onClear: () -> Unit,
    val onCancel: () -> Unit,
)

/** 热搜/历史搜索区的交互回调。 */
@Stable
private class SearchSuggestionActions(
    val onKeywordClick: (String) -> Unit,
    val onHistoryClick: (String) -> Unit,
    val onHistoryDelete: (History) -> Unit,
    val onRetry: () -> Unit,
)

@Composable
fun SearchScreen(
    key: String,
    searchViewModel: SearchViewModel = hiltViewModel(),
) {
    val onNavigateUp = LocalOnNavigateUp.current
    val isShowingSearchResults by searchViewModel.isShowingSearchResults.collectAsStateWithLifecycle()
    val isHotKeyLoading by searchViewModel.isHotKeyLoading.collectAsStateWithLifecycle()
    val hotKeyResult by searchViewModel.hotKeyResult.collectAsStateWithLifecycle()
    val searchHistoryResult by searchViewModel.searchHistoryResult.collectAsStateWithLifecycle()
    val hotKeyError by searchViewModel.hotKeyError.collectAsStateWithLifecycle()
    val hotKeyPhase = hotKeyPhase(isHotKeyLoading, hotKeyError, hotKeyResult)
    val pagingItems = searchViewModel.pagingFlow.collectAsLazyPagingItems()
    val collectInteraction = rememberCollectInteraction(searchViewModel.collectState)
    // 搜索词由 TextFieldState 持有（rememberTextFieldState 内部可存取，旋转 / 进程重建后恢复）。
    // 不在组合期读取 searchState.text：每敲一个字都会让整个 SearchScreen 重组。
    // BackHandler 只需要「有/无内容」这一位派生状态，内容变化交给 snapshotFlow。
    val searchState = rememberTextFieldState(initialText = key)
    val hasSearchText by remember { derivedStateOf { searchState.text.isNotBlank() } }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    BackHandler(hasSearchText) {
        searchState.clearText()
        searchViewModel.exitSearchResults()
    }
    SearchTextEffects(
        key = key,
        searchState = searchState,
        onInitialKey = { initialKey ->
            searchState.setTextAndPlaceCursorAtEnd(initialKey)
            searchViewModel.submitSearch(initialKey)
        },
        focusRequester = focusRequester,
        keyboardController = keyboardController,
    )
    val barActions = SearchBarActions(
        onSubmit = searchViewModel::submitSearch,
        onExit = searchViewModel::exitSearchResults,
        onClear = {
            searchState.clearText()
            searchViewModel.exitSearchResults()
        },
        onCancel = onNavigateUp,
    )
    val suggestionActions = SearchSuggestionActions(
        onKeywordClick = { name ->
            focusManager.clearFocus()
            searchState.setTextAndPlaceCursorAtEnd(name)
            searchViewModel.submitSearch(name)
        },
        onHistoryClick = { value ->
            focusManager.clearFocus()
            searchState.setTextAndPlaceCursorAtEnd(value)
            searchViewModel.submitSearch(value)
        },
        onHistoryDelete = searchViewModel::deleteHistory,
        onRetry = searchViewModel::retryHotKey,
    )
    Scaffold(
        topBar = {
            SearchTopBar(
                state = searchState,
                placeholder = key.ifBlank { "多个关键词请用空格隔开" },
                focusRequester = focusRequester,
                actions = barActions,
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (!isShowingSearchResults) {
                SearchSuggestionPanel(
                    phase = hotKeyPhase,
                    hotKeys = hotKeyResult,
                    history = searchHistoryResult,
                    actions = suggestionActions,
                )
            } else {
                SearchResults(pagingItems = pagingItems, collectInteraction = collectInteraction)
            }
        }
    }
}

/** 顶部搜索框：输入、清除、键盘搜索与取消返回。 */
@Composable
private fun SearchTopBar(
    state: TextFieldState,
    placeholder: String,
    focusRequester: FocusRequester,
    actions: SearchBarActions,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primaryContainer)
            .statusBarsPadding()
            .fillMaxWidth()
            .height(45.dp)
            .padding(15.dp, 8.dp, 0.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClearTextField(
            state = state,
            onClear = actions.onClear,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clipToBounds()
                .background(AppColors.alphaGray)
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(focusRequester),
            textStyle = TextStyle.Default.copy(
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 13.sp,
                background = Color.Transparent,
            ),
            placeholder = {
                Text(
                    text = placeholder,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 13.sp,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.padding(10.dp, 5.dp, 10.dp, 5.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            },
            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
            onKeyboardAction = KeyboardActionHandler {
                val text = state.text.toString()
                if (text.isNotBlank()) {
                    actions.onSubmit(text)
                } else {
                    actions.onExit()
                }
                focusManager.clearFocus()
                keyboardController?.hide()
            },
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            )
        )
        Text(
            text = stringResource(R.string.search_cancel),
            modifier = Modifier
                .clickable { actions.onCancel() }
                .padding(horizontal = 15.dp),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/** 未出搜索结果时的热搜 + 历史搜索。 */
@Composable
private fun SearchSuggestionPanel(
    phase: ContentPhase,
    hotKeys: List<HotKey>,
    history: List<History>,
    actions: SearchSuggestionActions,
) {
    ContentStateBox(
        phase = phase,
        loadingContent = { SkeletonRows(it) },
        emptyContent = { },
        onRetry = actions.onRetry,
    ) {
        HotKeySection(hotKeys = hotKeys, onClick = actions.onKeywordClick)
    }
    if (history.isNotEmpty()) {
        SearchHistorySection(
            history = history,
            onClick = actions.onHistoryClick,
            onDelete = actions.onHistoryDelete,
        )
    }
}

/** 换行的横向流式布局配置：左 / 上对齐、无间距，等价于原 FlowRow 的默认行为。提为常量避免每次重组新建。 */
private val WrapRowConfig = FlexBoxConfig { wrap(FlexWrap.Wrap) }

/** 热搜词区域。 */
@Composable
private fun HotKeySection(
    hotKeys: List<HotKey>,
    onClick: (String) -> Unit,
) {
    Text(
        text = stringResource(R.string.search_hot),
        modifier = Modifier.padding(15.dp),
        fontSize = 16.sp,
    )
    FlexBox(modifier = Modifier.fillMaxWidth(), config = WrapRowConfig) {
        hotKeys.forEach { hotKey ->
            Box(modifier = Modifier.padding(15.dp, 0.dp, 15.dp, 0.dp)) {
                Button(
                    onClick = { onClick(hotKey.name) },
                    modifier = Modifier
                        .height(40.dp)
                        .padding(top = 5.dp, bottom = 5.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                    contentPadding = PaddingValues(10.dp, 0.dp, 10.dp, 0.dp)
                ) {
                    Text(
                        text = hotKey.name,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

/** 历史搜索列表，右侧图标删除单条。 */
@Composable
private fun SearchHistorySection(
    history: List<History>,
    onClick: (String) -> Unit,
    onDelete: (History) -> Unit,
) {
    Text(
        text = stringResource(R.string.search_history),
        modifier = Modifier.padding(15.dp),
        fontSize = 16.sp,
    )
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        itemsIndexed(
            history,
            key = { _, item -> item.id }
        ) { _, item ->
            Row(
                modifier = Modifier
                    .clickable { onClick(item.value) }
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .height(45.dp)
                    .padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.value,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp,
                )
                Icon(
                    painter = painterResource(R.mipmap.ic_delete),
                    contentDescription = null,
                    modifier = Modifier
                        .clickable { onDelete(item) }
                        .size(30.dp)
                        .padding(10.dp, 5.dp, 0.dp, 5.dp),
                )
            }
        }
    }
}

/** 搜索结果列表：内容态骨架 + 下拉刷新 + 分页卡片。 */
@Composable
private fun SearchResults(
    pagingItems: LazyPagingItems<Article>,
    collectInteraction: CollectInteraction,
) {
    val articleNavigator = LocalNavigators.current.article
    val userNavigator = LocalNavigators.current.user
    val homeNavigator = LocalNavigators.current.home
    val pictureNavigator = LocalNavigators.current.picture
    ContentStateBox(
        phase = pagingItems.contentPhase(),
        modifier = Modifier.fillMaxSize(),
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
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            itemModifier = Modifier.padding(start = 10.dp, end = 10.dp),
        )
    }
}

/** 搜索词与焦点联动：入参 key 自动发起搜索；清空后延时重新聚焦并拉起键盘。 */
@Composable
private fun SearchTextEffects(
    key: String,
    searchState: TextFieldState,
    onInitialKey: (String) -> Unit,
    focusRequester: FocusRequester,
    keyboardController: SoftwareKeyboardController?,
) {
    val currentOnInitialKey by rememberUpdatedState(onInitialKey)
    LaunchedEffect(key) {
        if (key.isNotBlank()) currentOnInitialKey(key)
    }
    // 用 snapshotFlow 在组合之外观察输入：文字变化只影响这个协程，
    // 不会把 SearchScreen 的整体组合标记为脏。
    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }
            .collectLatest { text ->
                if (text.isNotBlank()) return@collectLatest
                delay(350.milliseconds)
                if (searchState.text.isBlank()) {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
            }
    }
}

/** 热搜区内容态：错误 > 加载中 > 空 > 内容。 */
private fun hotKeyPhase(
    isLoading: Boolean,
    error: String,
    hotKeys: List<HotKey>,
): ContentPhase = when {
    error.isNotBlank() -> ContentPhase.Error
    isLoading -> ContentPhase.Loading
    hotKeys.isEmpty() -> ContentPhase.Empty
    else -> ContentPhase.Content
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun SearchScreenPreview() {
    AppTheme { SearchScreen(key = "") }
}
