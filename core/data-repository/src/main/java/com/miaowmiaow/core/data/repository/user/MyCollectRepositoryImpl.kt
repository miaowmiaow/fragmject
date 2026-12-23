package com.miaowmiaow.core.data.repository.user

import androidx.paging.PagingData
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.repository.paging.myCollectPagingSource
import com.miaowmiaow.core.domain.repository.MyCollectRepository
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MyCollectRepository] 领域端口的 data 层适配器。
 *
 * 纯网络分页，与我的分享页一致：直接透传 [ArticleRemoteDataSource.getCollectList]。
 */
@Singleton
class MyCollectRepositoryImpl @Inject constructor(
    private val remote: ArticleRemoteDataSource,
) : MyCollectRepository {

    override fun getMyCollectPagingData(): Flow<PagingData<Article>> =
        pagingFlow { myCollectPagingSource(remote) }
}
