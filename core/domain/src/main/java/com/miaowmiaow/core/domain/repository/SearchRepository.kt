package com.miaowmiaow.core.domain.repository

import androidx.paging.PagingData
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.HotKey
import kotlinx.coroutines.flow.Flow

/**
 * 搜索聚合层领域端口：热搜词（Room 唯一数据源）+ 搜索结果。
 */
interface SearchRepository {
    fun observeHotKey(): Flow<List<HotKey>>
    suspend fun refreshHotKey(): DomainResult<Unit>
    fun getSearchPagingData(key: String): Flow<PagingData<Article>>
}
