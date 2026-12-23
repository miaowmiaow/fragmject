package com.miaowmiaow.core.data.repository

import com.miaowmiaow.core.data.contract.home.HotKeyLocalDataSource
import com.miaowmiaow.core.data.contract.home.ProjectTreeLocalDataSource
import com.miaowmiaow.core.data.contract.home.SystemTreeLocalDataSource
import com.miaowmiaow.core.data.contract.model.ApiCode
import com.miaowmiaow.core.data.contract.model.DataResponse
import com.miaowmiaow.core.data.contract.model.HttpResponse
import com.miaowmiaow.core.data.contract.article.ArticleRemoteDataSource
import com.miaowmiaow.core.data.contract.home.CommonRemoteDataSource
import com.miaowmiaow.core.data.contract.user.MyRemoteDataSource
import com.miaowmiaow.core.data.contract.home.ProjectRemoteDataSource
import com.miaowmiaow.core.data.contract.user.UserRemoteDataSource
import com.miaowmiaow.core.data.repository.paging.DEFAULT_PAGING_CONFIG
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.ArticleData
import com.miaowmiaow.core.model.Banner
import com.miaowmiaow.core.model.Coin
import com.miaowmiaow.core.model.CoinRankData
import com.miaowmiaow.core.model.HotKey
import com.miaowmiaow.core.model.MyCoinData
import com.miaowmiaow.core.model.NavTab
import com.miaowmiaow.core.model.ProjectTree
import com.miaowmiaow.core.model.ShareArticle
import com.miaowmiaow.core.model.Tree
import com.miaowmiaow.core.model.User
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.miaowmiaow.core.data.repository.home.ProjectRepositoryImpl
import com.miaowmiaow.core.data.repository.home.SearchRepositoryImpl
import com.miaowmiaow.core.data.repository.home.SystemRepositoryImpl
import com.miaowmiaow.core.data.repository.user.CoinRankRepositoryImpl
import com.miaowmiaow.core.data.repository.user.MyCollectRepositoryImpl
import com.miaowmiaow.core.data.repository.user.MyRepositoryImpl
import com.miaowmiaow.core.data.repository.user.UserCenterRepositoryImpl

class RepositoryAdaptersEdgeTest {

    @Test
    fun `paging adapters build flows and observables`() = runBlocking {
        val hotKeys = FakeHotKeyLocal()
        val projectTrees = FakeProjectTreeLocal()
        val systemTrees = FakeSystemTreeLocal()
        val articleRemote = FakeArticleRemote()
        val commonRemote = FakeCommonRemote()

        assertTrue(MyRepositoryImpl(FakeMyRemote()).getMyCoinPagingData() != null)
        assertTrue(MyRepositoryImpl(FakeMyRemote()).getMySharePagingData() != null)
        assertTrue(MyCollectRepositoryImpl(articleRemote).getMyCollectPagingData() != null)
        assertTrue(CoinRankRepositoryImpl(commonRemote).getCoinRankPagingData() != null)
        assertTrue(UserCenterRepositoryImpl(FakeUserRemote()).getUserSharePagingData("u") != null)

        val search = SearchRepositoryImpl(hotKeys, articleRemote, commonRemote)
        assertTrue(search.getSearchPagingData("k") != null)
        assertEquals(listOf("hot"), search.observeHotKey().first().map { it.id })

        val project = ProjectRepositoryImpl(projectTrees, FakeProjectRemote())
        assertTrue(project.getProjectPagingData("1") != null)
        assertEquals(listOf("tree"), project.observeProjectTree().first().map { it.id })

        val system = SystemRepositoryImpl(articleRemote, systemTrees, commonRemote)
        assertTrue(system.getSystemPagingData("1") != null)
        assertEquals(listOf("sys"), system.observeSystemTree().first().map { it.id })
    }

    @Test
    fun `search refresh saves data and propagates failures`() = runBlocking {
        val local = FakeHotKeyLocal()
        val common = FakeCommonRemote()
        val repo = SearchRepositoryImpl(local, FakeArticleRemote(), common)
        val items = listOf(HotKey(id = "1", name = "a"))

        common.hotKey = DataResponse(items, ApiCode.SUCCESS)
        assertTrue(repo.refreshHotKey() is DomainResult.Success)
        assertEquals(items, local.saved)

        common.hotKey = DataResponse(null, ApiCode.SUCCESS)
        assertTrue(repo.refreshHotKey() is DomainResult.Success)
        assertEquals(items, local.saved)

        common.hotKey = DataResponse(items, ApiCode.LOGIN_REQUIRED, "请登录")
        assertTrue(repo.refreshHotKey() is DomainResult.Failure)
    }

    @Test
    fun `project refresh saves data and handles missing payload`() = runBlocking {
        val local = FakeProjectTreeLocal()
        val remote = FakeProjectRemote()
        val repo = ProjectRepositoryImpl(local, remote)
        val trees = listOf(ProjectTree(id = "1", name = "n"))

        remote.projectTree = DataResponse(trees, ApiCode.SUCCESS)
        assertTrue(repo.refreshProjectTree() is DomainResult.Success)
        assertEquals(trees, local.saved)

        remote.projectTree = DataResponse(null, ApiCode.SUCCESS)
        assertTrue(repo.refreshProjectTree() is DomainResult.Success)
        assertEquals(trees, local.saved)
    }

    @Test
    fun `system refresh saves data and handles missing payload`() = runBlocking {
        val local = FakeSystemTreeLocal()
        val common = FakeCommonRemote()
        val repo = SystemRepositoryImpl(FakeArticleRemote(), local, common)
        val trees = mutableListOf(Tree(id = "s1", name = "n"))

        common.systemTree = DataResponse(trees, ApiCode.SUCCESS)
        assertTrue(repo.refreshSystemTree() is DomainResult.Success)
        assertEquals(trees, local.saved)

        common.systemTree = DataResponse(null, ApiCode.SUCCESS)
        assertTrue(repo.refreshSystemTree() is DomainResult.Success)
        assertEquals(trees, local.saved)
    }

    @Test
    fun `user center coin ignores failed responses`() = runBlocking {
        val remote = FakeUserRemote()
        val repo = UserCenterRepositoryImpl(remote)

        remote.share = DataResponse(ShareArticle(coinInfo = Coin(userId = "7")), ApiCode.SUCCESS)
        assertEquals("7", repo.getUserCoin("u")?.userId)

        remote.share = DataResponse(ShareArticle(coinInfo = Coin(userId = "ghost")), ApiCode.CLIENT_FAILURE)
        assertNull(repo.getUserCoin("u"))
    }

    @Test
    fun `default paging config stays bounded`() {
        assertEquals(20, DEFAULT_PAGING_CONFIG.pageSize)
        assertEquals(20, DEFAULT_PAGING_CONFIG.initialLoadSize)
        assertFalse(DEFAULT_PAGING_CONFIG.enablePlaceholders)
        assertEquals(200, DEFAULT_PAGING_CONFIG.maxSize)
    }

    private class FakeMyRemote : MyRemoteDataSource {
        override suspend fun getUserCoin(): DataResponse<Coin> = DataResponse()
        override suspend fun getMyCoinList(page: Int): DataResponse<MyCoinData> = DataResponse()
        override suspend fun getMyShareList(page: Int): DataResponse<ShareArticle> = DataResponse()
        override suspend fun shareArticle(title: String, link: String): HttpResponse = HttpResponse()
        override suspend fun collectArticle(id: String): HttpResponse = HttpResponse()
        override suspend fun uncollectArticle(id: String): HttpResponse = HttpResponse()
    }

    private class FakeArticleRemote : ArticleRemoteDataSource {
        override suspend fun getArticleList(page: Int): DataResponse<ArticleData> = DataResponse()
        override suspend fun getArticleListByCid(page: Int, cid: String): DataResponse<ArticleData> = DataResponse()
        override suspend fun searchArticles(key: String, page: Int): DataResponse<ArticleData> = DataResponse()
        override suspend fun getCollectList(page: Int): DataResponse<ArticleData> = DataResponse()
        override suspend fun fetchBannerList(): DataResponse<List<Banner>> = DataResponse()
        override suspend fun fetchArticleTop(): DataResponse<List<Article>> = DataResponse()
    }

    private class FakeCommonRemote : CommonRemoteDataSource {
        var hotKey: DataResponse<List<HotKey>> = DataResponse()
        var systemTree: DataResponse<MutableList<Tree>> = DataResponse()
        override suspend fun getCoinRank(page: Int): DataResponse<CoinRankData> = DataResponse()
        override suspend fun fetchNavigation(): DataResponse<MutableList<NavTab>> = DataResponse()
        override suspend fun fetchSystemTree(): DataResponse<MutableList<Tree>> = systemTree
        override suspend fun fetchHotKey(): DataResponse<List<HotKey>> = hotKey
    }

    private class FakeProjectRemote : ProjectRemoteDataSource {
        var projectTree: DataResponse<List<ProjectTree>> = DataResponse()
        override suspend fun getProjectList(page: Int, cid: String): DataResponse<ArticleData> = DataResponse()
        override suspend fun fetchProjectTree(): DataResponse<List<ProjectTree>> = projectTree
    }

    private class FakeUserRemote : UserRemoteDataSource {
        var share: DataResponse<ShareArticle> = DataResponse()
        override suspend fun login(username: String, password: String): DataResponse<User> = DataResponse()
        override suspend fun register(
            username: String,
            password: String,
            repassword: String,
        ): DataResponse<User> = DataResponse()
        override suspend fun logout(): HttpResponse = HttpResponse()
        override suspend fun getUserShareArticles(userId: String, page: Int): DataResponse<ShareArticle> = share
    }

    private class FakeHotKeyLocal : HotKeyLocalDataSource {
        var saved: List<HotKey>? = null
        private val state = MutableStateFlow(listOf(HotKey(id = "hot")))
        override fun observeHotKey(): Flow<List<HotKey>> = state
        override suspend fun saveHotKey(items: List<HotKey>) {
            saved = items
            state.value = items
        }
    }

    private class FakeProjectTreeLocal : ProjectTreeLocalDataSource {
        var saved: List<ProjectTree>? = null
        private val state = MutableStateFlow(listOf(ProjectTree(id = "tree")))
        override fun observeProjectTree(): Flow<List<ProjectTree>> = state
        override suspend fun saveProjectTree(items: List<ProjectTree>) {
            saved = items
            state.value = items
        }
    }

    private class FakeSystemTreeLocal : SystemTreeLocalDataSource {
        var saved: List<Tree>? = null
        private val state = MutableStateFlow(listOf(Tree(id = "sys")))
        override fun observeSystemTree(): Flow<List<Tree>> = state
        override suspend fun saveSystemTree(items: List<Tree>) {
            saved = items
            state.value = items
        }
    }
}
