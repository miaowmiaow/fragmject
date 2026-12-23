package com.miaowmiaow.core.domain.repository

import androidx.paging.PagingData
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Coin
import com.miaowmiaow.core.model.MyCoin
import kotlinx.coroutines.flow.Flow

/**
 * 当前登录用户「我的」领域端口：积分、分享、收藏。
 *
 * 实现由 data 层适配器提供，内部消化 [com.miaowmiaow.core.data.contract.model.DataResponse]。
 */
interface MyRepository {
    /** 我的积分汇总。 */
    suspend fun getUserCoin(): Coin?

    /** 我的积分明细分页数据流（page 从 1 开始）。 */
    fun getMyCoinPagingData(): Flow<PagingData<MyCoin>>

    /** 我分享的文章分页数据流（page 从 0 开始）。 */
    fun getMySharePagingData(): Flow<PagingData<Article>>

    /** 新增一篇分享。 */
    suspend fun shareArticle(title: String, link: String): SimpleResult

    /** 收藏一篇文章（id 为文章 originId）。 */
    suspend fun collectArticle(id: String): SimpleResult

    /** 取消收藏一篇文章（id 为文章 originId）。 */
    suspend fun uncollectArticle(id: String): SimpleResult
}
