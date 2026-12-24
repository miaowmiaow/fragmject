package com.miaowmiaow.feature.home.ui.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import com.miaowmiaow.core.domain.state.CollectState
import com.miaowmiaow.core.domain.repository.SystemRepository
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Tree
import com.miaowmiaow.core.ui.utils.RefreshableUiState
import com.miaowmiaow.core.ui.utils.collectAndRefresh
import com.miaowmiaow.core.ui.utils.retryRefresh
import com.miaowmiaow.feature.home.ui.common.PagerFlowCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class SystemViewModel @Inject constructor(
    private val repo: SystemRepository,
    val collectState: CollectState,
) : ViewModel() {

    /**
     * 体系树（与 NavViewModel 共享同一 Room 数据源，供 SystemScreen 定位 cid）。
     *
     * 必须走「observe + refresh」：体系页可从文章底部章节入口直接进入，此时 NavViewModel
     * 可能尚未创建（导航/体系 tab 未打开过），Room 缓存为空；只 observe 会一直停在空列表，
     * 页面因无子项渲染成空白。
     */
    private val _treeState =
        MutableStateFlow<RefreshableUiState<List<Tree>>>(RefreshableUiState.Loading)
    val treeState: StateFlow<RefreshableUiState<List<Tree>>> = _treeState.asStateFlow()

    /** 每个 cid 的独立分页流缓存；有界，避免切过的分类无限占用 cachedIn 缓存。 */
    private val pagerCache = PagerFlowCache<Article>(maxEntries = 8, scope = viewModelScope)

    init {
        viewModelScope.collectAndRefresh(
            observe = repo.observeSystemTree(),
            refresh = repo::refreshSystemTree,
            state = _treeState,
            isEmpty = { it.isEmpty() },
        )
    }

    /** 体系树加载失败重试。 */
    fun retryTree() {
        viewModelScope.retryRefresh(
            observe = repo.observeSystemTree(),
            refresh = repo::refreshSystemTree,
            state = _treeState,
        )
    }

    fun pagingFlow(cid: String): Flow<PagingData<Article>> =
        pagerCache.get(cid) { repo.getSystemPagingData(cid) }

    override fun onCleared() {
        pagerCache.clear()
    }
}