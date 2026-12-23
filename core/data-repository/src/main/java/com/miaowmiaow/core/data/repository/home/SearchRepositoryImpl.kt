package com.miaowmiaow.core.data.repository.home

import androidx.paging.PagingData
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.contract.home.HotKeyLocalDataSource
import com.miaowmiaow.core.data.repository.paging.searchPagingSource
import com.miaowmiaow.core.data.repository.util.fetchAsDomainResult
import com.miaowmiaow.core.domain.repository.SearchRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.HotKey
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import com.miaowmiaow.core.data.contract.home.CommonRemoteDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SearchRepository] 领域端口的 data 层适配器。
 *
 * 热搜词走离线优先（Room 缓存 + 网络刷新），搜索列表直接走远程数据源。
 */
@Singleton
class SearchRepositoryImpl @Inject constructor(
    private val hotKeyLocal: HotKeyLocalDataSource,
    private val articleDataSource: ArticleRemoteDataSource,
    private val commonDataSource: CommonRemoteDataSource,
) : SearchRepository {

    override fun observeHotKey(): Flow<List<HotKey>> = hotKeyLocal.observeHotKey()

    override suspend fun refreshHotKey(): DomainResult<Unit> {
        return fetchAsDomainResult(
            call = { commonDataSource.fetchHotKey() },
        ) { resp ->
            resp.data?.let { data ->
                hotKeyLocal.saveHotKey(data)
            } ?: Unit
        }
    }

    override fun getSearchPagingData(key: String): Flow<PagingData<Article>> =
        pagingFlow { searchPagingSource(key, articleDataSource) }
}
