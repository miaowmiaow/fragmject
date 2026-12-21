package com.example.fragmject.feature.picture.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        val state = newPagingState(FakePagedAlbumRepository(pageSize = 2, total = 5), dispatcher)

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
        val state = newPagingState(FakePagedAlbumRepository(pageSize = 2, total = 0), dispatcher)

        state.query(hasPermission = false)
        advanceUntilIdle()

        assertTrue(state.albumResult.value.isEmpty())
        assertTrue(state.currAlbumResult.value.isEmpty())
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `appending pages emits new list snapshots`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val state = newPagingState(FakePagedAlbumRepository(pageSize = 2, total = 4), dispatcher)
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

    @Test
    fun `evicts least recently used non-current album`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val state = newPagingState(FakeMultiAlbumRepository(albumCount = 5), dispatcher)

        state.query(hasPermission = true)
        advanceUntilIdle()
        repeat(4) { index ->
            state.updateAlbum("album-${index + 1}")
            advanceUntilIdle()
        }

        assertEquals("album-4", state.currAlbumId.value)
        assertNull(state.mediaItem("content://media/external/images/media/album-0"))
        assertNotNull(state.mediaItem("content://media/external/images/media/album-4"))
    }
}
