package com.miaowmiaow.core.data.repository.user

import androidx.paging.PagingData
import com.miaowmiaow.core.data.repository.paging.pagingFlow
import com.miaowmiaow.core.data.repository.paging.userSharePagingSource
import com.miaowmiaow.core.data.repository.util.fetchAsDomainResult
import com.miaowmiaow.core.domain.repository.UserCenterRepository
import com.miaowmiaow.core.domain.result.getOrNull
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Coin
import com.miaowmiaow.core.data.contract.user.UserRemoteDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [UserCenterRepository] 领域端口的 data 层适配器。
 */
@Singleton
class UserCenterRepositoryImpl @Inject constructor(
    private val userRemoteDataSource: UserRemoteDataSource,
) : UserCenterRepository {

    // 约定：积分读取失败降级为「无数据」；取消信号原样传播（旧 runCatching 会把取消吞成 null）
    override suspend fun getUserCoin(userId: String): Coin? =
        fetchAsDomainResult(call = { userRemoteDataSource.getUserShareArticles(userId, 1) }) {
            it.data?.coinInfo
        }.getOrNull()

    override fun getUserSharePagingData(userId: String): Flow<PagingData<Article>> =
        pagingFlow { userSharePagingSource(userId, userRemoteDataSource) }
}
