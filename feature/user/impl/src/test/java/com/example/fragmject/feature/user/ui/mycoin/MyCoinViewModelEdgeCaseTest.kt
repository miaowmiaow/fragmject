package com.example.fragmject.feature.user.ui.mycoin

import androidx.paging.PagingData
import com.example.fragmject.core.domain.repository.MyRepository
import com.example.fragmject.core.domain.result.SimpleResult
import com.example.fragmject.core.model.Article
import com.example.fragmject.core.model.Coin
import com.example.fragmject.core.model.MyCoin
import com.example.fragmject.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MyCoinViewModelEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `retry recovers after initial exception`() = runTest {
        var fail = true
        val repo = object : MyRepository {
            override suspend fun getUserCoin(): Coin? {
                if (fail) throw IllegalStateException("boom")
                return Coin(coinCount = "9", userId = "1")
            }
            override fun getMyCoinPagingData(): Flow<PagingData<MyCoin>> = emptyFlow()
            override fun getMySharePagingData(): Flow<PagingData<Article>> = emptyFlow()
            override suspend fun shareArticle(title: String, link: String): SimpleResult = SimpleResult(true)
            override suspend fun collectArticle(id: String): SimpleResult = SimpleResult(true)
            override suspend fun uncollectArticle(id: String): SimpleResult = SimpleResult(true)
        }

        val viewModel = MyCoinViewModel(repo)

        assertTrue(viewModel.loadFailed.value)
        assertEquals("0", viewModel.coin.value.coinCount)

        fail = false
        viewModel.retry()

        assertFalse(viewModel.loadFailed.value)
        assertEquals("9", viewModel.coin.value.coinCount)
        assertEquals("1", viewModel.coin.value.userId)
    }
}
