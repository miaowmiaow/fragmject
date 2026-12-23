package com.miaowmiaow.feature.collection.ui.share

import androidx.paging.PagingData
import com.miaowmiaow.core.domain.repository.MyRepository
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Coin
import com.miaowmiaow.core.model.MyCoin
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.collection.impl.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [ShareArticleViewModel] 测试：表单校验前置、提交结果事件映射与 loading 复位。
 *
 * 校验失败**不得**发起请求，这是避免空标题打请求的服务端浪费；失败时消息为空要有兜底文案。
 */
class ShareArticleViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `submit with blank title - reports validation error without request`() = runTest {
        val repo = FakeMyRepository()
        val viewModel = ShareArticleViewModel(repo)
        viewModel.updateLink("https://a.com")

        viewModel.submit()

        assertEquals(
            ShareArticleUiEffect.ShowError(UiText.Res(R.string.collection_share_title_required)),
            viewModel.effects.first(),
        )
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(repo.sharedTitles.isEmpty())
    }

    @Test
    fun `submit with blank link - reports validation error without request`() = runTest {
        val repo = FakeMyRepository()
        val viewModel = ShareArticleViewModel(repo)
        viewModel.updateTitle("标题")

        viewModel.submit()

        assertEquals(
            ShareArticleUiEffect.ShowError(UiText.Res(R.string.collection_share_link_required)),
            viewModel.effects.first(),
        )
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(repo.sharedTitles.isEmpty())
    }

    @Test
    fun `submit success - emits success event`() = runTest {
        val repo = FakeMyRepository(result = SimpleResult(success = true, message = "已提交"))
        val viewModel = ShareArticleViewModel(repo)
        viewModel.updateTitle("标题")
        viewModel.updateLink("https://a.com")

        viewModel.submit()

        assertEquals(ShareArticleUiEffect.Shared, viewModel.effects.first())
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("标题" to "https://a.com", repo.sharedTitles.single())
    }

    @Test
    fun `submit failure - emits failed event with repository message`() = runTest {
        val repo = FakeMyRepository(result = SimpleResult(success = false, message = "链接不合法"))
        val viewModel = ShareArticleViewModel(repo)
        viewModel.updateTitle("标题")
        viewModel.updateLink("https://a.com")

        viewModel.submit()

        assertEquals(ShareArticleUiEffect.ShowError(UiText.Raw("链接不合法")), viewModel.effects.first())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `submit failure without message - falls back to default text`() = runTest {
        val repo = FakeMyRepository(result = SimpleResult(success = false, message = ""))
        val viewModel = ShareArticleViewModel(repo)
        viewModel.updateTitle("标题")
        viewModel.updateLink("https://a.com")

        viewModel.submit()

        assertEquals(
            ShareArticleUiEffect.ShowError(UiText.Res(R.string.collection_share_failed_default)),
            viewModel.effects.first(),
        )
        assertFalse(viewModel.uiState.value.isLoading)
    }
}

private class FakeMyRepository(
    private val result: SimpleResult = SimpleResult(success = true),
) : MyRepository {

    val sharedTitles = mutableListOf<Pair<String, String>>()

    override suspend fun getUserCoin(): Coin? = null

    override fun getMyCoinPagingData(): Flow<PagingData<MyCoin>> = emptyFlow()

    override fun getMySharePagingData(): Flow<PagingData<Article>> = emptyFlow()

    override suspend fun shareArticle(title: String, link: String): SimpleResult {
        sharedTitles += title to link
        return result
    }

    override suspend fun collectArticle(id: String): SimpleResult = SimpleResult(success = true)

    override suspend fun uncollectArticle(id: String): SimpleResult = SimpleResult(success = true)
}
