package com.miaowmiaow.core.network.service

import com.miaowmiaow.core.model.ArticleData
import com.miaowmiaow.core.model.ProjectTree
import com.miaowmiaow.core.data.contract.home.ProjectRemoteDataSource
import com.miaowmiaow.core.data.contract.model.DataResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

internal interface ProjectService : ProjectRemoteDataSource {

    @GET("project/list/{page}/json")
    override suspend fun getProjectList(
        @Path("page") page: Int,
        @Query("cid") cid: String,
    ): DataResponse<ArticleData>

    @GET("project/tree/json")
    override suspend fun fetchProjectTree(): DataResponse<List<ProjectTree>>
}
