package com.miaowmiaow.feature.home.ui.home

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.miaowmiaow.core.domain.repository.HomeRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.domain.state.CollectState
import com.miaowmiaow.core.domain.usecase.HomeHeaderAggregateUseCase
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Banner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    repo: HomeRepository,
    private val headerAggregate: HomeHeaderAggregateUseCase,
    val collectState: CollectState,
) : ViewModel() {

    /** 文章分页数据流（纯网络 PagingSource）。 */
    val pagingFlow = repo.getHomePagingData()
        .cachedIn(viewModelScope)

    private val _banners = MutableStateFlow<List<Banner>>(emptyList())
    val banners: StateFlow<List<Banner>> = _banners.asStateFlow()

    private val _topArticles = MutableStateFlow<List<Article>>(emptyList())
    val topArticles: StateFlow<List<Article>> = _topArticles.asStateFlow()

    private val _headerError = MutableStateFlow<HeaderError?>(null)
    val headerError: StateFlow<HeaderError?> = _headerError.asStateFlow()

    private var headerRound = 0L
    private var headerJob: Job? = null

    init {
        loadHeader()
    }

    /** 拉取首页头部（banner + 置顶文章），只提交最近一轮的结果。 */
    @MainThread
    fun loadHeader() {
        val round = ++headerRound
        val previous = headerJob
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val result = try {
                headerAggregate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DomainResult.Failure(DomainResult.ERROR_UNKNOWN, e.message ?: "请求失败")
            }
            ensureActive()
            if (round != headerRound) return@launch

            when (result) {
                is DomainResult.Success -> {
                    _banners.value = result.data.banners
                    _topArticles.value = result.data.topArticles
                    _headerError.value = null
                }
                is DomainResult.Failure -> {
                    // 头部拉取失败时保留旧值，并暴露错误态供 UI 提示/重试
                    _headerError.value = HeaderError(result.message)
                }
            }
        }
        // 先登记新任务，避免立即执行或旧任务取消回调中的刷新覆盖最新句柄。
        headerJob = job
        previous?.cancel()
        job.start()
    }

}

/** 首页头部加载错误态。 */
data class HeaderError(
    val message: String,
)