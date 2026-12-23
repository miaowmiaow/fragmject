package com.miaowmiaow.core.data.repository.home

import androidx.paging.PagingData
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.repository.paging.projectPagingSource
import com.miaowmiaow.core.data.contract.home.ProjectTreeLocalDataSource
import com.miaowmiaow.core.data.repository.util.fetchAsDomainResult
import com.miaowmiaow.core.domain.repository.ProjectRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.ProjectTree
import com.miaowmiaow.core.data.contract.home.ProjectRemoteDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ProjectRepository] 领域端口的 data 层适配器。
 *
 * 项目树（Tab 栏）保留 Room 缓存；文章列表走纯网络分页。
 */
@Singleton
class ProjectRepositoryImpl @Inject constructor(
    private val projectTreeLocal: ProjectTreeLocalDataSource,
    private val remote: ProjectRemoteDataSource,
) : ProjectRepository {

    override fun observeProjectTree(): Flow<List<ProjectTree>> = projectTreeLocal.observeProjectTree()

    override suspend fun refreshProjectTree(): DomainResult<Unit> {
        return fetchAsDomainResult(
            call = { remote.fetchProjectTree() },
        ) { resp ->
            resp.data?.let { data ->
                projectTreeLocal.saveProjectTree(data)
            } ?: Unit
        }
    }

    override fun getProjectPagingData(cid: String): Flow<PagingData<Article>> =
        pagingFlow { projectPagingSource(cid, remote) }
}
