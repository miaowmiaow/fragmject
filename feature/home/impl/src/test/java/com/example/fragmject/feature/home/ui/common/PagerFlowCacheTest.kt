package com.example.fragmject.feature.home.ui.common

import androidx.paging.PagingData
import com.example.fragmject.core.model.Article
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** 分页流缓存必须有界：LRU 淘汰后再次访问要重新创建，而不是永久保留所有分类。 */
class PagerFlowCacheTest {

    @Test
    fun `evicts least recently used and recreates`() = runTest {
        val cache = PagerFlowCache<Article>(maxEntries = 2, scope = this)
        var created = 0

        fun flow(key: String): Flow<PagingData<Article>> = cache.get(key) {
            created++
            flowOf(PagingData.empty())
        }

        flow("a")
        flow("b")
        flow("a") // 访问 a：b 变成最久未用
        flow("c") // 淘汰 b，创建 c
        assertEquals(3, created)

        flow("b") // b 被淘汰后应重新创建（同时淘汰 a）
        assertEquals(4, created)

        cache.clear()
    }
}
