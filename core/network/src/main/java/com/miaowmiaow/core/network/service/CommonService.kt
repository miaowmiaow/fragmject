package com.miaowmiaow.core.network.service

import com.miaowmiaow.core.model.CoinRankData
import com.miaowmiaow.core.model.HotKey
import com.miaowmiaow.core.model.NavTab
import com.miaowmiaow.core.model.Tree
import com.miaowmiaow.core.data.contract.home.CommonRemoteDataSource
import com.miaowmiaow.core.data.contract.model.DataResponse
import retrofit2.http.GET
import retrofit2.http.Path

internal interface CommonService : CommonRemoteDataSource {

    @GET("coin/rank/{page}/json")
    override suspend fun getCoinRank(@Path("page") page: Int): DataResponse<CoinRankData>

    @GET("navi/json")
    override suspend fun fetchNavigation(): DataResponse<MutableList<NavTab>>

    @GET("tree/json")
    override suspend fun fetchSystemTree(): DataResponse<MutableList<Tree>>

    @GET("hotkey/json")
    override suspend fun fetchHotKey(): DataResponse<List<HotKey>>
}
