package com.miaowmiaow.feature.home.ui.home

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.miaowmiaow.core.domain.repository.HomeRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.domain.usecase.HomeHeaderAggregateUseCase
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Banner
import com.miaowmiaow.core.testing.FakeCollectState
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [HomeViewModel] 测试：首页头部（banner + 置顶）的聚合结果消费。
 *
 * 使用真实聚合用例及可控的仓储替身，验证结果和刷新轮次。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    @Test
    fun `header success - exposes banners and top articles`() = runTest {
        val repo = FakeHomeRepository(
            bannersResult = DomainResult.Success(listOf(Banner(id = "b1", title = "banner"))),
            topResult = DomainResult.Success(listOf(Article(id = "a1", title = "top"))),
        )

        val viewModel = createViewModel(repo)
        runCurrent()

        assertEquals("banner", viewModel.banners.value.single().title)
        assertEquals("top", viewModel.topArticles.value.single().title)
        assertNull(viewModel.headerError.value)
    }

    @Test
    fun `latest failure keeps previous data even if an older success returns afterward`() = runTest {
        val repo = FakeHomeRepository(
            bannersResult = DomainResult.Success(listOf(Banner(id = "b1"))),
            topResult = DomainResult.Success(listOf(Article(id = "a1"))),
        )
        val viewModel = createViewModel(repo)
        runCurrent()

        val old = CompletableDeferred<DomainResult<List<Banner>>>()
        var oldReturned = false
        repo.fetchBanners = { withContext(NonCancellable) { old.await().also { oldReturned = true } } }
        repo.topResult = DomainResult.Success(listOf(Article(id = "old")))
        viewModel.loadHeader()
        runCurrent()

        repo.fetchBanners = { DomainResult.Failure("500", "latest failed") }
        viewModel.loadHeader()
        runCurrent()
        assertEquals("latest failed", viewModel.headerError.value?.message)
        assertFalse(oldReturned)

        old.complete(DomainResult.Success(listOf(Banner(id = "old"))))
        runCurrent()

        assertTrue(oldReturned)
        assertEquals("b1", viewModel.banners.value.single().id)
        assertEquals("a1", viewModel.topArticles.value.single().id)
        assertEquals("latest failed", viewModel.headerError.value?.message)
    }

    @Test
    fun `retry after failure - refreshes data and clears error`() = runTest {
        val repo = FakeHomeRepository(
            bannersResult = DomainResult.Failure("500", "banner failed"),
            topResult = DomainResult.Success(emptyList()),
        )
        val viewModel = createViewModel(repo)
        runCurrent()
        assertEquals("banner failed", viewModel.headerError.value?.message)

        repo.bannersResult = DomainResult.Success(listOf(Banner(id = "b2", title = "recovered")))
        viewModel.loadHeader()
        runCurrent()

        assertNull(viewModel.headerError.value)
        assertEquals("recovered", viewModel.banners.value.single().title)
    }

    @Test
    fun `latest success is not disturbed by an older failure`() = runTest {
        val old = CompletableDeferred<DomainResult<List<Banner>>>()
        var oldReturned = false
        val repo = FakeHomeRepository()
        repo.fetchBanners = { withContext(NonCancellable) { old.await().also { oldReturned = true } } }
        val viewModel = createViewModel(repo)
        runCurrent()

        repo.fetchBanners = { DomainResult.Success(listOf(Banner(id = "latest"))) }
        repo.topResult = DomainResult.Success(listOf(Article(id = "latest")))
        viewModel.loadHeader()
        runCurrent()
        assertFalse(oldReturned)
        assertEquals("latest", viewModel.banners.value.single().id)
        assertEquals("latest", viewModel.topArticles.value.single().id)

        old.complete(DomainResult.Failure("500", "obsolete error"))
        runCurrent()

        assertTrue(oldReturned)
        assertEquals("latest", viewModel.banners.value.single().id)
        assertEquals("latest", viewModel.topArticles.value.single().id)
        assertNull(viewModel.headerError.value)
    }

    @Test
    fun `superseding a round cancels its request without reporting an error`() = runTest {
        val repo = FakeHomeRepository()
        var cancelled = false
        repo.fetchBanners = {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val viewModel = createViewModel(repo)
        runCurrent()

        val latest = CompletableDeferred<DomainResult<List<Banner>>>()
        repo.fetchBanners = { latest.await() }
        viewModel.loadHeader()
        runCurrent()
        assertTrue(cancelled)
        assertNull(viewModel.headerError.value)

        latest.complete(DomainResult.Success(listOf(Banner(id = "latest"))))
        runCurrent()
        assertEquals("latest", viewModel.banners.value.single().id)
        assertNull(viewModel.headerError.value)
    }

    @Test
    fun `cancellation from the current request is not shown as a header failure`() = runTest {
        val repo = FakeHomeRepository()
        repo.fetchBanners = { throw CancellationException("request cancelled") }
        val viewModel = createViewModel(repo)
        runCurrent()

        assertNull(viewModel.headerError.value)
    }

    @Test
    fun `latest exception is shown without clearing the previous result`() = runTest {
        val repo = FakeHomeRepository(
            bannersResult = DomainResult.Success(listOf(Banner(id = "b1"))),
            topResult = DomainResult.Success(listOf(Article(id = "a1"))),
        )
        val viewModel = createViewModel(repo)
        runCurrent()

        repo.fetchBanners = { throw IllegalStateException("request failed") }
        viewModel.loadHeader()
        runCurrent()

        assertEquals("b1", viewModel.banners.value.single().id)
        assertEquals("a1", viewModel.topArticles.value.single().id)
        assertEquals("request failed", viewModel.headerError.value?.message)
    }

    private fun createViewModel(repo: HomeRepository): HomeViewModel =
        HomeViewModel(repo, HomeHeaderAggregateUseCase(repo), FakeCollectState())
}

private class FakeHomeRepository(
    var bannersResult: DomainResult<List<Banner>> = DomainResult.Success(emptyList()),
    var topResult: DomainResult<List<Article>> = DomainResult.Success(emptyList()),
) : HomeRepository {

    override fun warmUpFirstPage() = Unit

    override fun getHomePagingData(): Flow<PagingData<Article>> = Pager(
        config = PagingConfig(pageSize = 20),
        pagingSourceFactory = {
            object : PagingSource<Int, Article>() {
                override fun getRefreshKey(state: PagingState<Int, Article>): Int? = null
                override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Article> =
                    LoadResult.Page(emptyList(), prevKey = null, nextKey = null)
            }
        },
    ).flow

    var fetchBanners: suspend () -> DomainResult<List<Banner>> = { bannersResult }

    override suspend fun fetchHomeBanners(): DomainResult<List<Banner>> = fetchBanners()

    override suspend fun fetchTopArticles(): DomainResult<List<Article>> = topResult
}
