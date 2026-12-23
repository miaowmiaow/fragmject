package com.miaowmiaow.core.data.repository.home

import androidx.paging.PagingData
import com.miaowmiaow.core.data.contract.home.SystemTreeLocalDataSource
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import com.miaowmiaow.core.data.contract.home.CommonRemoteDataSource
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.repository.paging.systemPagingSource
import com.miaowmiaow.core.data.repository.util.fetchAsDomainResult
import com.miaowmiaow.core.domain.repository.SystemRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Tree
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SystemRepository] 领域端口的 data 层适配器。
 *
 * 体系树走 Room 唯一数据源（离线优先），体系文章纯网络分页。
 */
@Singleton
class SystemRepositoryImpl @Inject constructor(
    private val remote: ArticleRemoteDataSource,
    private val systemTreeLocal: SystemTreeLocalDataSource,
    private val commonRepo: CommonRemoteDataSource,
) : SystemRepository {

    override fun observeSystemTree(): Flow<List<Tree>> = systemTreeLocal.observeSystemTree()

    override suspend fun refreshSystemTree(): DomainResult<Unit> {
        return fetchAsDomainResult(
            call = { commonRepo.fetchSystemTree() },
        ) { resp ->
            resp.data?.let { data ->
                systemTreeLocal.saveSystemTree(data)
            } ?: Unit
        }
    }

    override fun getSystemPagingData(cid: String): Flow<PagingData<Article>> =
        pagingFlow { systemPagingSource(cid, remote) }
}
