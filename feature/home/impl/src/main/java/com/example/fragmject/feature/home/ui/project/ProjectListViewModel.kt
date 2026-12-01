package com.example.fragmject.feature.home.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import com.example.fragmject.core.domain.CollectState
import com.example.fragmject.core.domain.repository.ProjectRepository
import com.example.fragmject.core.model.Article
import com.example.fragmject.feature.home.ui.common.PagerFlowCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

@HiltViewModel
class ProjectListViewModel @Inject constructor(
    private val repo: ProjectRepository,
    val collectState: CollectState,
) : ViewModel() {

    /** 每个 cid 的独立分页流缓存；有界，避免切过的分类无限占用 cachedIn 缓存。 */
    private val pagerCache = PagerFlowCache<Article>(maxEntries = 8, scope = viewModelScope)

    fun pagingFlow(cid: String): Flow<PagingData<Article>> =
        pagerCache.get(cid) { repo.getProjectPagingData(cid) }

    override fun onCleared() {
        pagerCache.clear()
        super.onCleared()
    }
}