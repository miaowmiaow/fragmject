package com.miaowmiaow.feature.picture.state

import androidx.core.net.toUri
import com.miaowmiaow.core.domain.repository.AlbumRepository
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository.CaptureDisposition
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository.PendingCapture
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 图片流程状态机的异常恢复与编辑替换路径。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PictureFlowStateBehaviorTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `reset clears flags selection and persisted records`() = runTest {
        val selection = FakeSelectionRepository(stored = listOf(URI_A))
        val flow = createFlow(selection)

        flow.setAlbumMenuExpanded(true)
        flow.setHasPermission(true)
        assertTrue(flow.albumMenuExpanded.value)
        assertTrue(flow.hasPermission.value)

        flow.reset()
        advanceUntilIdle()

        assertFalse(flow.albumMenuExpanded.value)
        assertFalse(flow.hasPermission.value)
        assertTrue(flow.selectedUris.value.isEmpty())
        assertTrue(flow.selectedUriSet.value.isEmpty())
        assertTrue(selection.stored.isEmpty())
    }

    @Test
    fun `toggle selection returns early when max selection reached`() = runTest {
        val flow = createFlow(FakeSelectionRepository())

        flow.toggleSelection(URI_A, maxSelection = 1)
        flow.toggleSelection(URI_B, maxSelection = 1)

        assertEquals(listOf(URI_A), flow.selectedUris.value)
        assertEquals(setOf(URI_A), flow.selectedUriSet.value)
    }

    @Test
    fun `restore with nothing persisted keeps empty selection`() = runTest {
        val flow = createFlow(FakeSelectionRepository(stored = emptyList()))

        flow.restorePersistedSelection()

        assertTrue(flow.selectedUris.value.isEmpty())
    }

    @Test
    fun `persistence failure in flow scope does not escape`() = runTest {
        val selection = FakeSelectionRepository(saveSelectedFailure = IllegalStateException("kv down"))
        val flow = createFlow(selection)

        flow.toggleSelection(URI_A)
        advanceUntilIdle()

        assertEquals(listOf(URI_A), flow.selectedUris.value)
        assertEquals(1, selection.saveSelectedCalls)
    }

    @Test
    fun `persist failure with delete failure keeps in memory capture for retry`() = runTest {
        val selection = FakeSelectionRepository(savePendingDecision = { it == null })
        val media = FakeMediaRepository(deleteResult = false)
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertNull(uri)
        assertEquals(CAPTURE_URI, flow.takePictureUri.value?.toString())
        assertTrue(media.deletedUris.isNotEmpty())
    }

    @Test
    fun `create capture retries stale in memory uri when persisted differs`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        val first = flow.createTakePictureUri()
        assertEquals(CAPTURE_URI, first.toString())
        selection.pending = PendingCapture(OTHER_URI, CaptureDisposition.DELETE)
        media.deleteResult = false

        assertNull(flow.createTakePictureUri())
        assertEquals(CAPTURE_URI, flow.takePictureUri.value?.toString())

        media.deleteResult = true
        val next = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, next.toString())
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
        assertTrue(media.deletedUris.contains(OTHER_URI))
    }

    @Test
    fun `stale awaiting capture is cleared and replaced`() = runTest {
        val selection = FakeSelectionRepository(
            pending = PendingCapture(OTHER_URI, CaptureDisposition.AWAITING_RESULT),
        )
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, uri.toString())
        assertTrue(media.deletedUris.contains(OTHER_URI))
        assertEquals(CAPTURE_URI, selection.pending?.uri)
        assertEquals(CaptureDisposition.AWAITING_RESULT, selection.pending?.disposition)
    }

    @Test
    fun `fresh awaiting capture blocks new capture`() = runTest {
        val selection = FakeSelectionRepository(
            pending = PendingCapture(
                OTHER_URI,
                CaptureDisposition.AWAITING_RESULT,
                System.currentTimeMillis(),
            ),
        )
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        assertNull(flow.createTakePictureUri())
        assertTrue(media.deletedUris.isEmpty())
        assertEquals(OTHER_URI, selection.pending?.uri)
    }

    @Test
    fun `stale awaiting capture delete failure preserves record`() = runTest {
        val selection = FakeSelectionRepository(
            pending = PendingCapture(OTHER_URI, CaptureDisposition.AWAITING_RESULT),
        )
        val media = FakeMediaRepository(deleteResult = false)
        val flow = createFlow(selection, media)

        assertNull(flow.createTakePictureUri())
        assertEquals(OTHER_URI, selection.pending?.uri)
        assertTrue(media.deletedUris.contains(OTHER_URI))
    }

    @Test
    fun `stale awaiting capture clear record failure aborts`() = runTest {
        val selection = FakeSelectionRepository(
            pending = PendingCapture(OTHER_URI, CaptureDisposition.AWAITING_RESULT),
            savePendingDecision = { it != null },
        )
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        assertNull(flow.createTakePictureUri())
        assertEquals(OTHER_URI, selection.pending?.uri)
        assertTrue(media.deletedUris.contains(OTHER_URI))
    }

    @Test
    fun `stale in memory awaiting capture is cleared and recreated`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        assertEquals(CAPTURE_URI, flow.createTakePictureUri().toString())
        // 模拟同 URI 记录已陈旧
        selection.pending = PendingCapture(
            CAPTURE_URI,
            CaptureDisposition.AWAITING_RESULT,
            createdAt = 0L,
        )

        val recreated = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, recreated.toString())
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
        assertEquals(CAPTURE_URI, selection.pending?.uri)
        assertEquals(CaptureDisposition.AWAITING_RESULT, selection.pending?.disposition)
    }

    @Test
    fun `recover persisted publish succeeds without deleting original`() = runTest {
        val selection = FakeSelectionRepository(pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH))
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, uri.toString())
        assertTrue(media.finishedUris.contains(CAPTURE_URI))
        assertTrue(media.deletedUris.isEmpty())
        assertEquals(CAPTURE_URI, selection.pending?.uri)
        assertEquals(CaptureDisposition.AWAITING_RESULT, selection.pending?.disposition)
    }

    @Test
    fun `recover persisted publish falls back to delete when finish throws`() = runTest {
        val selection = FakeSelectionRepository(pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH))
        val media = FakeMediaRepository(finishFailure = IllegalStateException("publish failed"))
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, uri.toString())
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
        assertEquals(CaptureDisposition.AWAITING_RESULT, selection.pending?.disposition)
    }

    @Test
    fun `recover persisted capture aborts when clearing record fails`() = runTest {
        val selection = FakeSelectionRepository(
            pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH),
            savePendingDecision = { it != null },
        )
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)

        assertNull(flow.createTakePictureUri())
        assertEquals(CaptureDisposition.PUBLISH, selection.pending?.disposition)
    }

    @Test
    fun `finish capture still publishes when persisting intent fails`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()
        selection.savePendingDecision = { it == null }

        assertEquals(true, flow.finishTakePictureUri())
        assertEquals(listOf(CAPTURE_URI), media.finishedUris)
        assertNull(selection.pending)
        assertNull(flow.takePictureUri.value)
    }

    @Test
    fun `finish capture exception deletes pending image and clears record`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository(finishFailure = IllegalStateException("io failed"))
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        assertEquals(false, flow.finishTakePictureUri())

        assertNull(selection.pending)
        assertNull(flow.takePictureUri.value)
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
    }

    @Test
    fun `finish capture delete failure keeps pending disposition for retry`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository(finishResult = false, deleteResult = false)
        val flow = createFlow(selection, media)
        val uri = flow.createTakePictureUri()

        assertEquals(false, flow.finishTakePictureUri())

        assertEquals(uri.toString(), selection.pending?.uri)
        assertEquals(CaptureDisposition.DELETE, selection.pending?.disposition)
        assertEquals(uri, flow.takePictureUri.value)
    }

    @Test
    fun `finish capture clear failure still clears in memory uri`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()
        selection.savePendingDecision = { it != null }

        assertEquals(true, flow.finishTakePictureUri())
        assertNull(flow.takePictureUri.value)
    }

    @Test
    fun `finish capture cancellation propagates`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository(finishFailure = CancellationException("cancelled"))
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        try {
            flow.finishTakePictureUri()
            fail("Cancellation must propagate")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }

    @Test
    fun `delete capture without pending returns true`() = runTest {
        val flow = createFlow(FakeSelectionRepository())

        assertEquals(true, flow.deleteTakePictureUri())
    }

    @Test
    fun `delete capture clears pending on success and retains on failure`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository()
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        assertEquals(true, flow.deleteTakePictureUri())
        assertNull(selection.pending)
        assertNull(flow.takePictureUri.value)

        val keptSelection = FakeSelectionRepository()
        val keptMedia = FakeMediaRepository(deleteResult = false)
        val keptFlow = createFlow(keptSelection, keptMedia)
        val uri = keptFlow.createTakePictureUri()

        assertEquals(false, keptFlow.deleteTakePictureUri())
        assertEquals(CaptureDisposition.DELETE, keptSelection.pending?.disposition)
        assertEquals(uri, keptFlow.takePictureUri.value)
    }

    @Test
    fun `delete capture maps exceptions to false and rethrows cancellation`() = runTest {
        val selection = FakeSelectionRepository()
        val media = FakeMediaRepository(deleteFailure = IllegalStateException("delete failed"))
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        assertEquals(false, flow.deleteTakePictureUri())

        media.deleteFailure = CancellationException("cancelled")
        try {
            flow.deleteTakePictureUri()
            fail("Cancellation must propagate")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }

    @Test
    fun `apply edit result updates selection preview and resolver`() = runTest {
        val selection = FakeSelectionRepository()
        val resolver = EditedUriResolver()
        val flow = createFlow(selection, resolver = resolver)

        flow.toggleSelection(URI_A)
        flow.startPreview(listOf(URI_A), restoreSelection = true)
        assertEquals(URI_A, flow.previewSource.value.single().uri.toString())

        flow.applyEditResult(URI_A.toUri(), URI_B.toUri())
        advanceUntilIdle()

        assertEquals(listOf(URI_B), flow.selectedUris.value)
        assertEquals(setOf(URI_B), flow.selectedUriSet.value)
        assertEquals(URI_B, flow.previewSource.value.single().uri.toString())
        assertEquals(URI_B, resolver.resolve(URI_A))

        flow.startPreview(listOf(URI_A))
        assertEquals(URI_B, flow.previewSource.value.single().uri.toString())
    }

    @Test
    fun `start preview falls back for unknown and blank uris`() = runTest {
        val flow = createFlow(FakeSelectionRepository())
        flow.queryAlbum()
        advanceUntilIdle()

        flow.startPreview(listOf("https://example.com/a.jpg", ""))

        assertEquals(2, flow.previewSource.value.size)
        assertEquals("https://example.com/a.jpg", flow.previewSource.value[0].uri.toString())
        assertEquals("empty://preview/1", flow.previewSource.value[1].uri.toString())

        flow.updateCurrAlbum("missing")
        flow.loadMore()
        flow.retryLoadMore()
        flow.startPreview(emptyList())
        assertTrue(flow.previewSource.value.isEmpty())
    }

    private fun createFlow(
        selection: FakeSelectionRepository,
        media: FakeMediaRepository = FakeMediaRepository(),
        albumRepository: AlbumRepository = NoopAlbumRepository(),
        resolver: EditedUriResolver = EditedUriResolver(),
    ): PictureFlowState = PictureFlowState(
        mediaRepository = media,
        albumRepository = albumRepository,
        editedUriResolver = resolver,
        selectionRepository = selection,
    )
}
