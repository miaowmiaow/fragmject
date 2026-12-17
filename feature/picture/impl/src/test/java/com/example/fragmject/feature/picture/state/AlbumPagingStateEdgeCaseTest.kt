package com.example.fragmject.feature.picture.state

import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 相册分页状态机的错误恢复、缓存复用、索引更新与版本竞态。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AlbumPagingStateEdgeCaseTest {

    @Test
    fun `query failure records error and attempted`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = ScriptedAlbumRepository(albums = { throw IOException("db failed") })
        val state = newState(repo, dispatcher)

        state.query(true)
        advanceUntilIdle()

        assertTrue(state.queryError.value)
        assertTrue(state.queryAttempted.value)
        assertTrue(state.albumResult.value.isEmpty())
        state.loadMore()
    }

    @Test
    fun `query with empty albums clears current album`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = ScriptedAlbumRepository(albums = { emptyList() })
        val state = newState(repo, dispatcher)

        state.query(true)
        advanceUntilIdle()

        assertTrue(state.albumResult.value.isEmpty())
        assertEquals("", state.currAlbumId.value)
        assertTrue(state.currAlbumResult.value.isEmpty())
    }

    @Test
    fun `stale query result is dropped after a newer query starts`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gate = CompletableDeferred<List<AlbumGroup>>()
        var albumsCalls = 0
        val repo = ScriptedAlbumRepository(
            albums = {
                if (albumsCalls++ == 0) {
                    gate.await()
                } else {
                    listOf(AlbumGroup("b", "B", "content://img/b", 1))
                }
            },
            page = { albumId, _, _ ->
                AlbumPage(listOf(image(albumId)), false)
            },
        )
        val state = newState(repo, dispatcher)

        state.query(true)
        state.query(true)
        gate.complete(listOf(AlbumGroup("a", "A", "content://img/a", 1)))
        advanceUntilIdle()

        assertEquals("b", state.currAlbumId.value)
        assertEquals("b", state.currAlbumResult.value.single().name)
    }

    @Test
    fun `update album reuses cached page and updates current name`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = ScriptedAlbumRepository(
            albums = {
                listOf(
                    AlbumGroup("a", "A1", "content://img/a", 1),
                    AlbumGroup("b", "B", "content://img/b", 1),
                )
            },
            page = { albumId, _, _ -> AlbumPage(listOf(image(albumId)), false) },
        )
        val state = newState(repo, dispatcher)

        state.query(true)
        advanceUntilIdle()
        state.updateAlbum("unknown")
        state.updateAlbum("a")
        assertEquals("a", state.currAlbumId.value)

        state.updateAlbum("b")
        advanceUntilIdle()
        assertEquals("b", state.currAlbumId.value)
        assertEquals("b", state.currAlbumResult.value.single().name)

        val imageCallsBefore = repo.imageCalls
        state.updateAlbum("a")
        advanceUntilIdle()

        assertEquals(imageCallsBefore, repo.imageCalls)
        assertEquals("a", state.currAlbumId.value)
        assertEquals("a", state.currAlbumResult.value.single().name)
    }

    @Test
    fun `load more failure sets error and retry loads next page`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var calls = 0
        val repo = ScriptedAlbumRepository(
            albums = { listOf(AlbumGroup("a", "A", "content://img/a", 2)) },
            page = { _, offset, _ ->
                calls++
                when {
                    offset == 0 -> AlbumPage(listOf(image("1")), true)
                    calls == 2 -> throw IOException("load more failed")
                    else -> AlbumPage(listOf(image("2")), false)
                }
            },
        )
        val state = newState(repo, dispatcher)
        state.query(true)
        advanceUntilIdle()
        assertTrue(state.hasMore.value)

        state.loadMore()
        advanceUntilIdle()
        assertTrue(state.loadMoreError.value)
        assertFalse(state.isLoadingMore.value)

        state.retryLoadMore()
        advanceUntilIdle()

        assertFalse(state.loadMoreError.value)
        assertEquals(2, state.currAlbumResult.value.size)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `retry load more without loaded data reloads first page`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var calls = 0
        val repo = ScriptedAlbumRepository(
            albums = { listOf(AlbumGroup("a", "A", "content://img/a", 1)) },
            page = { _, offset, _ ->
                calls++
                if (calls == 1) throw IOException("first page failed")
                AlbumPage(listOf(image("a")), false)
            },
        )
        val state = newState(repo, dispatcher)
        state.query(true)
        advanceUntilIdle()
        assertTrue(state.loadMoreError.value)

        state.retryLoadMore()
        advanceUntilIdle()

        assertEquals(1, state.currAlbumResult.value.size)
        assertFalse(state.loadMoreError.value)
    }

    @Test
    fun `update uri rewrites current list and index`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val oldUri = "content://media/external/images/media/old"
        val newUri = "content://media/external/images/media/new"
        val repo = ScriptedAlbumRepository(
            albums = { listOf(AlbumGroup("a", "A", oldUri, 1)) },
            page = { _, _, _ ->
                AlbumPage(listOf(AlbumImage("a", oldUri, 1, 1, "image/jpeg")), false)
            },
        )
        val state = newState(repo, dispatcher)
        state.query(true)
        advanceUntilIdle()

        state.updateUri(oldUri.toUri(), newUri.toUri())

        assertNull(state.mediaItem(oldUri))
        assertEquals(newUri, state.mediaItem(newUri)?.uri?.toString())
        assertEquals(newUri, state.currAlbumResult.value.single().uri.toString())
    }

    @Test
    fun `reset cancels in flight work and restores defaults`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gate = CompletableDeferred<List<AlbumGroup>>()
        val repo = ScriptedAlbumRepository(albums = { gate.await() })
        val state = newState(repo, dispatcher)

        state.query(true)
        state.reset()
        gate.complete(listOf(AlbumGroup("a", "A", "content://img/a", 1)))
        advanceUntilIdle()

        assertTrue(state.albumResult.value.isEmpty())
        assertEquals("", state.currAlbumId.value)
        assertFalse(state.queryAttempted.value)
        assertFalse(state.queryError.value)
    }

    private fun newState(
        repo: ScriptedAlbumRepository,
        dispatcher: TestDispatcher,
    ): AlbumPagingState = AlbumPagingState(
        albumRepository = repo,
        scope = CoroutineScope(dispatcher + SupervisorJob()),
        mapDispatcher = dispatcher,
    )

    private fun image(name: String): AlbumImage =
        AlbumImage(name, "content://media/external/images/media/$name", 1, 1, "image/jpeg")

    private class ScriptedAlbumRepository(
        var albums: suspend () -> List<AlbumGroup>,
        var page: (String, Int, Int) -> AlbumPage = { _, _, _ -> AlbumPage(emptyList(), false) },
    ) : AlbumRepository {
        var imageCalls = 0

        override suspend fun queryAlbums(): List<AlbumGroup> = albums()

        override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage {
            imageCalls++
            return page(albumId, offset, limit)
        }
    }

    private fun String.toUri() = android.net.Uri.parse(this)
}
