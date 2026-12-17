package com.example.fragmject.feature.picture.state

import androidx.core.net.toUri
import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumImage
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import com.example.fragmject.core.domain.repository.MediaRepository
import com.example.fragmject.core.domain.repository.PictureSelectionRepository
import com.example.fragmject.core.domain.repository.PictureSelectionRepository.CaptureDisposition
import com.example.fragmject.core.domain.repository.PictureSelectionRepository.PendingCapture
import com.example.fragmject.core.domain.result.MediaSaveResult
import com.example.fragmject.core.testing.MainDispatcherRule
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
        val selection = FlexSelectionRepository(storedSelected = listOf(URI_A))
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
        assertTrue(selection.storedSelected.isEmpty())
    }

    @Test
    fun `toggle selection returns early when max selection reached`() = runTest {
        val flow = createFlow(FlexSelectionRepository())

        flow.toggleSelection(URI_A, maxSelection = 1)
        flow.toggleSelection(URI_B, maxSelection = 1)

        assertEquals(listOf(URI_A), flow.selectedUris.value)
        assertEquals(setOf(URI_A), flow.selectedUriSet.value)
    }

    @Test
    fun `restore with nothing persisted keeps empty selection`() = runTest {
        val flow = createFlow(FlexSelectionRepository(storedSelected = emptyList()))

        flow.restorePersistedSelection()

        assertTrue(flow.selectedUris.value.isEmpty())
    }

    @Test
    fun `persistence failure in flow scope does not escape`() = runTest {
        val selection = FlexSelectionRepository(saveSelectedFailure = IllegalStateException("kv down"))
        val flow = createFlow(selection)

        flow.toggleSelection(URI_A)
        advanceUntilIdle()

        assertEquals(listOf(URI_A), flow.selectedUris.value)
        assertEquals(1, selection.saveSelectedCalls)
    }

    @Test
    fun `persist failure with delete failure keeps in memory capture for retry`() = runTest {
        val selection = FlexSelectionRepository(savePendingDecision = { it == null })
        val media = FlexMediaRepository(deleteResult = false)
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertNull(uri)
        assertEquals(CAPTURE_URI, flow.takePictureUri.value?.toString())
        assertTrue(media.deletedUris.isNotEmpty())
    }

    @Test
    fun `create capture retries stale in memory uri when persisted differs`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository()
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
    fun `recover persisted publish succeeds without deleting original`() = runTest {
        val selection = FlexSelectionRepository(pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH))
        val media = FlexMediaRepository()
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, uri.toString())
        assertTrue(media.finishedUris.contains(CAPTURE_URI))
        assertTrue(media.deletedUris.isEmpty())
        assertEquals(PendingCapture(CAPTURE_URI, CaptureDisposition.AWAITING_RESULT), selection.pending)
    }

    @Test
    fun `recover persisted publish falls back to delete when finish throws`() = runTest {
        val selection = FlexSelectionRepository(pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH))
        val media = FlexMediaRepository(finishFailure = IllegalStateException("publish failed"))
        val flow = createFlow(selection, media)

        val uri = flow.createTakePictureUri()

        assertEquals(CAPTURE_URI, uri.toString())
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
        assertEquals(CaptureDisposition.AWAITING_RESULT, selection.pending?.disposition)
    }

    @Test
    fun `recover persisted capture aborts when clearing record fails`() = runTest {
        val selection = FlexSelectionRepository(
            pending = PendingCapture(CAPTURE_URI, CaptureDisposition.PUBLISH),
            savePendingDecision = { it != null },
        )
        val media = FlexMediaRepository()
        val flow = createFlow(selection, media)

        assertNull(flow.createTakePictureUri())
        assertEquals(CaptureDisposition.PUBLISH, selection.pending?.disposition)
    }

    @Test
    fun `finish capture still publishes when persisting intent fails`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository()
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
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository(finishFailure = IllegalStateException("io failed"))
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        assertEquals(false, flow.finishTakePictureUri())

        assertNull(selection.pending)
        assertNull(flow.takePictureUri.value)
        assertTrue(media.deletedUris.contains(CAPTURE_URI))
    }

    @Test
    fun `finish capture delete failure keeps pending disposition for retry`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository(finishResult = false, deleteResult = false)
        val flow = createFlow(selection, media)
        val uri = flow.createTakePictureUri()

        assertEquals(false, flow.finishTakePictureUri())

        assertEquals(PendingCapture(uri.toString(), CaptureDisposition.DELETE), selection.pending)
        assertEquals(uri, flow.takePictureUri.value)
    }

    @Test
    fun `finish capture clear failure still clears in memory uri`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository()
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()
        selection.savePendingDecision = { it != null }

        assertEquals(true, flow.finishTakePictureUri())
        assertNull(flow.takePictureUri.value)
    }

    @Test
    fun `finish capture cancellation propagates`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository(finishFailure = CancellationException("cancelled"))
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
        val flow = createFlow(FlexSelectionRepository())

        assertEquals(true, flow.deleteTakePictureUri())
    }

    @Test
    fun `delete capture clears pending on success and retains on failure`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository()
        val flow = createFlow(selection, media)
        flow.createTakePictureUri()

        assertEquals(true, flow.deleteTakePictureUri())
        assertNull(selection.pending)
        assertNull(flow.takePictureUri.value)

        val keptSelection = FlexSelectionRepository()
        val keptMedia = FlexMediaRepository(deleteResult = false)
        val keptFlow = createFlow(keptSelection, keptMedia)
        val uri = keptFlow.createTakePictureUri()

        assertEquals(false, keptFlow.deleteTakePictureUri())
        assertEquals(CaptureDisposition.DELETE, keptSelection.pending?.disposition)
        assertEquals(uri, keptFlow.takePictureUri.value)
    }

    @Test
    fun `delete capture maps exceptions to false and rethrows cancellation`() = runTest {
        val selection = FlexSelectionRepository()
        val media = FlexMediaRepository(deleteFailure = IllegalStateException("delete failed"))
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
        val selection = FlexSelectionRepository()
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
        val flow = createFlow(FlexSelectionRepository())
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
        selection: FlexSelectionRepository,
        media: FlexMediaRepository = FlexMediaRepository(),
        albumRepository: AlbumRepository = NoopAlbumRepository(),
        resolver: EditedUriResolver = EditedUriResolver(),
    ): PictureFlowState = PictureFlowState(
        mediaRepository = media,
        albumRepository = albumRepository,
        editedUriResolver = resolver,
        selectionRepository = selection,
    )

    private class FlexSelectionRepository(
        var storedSelected: List<String> = emptyList(),
        var pending: PendingCapture? = null,
        var saveSelectedFailure: Exception? = null,
        var savePendingDecision: (PendingCapture?) -> Boolean = { true },
    ) : PictureSelectionRepository {
        var saveSelectedCalls = 0

        override suspend fun loadSelectedUris(): List<String> = storedSelected

        override suspend fun saveSelectedUris(uris: List<String>) {
            saveSelectedCalls++
            saveSelectedFailure?.let { throw it }
            storedSelected = uris
        }

        override suspend fun loadPendingCapture(): PendingCapture? = pending

        override suspend fun savePendingCapture(capture: PendingCapture?): Boolean {
            if (!savePendingDecision(capture)) return false
            pending = capture
            return true
        }
    }

    private class FlexMediaRepository(
        var finishResult: Boolean = true,
        var deleteResult: Boolean = true,
        var finishFailure: Exception? = null,
        var deleteFailure: Exception? = null,
    ) : MediaRepository {
        val finishedUris = mutableListOf<String>()
        val deletedUris = mutableListOf<String>()

        override suspend fun saveImageToAlbum(url: String) = MediaSaveResult(false)
        override suspend fun saveImageToAlbum(imageBytes: ByteArray) = MediaSaveResult(false)
        override suspend fun saveImageFileToAlbum(filePath: String) = MediaSaveResult(false)
        override suspend fun saveBase64ImageToAlbum(base64: String) = MediaSaveResult(false)
        override suspend fun saveVideoToAlbum(filePath: String) = MediaSaveResult(false)
        override suspend fun notifyMediaAdded(filePath: String) = MediaSaveResult(false)
        override suspend fun createImageUri(): String = CAPTURE_URI
        override suspend fun finishImageUri(uri: String): Boolean {
            finishedUris += uri
            finishFailure?.let { throw it }
            return finishResult
        }
        override suspend fun deleteImageUri(uri: String): Boolean {
            deletedUris += uri
            deleteFailure?.let { throw it }
            return deleteResult
        }
    }

    private class NoopAlbumRepository : AlbumRepository {
        override suspend fun queryAlbums(): List<AlbumGroup> = emptyList()
        override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage =
            AlbumPage(emptyList(), false)
    }

    private companion object {
        const val URI_A = "content://media/external/images/media/1"
        const val URI_B = "content://media/external/images/media/2"
        const val OTHER_URI = "content://media/external/images/media/other"
        const val CAPTURE_URI = "content://media/external/images/media/capture"
    }
}
