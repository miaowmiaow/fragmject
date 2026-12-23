package com.miaowmiaow.core.data.repository.home

import androidx.paging.PagingData
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.repository.paging.HomeFirstPagePrefetcher
import com.miaowmiaow.core.data.repository.paging.HomePagingSource
import com.miaowmiaow.core.data.repository.util.fetchAsDomainResult
import com.miaowmiaow.core.domain.repository.HomeRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Banner
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [HomeRepository] 领域端口的 data 层适配器。
 *
 * 纯网络：文章列表走 [HomePagingSource]，banner/top 头部直接网络拉取。
 * banner/top 通过 [fetchAsDomainResult] 显式返回 [DomainResult]，
 * 网络失败不再被静默吞掉，交由调用方决定降级策略。
 */
@Singleton
class HomeRepositoryImpl @Inject constructor(
    private val remote: ArticleRemoteDataSource,
    private val firstPagePrefetcher: HomeFirstPagePrefetcher,
) : HomeRepository {

    override fun getHomePagingData(): Flow<PagingData<Article>> =
        pagingFlow { HomePagingSource(remote, firstPagePrefetcher) }

    override fun warmUpFirstPage() {
        firstPagePrefetcher.warmUp()
    }

    override suspend fun fetchHomeBanners(): DomainResult<List<Banner>> =
        fetchAsDomainResult(call = { remote.fetchBannerList() }) { it.data.orEmpty() }

    override suspend fun fetchTopArticles(): DomainResult<List<Article>> =
        fetchAsDomainResult(call = { remote.fetchArticleTop() }) { it.data.orEmpty() }
}
