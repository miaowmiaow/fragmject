package com.example.fragmject.feature.picture.state

import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 相册分页状态机：首屏、追加、hasMore 收敛。
 *
 * 用 2 条/页的假仓库覆盖真实分页路径（真实 PAGE_SIZE 为 200，不影响状态机逻辑）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AlbumPagingStateTest {

    @Test
    fun `first page and load more append until hasMore false`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val state = AlbumPagingState(
            albumRepository = FakePagedAlbumRepository(pageSize = 2, total = 5),
            scope = CoroutineScope(dispatcher + SupervisorJob()),
            mapDispatcher = dispatcher,
        )

        state.query(hasPermission = true)
        advanceUntilIdle()
        assertEquals(2, state.currAlbumResult.value.size)
        assertTrue(state.hasMore.value)

        state.loadMore()
        advanceUntilIdle()
        assertEquals(4, state.currAlbumResult.value.size)
        assertTrue(state.hasMore.value)

        state.loadMore()
        advanceUntilIdle()
        assertEquals(5, state.currAlbumResult.value.size)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `query with no permission clears albums`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val state = AlbumPagingState(
            albumRepository = FakePagedAlbumRepository(pageSize = 2, total = 0),
            scope = CoroutineScope(dispatcher + SupervisorJob()),
            mapDispatcher = dispatcher,
        )

        state.query(hasPermission = false)
        advanceUntilIdle()

        assertTrue(state.albumResult.value.isEmpty())
        assertTrue(state.currAlbumResult.value.isEmpty())
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `appending pages emits new list snapshots`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val state = AlbumPagingState(
            albumRepository = FakePagedAlbumRepository(pageSize = 2, total = 4),
            scope = CoroutineScope(dispatcher + SupervisorJob()),
            mapDispatcher = dispatcher,
        )
        val emittedSizes = mutableListOf<Int>()
        val collectJob = launch(dispatcher) {
            state.currAlbumResult.collect { emittedSizes += it.size }
        }

        state.query(hasPermission = true)
        advanceUntilIdle()
        state.loadMore()
        advanceUntilIdle()
        collectJob.cancel()

        assertTrue(emittedSizes.contains(2))
        assertTrue(emittedSizes.contains(4))
    }
}

private class FakePagedAlbumRepository(
    private val pageSize: Int,
    private val total: Int,
) : AlbumRepository {

    private val images = (1..total).map { index ->
        AlbumImage(
            name = "image-$index",
            uri = "content://media/external/images/media/$index",
            width = 1,
            height = 1,
            mimeType = "image/jpeg",
        )
    }

    override suspend fun queryAlbums(): List<AlbumGroup> = listOf(
        AlbumGroup(
            id = AlbumRepository.ALL_PHOTOS_ID,
            name = "所有照片",
            coverUri = images.firstOrNull()?.uri.orEmpty(),
            count = total,
        ),
    )

    override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage {
        val end = minOf(offset + pageSize, images.size)
        return AlbumPage(
            images = images.subList(offset, end),
            hasMore = end < images.size,
        )
    }
}
