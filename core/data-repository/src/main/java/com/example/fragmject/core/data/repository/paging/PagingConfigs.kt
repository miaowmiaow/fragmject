package com.example.fragmject.core.data.repository.paging

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

/**
 * 项目统一分页配置：每页 20 条，禁用占位符。
 *
 * 所有纯网络分页器共享同一份配置，避免 [PagingConfig] 在各 Repository 重复。
 */
val DEFAULT_PAGING_CONFIG: PagingConfig = PagingConfig(
    pageSize = 20,
    // BasePagingSource 忽略 params.loadSize 恒返回 20 条；默认 initialLoadSize=3*pageSize
    // 会让 Paging 误以为首屏已有 60 条。显式对齐，避免首屏多打一次请求。
    initialLoadSize = 20,
    enablePlaceholders = false,
    // 限制内存中保留的条目数：默认 MAX_SIZE_UNBOUNDED 会让已加载的页全部常驻，
    // 配合各 ViewModel 的 cachedIn(viewModelScope) 无限下滑时内存单调增长。
    // 10 页（200 条）足够覆盖回看场景；下限受 pageSize + 2*prefetchDistance 约束。
    maxSize = 200,
)

/** 用统一分页配置与数据源工厂构造分页数据流，避免各 Repository 重复 [Pager] 装配。 */
fun <T : Any> pagingFlow(source: () -> PagingSource<Int, T>): Flow<PagingData<T>> =
    Pager(config = DEFAULT_PAGING_CONFIG, pagingSourceFactory = source).flow
