package com.miaowmiaow.core.data.repository.paging

import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import com.miaowmiaow.core.data.contract.home.CommonRemoteDataSource
import com.miaowmiaow.core.data.contract.user.MyRemoteDataSource
import com.miaowmiaow.core.data.contract.home.ProjectRemoteDataSource
import com.miaowmiaow.core.data.contract.user.UserRemoteDataSource
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Coin
import com.miaowmiaow.core.model.MyCoin

/**
 * 纯网络分页源装配：每个接口对应一次 [pagingSource] 工厂调用。
 *
 * 起始页差异、`datas` / `shareArticles` 字段解包与末页语义集中于此；
 * Home 因第 0 页预取特例仍保留 [HomePagingSource]。
 */
internal fun coinRankPagingSource(remote: CommonRemoteDataSource): BasePagingSource<Coin> =
    pagingSource(startPage = 1) { page ->
        val data = remote.getCoinRank(page).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun myCoinPagingSource(remote: MyRemoteDataSource): BasePagingSource<MyCoin> =
    pagingSource(startPage = 1) { page ->
        val data = remote.getMyCoinList(page).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun myCollectPagingSource(remote: ArticleRemoteDataSource): BasePagingSource<Article> =
    pagingSource(startPage = 0) { page ->
        val data = remote.getCollectList(page).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun mySharePagingSource(remote: MyRemoteDataSource): BasePagingSource<Article> =
    pagingSource(startPage = 0) { page ->
        val data = remote.getMyShareList(page).requirePagingData()
            .shareArticles.requirePagingField("data.shareArticles")
        pageData(data.datas, data.over, fieldName = "data.shareArticles.datas")
    }

internal fun projectPagingSource(
    cid: String,
    remote: ProjectRemoteDataSource,
): BasePagingSource<Article> =
    pagingSource(startPage = 1) { page ->
        val data = remote.getProjectList(page, cid).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun searchPagingSource(
    key: String,
    remote: ArticleRemoteDataSource,
): BasePagingSource<Article> =
    pagingSource(startPage = 0) { page ->
        val data = remote.searchArticles(key, page).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun systemPagingSource(
    cid: String,
    remote: ArticleRemoteDataSource,
): BasePagingSource<Article> =
    pagingSource(startPage = 0) { page ->
        val data = remote.getArticleListByCid(page, cid).requirePagingData()
        pageData(data.datas, data.over)
    }

internal fun userSharePagingSource(
    userId: String,
    remote: UserRemoteDataSource,
): BasePagingSource<Article> =
    pagingSource(startPage = 1) { page ->
        val data = remote.getUserShareArticles(userId, page).requirePagingData()
            .shareArticles.requirePagingField("data.shareArticles")
        pageData(data.datas, data.over, fieldName = "data.shareArticles.datas")
    }
