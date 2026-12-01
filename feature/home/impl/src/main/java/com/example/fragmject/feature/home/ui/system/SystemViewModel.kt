package com.example.fragmject.feature.home.ui.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import com.example.fragmject.core.domain.CollectState
import com.example.fragmject.core.domain.repository.SystemRepository
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.Tree
import com.example.fragmject.feature.home.ui.common.PagerFlowCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SystemViewModel @Inject constructor(
    private val repo: SystemRepository,
    val collectState: CollectState,
) : ViewModel() {

    /** 体系树（与 MainViewModel 共享同一 Room 数据源，供 SystemScreen 定位 cid）。 */
    private val _treeResult = MutableStateFlow<List<Tree>>(emptyList())
    val treeResult: StateFlow<List<Tree>> = _treeResult.asStateFlow()

    /** 每个 cid 的独立分页流缓存；有界，避免切过的分类无限占用 cachedIn 缓存。 */
    private val pagerCache = PagerFlowCache<Article>(maxEntries = 8, scope = viewModelScope)

    init {
        viewModelScope.launch {
            repo.observeSystemTree().collect { trees ->
                _treeResult.value = trees
            }
        }
    }

    fun pagingFlow(cid: String): Flow<PagingData<Article>> =
        pagerCache.get(cid) { repo.getSystemPagingData(cid) }

    override fun onCleared() {
        pagerCache.clear()
        super.onCleared()
    }
}