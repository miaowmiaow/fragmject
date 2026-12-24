package com.miaowmiaow.feature.home.ui.system

import com.miaowmiaow.core.testing.FakeCollectState
import androidx.paging.PagingData
import com.miaowmiaow.core.domain.repository.SystemRepository
import com.miaowmiaow.core.domain.result.DomainResult
import com.miaowmiaow.core.model.Article
import com.miaowmiaow.core.model.Tree
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.core.ui.utils.RefreshableUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

/**
 * 体系页契约：树数据跟随 Room 流，缓存为空时主动刷新；各 cid 的分页流按需创建并缓存复用。
 */
class SystemViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `tree follows the room flow`() = runTest {
        val repo = FakeSystemRepository(listOf(Tree(id = "t1", name = "体系")))

        val viewModel = SystemViewModel(repo, FakeCollectState())

        assertEquals(
            RefreshableUiState.Success(listOf(Tree(id = "t1", name = "体系"))),
            viewModel.treeState.value,
        )
        repo.trees.value = listOf(Tree(id = "t2"))
        assertEquals(
            RefreshableUiState.Success(listOf(Tree(id = "t2"))),
            viewModel.treeState.value,
        )
    }

    @Test
    fun `empty cache triggers refresh and failure surfaces error state`() = runTest {
        val repo = FakeSystemRepository(
            refreshResult = DomainResult.Failure(DomainResult.ERROR_UNKNOWN, "network"),
        )

        val viewModel = SystemViewModel(repo, FakeCollectState())

        assertEquals(1, repo.refreshCount)
        assertEquals(RefreshableUiState.Error("network"), viewModel.treeState.value)

        repo.refreshResult = DomainResult.Success(Unit)
        repo.trees.value = listOf(Tree(id = "t1", name = "体系"))
        viewModel.retryTree()

        assertEquals(2, repo.refreshCount)
        assertEquals(
            RefreshableUiState.Success(listOf(Tree(id = "t1", name = "体系"))),
            viewModel.treeState.value,
        )
    }

    @Test
    fun `paging flow is cached per cid and created lazily`() = runTest {
        val repo = FakeSystemRepository()
        val viewModel = SystemViewModel(repo, FakeCollectState())

        assertEquals(emptyList<String>(), repo.requestedCids)

        val first = viewModel.pagingFlow("60")
        assertSame(first, viewModel.pagingFlow("60"))
        assertEquals(listOf("60"), repo.requestedCids)

        val other = viewModel.pagingFlow("61")
        assertNotSame(first, other)
        assertEquals(listOf("60", "61"), repo.requestedCids)
    }
}

private class FakeSystemRepository(
    initialTrees: List<Tree> = emptyList(),
    var refreshResult: DomainResult<Unit> = DomainResult.Success(Unit),
) : SystemRepository {
    val trees = MutableStateFlow(initialTrees)
    val requestedCids = mutableListOf<String>()
    var refreshCount = 0

    override fun observeSystemTree(): Flow<List<Tree>> = trees

    override suspend fun refreshSystemTree(): DomainResult<Unit> {
        refreshCount++
        return refreshResult
    }

    override fun getSystemPagingData(cid: String): Flow<PagingData<Article>> {
        requestedCids += cid
        return flowOf(PagingData.empty())
    }
}
