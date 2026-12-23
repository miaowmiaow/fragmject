package com.miaowmiaow.core.network.service

import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.ArticleData
import com.miaowmiaow.core.model.Banner
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import com.miaowmiaow.core.data.contract.model.DataResponse
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

internal interface ArticleService : ArticleRemoteDataSource {

    @GET("article/list/{page}/json")
    override suspend fun getArticleList(@Path("page") page: Int): DataResponse<ArticleData>

    @GET("article/list/{page}/json")
    override suspend fun getArticleListByCid(
        @Path("page") page: Int,
        @Query("cid") cid: String,
    ): DataResponse<ArticleData>

    @FormUrlEncoded
    @POST("article/query/{page}/json")
    override suspend fun searchArticles(
        @Field("k") key: String,
        @Path("page") page: Int,
    ): DataResponse<ArticleData>

    @GET("lg/collect/list/{page}/json")
    override suspend fun getCollectList(@Path("page") page: Int): DataResponse<ArticleData>

    @GET("banner/json")
    override suspend fun fetchBannerList(): DataResponse<List<Banner>>

    @GET("article/top/json")
    override suspend fun fetchArticleTop(): DataResponse<List<Article>>
}
