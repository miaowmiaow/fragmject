package com.example.fragmject.feature.user.ui.history

import com.example.fragmject.core.domain.repository.HistoryRepository
import com.example.fragmject.core.model.History
import com.example.fragmject.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class BrowseHistoryViewModelEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `retry resubscribes after failure and recovers state`() = runTest {
        var attempts = 0
        val repo = object : HistoryRepository {
            override fun observeBookmarks(): Flow<List<History>> = flow {
                attempts++
                if (attempts == 1) throw IllegalStateException("db failed")
                emit(listOf(History(id = 1, key = "k", value = "书签")))
            }
            override fun observeBrowseHistory(): Flow<List<History>> = flowOf(emptyList())
            override fun observeSearchHistory(): Flow<List<History>> = flowOf(emptyList())
            override fun observeBookmark(url: String): Flow<History?> = flowOf(null)
            override suspend fun setBookmark(value: String, url: String) = Unit
            override suspend fun recordBrowseVisit(value: String, url: String) = Unit
            override suspend fun recordSearchQuery(value: String) = Unit
            override suspend fun deleteHistory(history: History) = Unit
        }

        val viewModel = BrowseHistoryViewModel(repo)

        assertEquals(1, attempts)
        viewModel.retry()

        assertFalse(viewModel.uiState.value.hasError)
        assertEquals(1L, viewModel.uiState.value.bookmarkResult.single().id)
    }
}
