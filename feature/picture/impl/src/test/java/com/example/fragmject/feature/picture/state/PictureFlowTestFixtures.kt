package com.example.fragmject.feature.picture.state

import com.example.fragmject.core.domain.repository.AlbumGroup
import com.example.fragmject.core.domain.repository.AlbumPage
import com.example.fragmject.core.domain.repository.AlbumRepository
import com.example.fragmject.core.domain.repository.MediaRepository
import com.example.fragmject.core.domain.repository.PictureSelectionRepository
import com.example.fragmject.core.domain.repository.PictureSelectionRepository.PendingCapture
import com.example.fragmject.core.domain.result.MediaSaveResult

internal const val URI_A = "content://media/external/images/media/1"
internal const val URI_B = "content://media/external/images/media/2"
internal const val OTHER_URI = "content://media/external/images/media/other"
internal const val CAPTURE_URI = "content://media/external/images/media/capture"

/** PictureFlowState 两个测试文件共用的选择仓库替身。 */
internal class FakeSelectionRepository(
    var stored: List<String> = emptyList(),
    var pending: PendingCapture? = null,
    var saveSelectedFailure: Exception? = null,
    var savePendingDecision: (PendingCapture?) -> Boolean = { true },
    var pendingCaptureWriteSucceeds: Boolean = true,
) : PictureSelectionRepository {
    var saveSelectedCalls = 0

    var storedSelected: List<String>
        get() = stored
        set(value) { stored = value }

    var pendingCapture: PendingCapture?
        get() = pending
        set(value) { pending = value }

    override suspend fun loadSelectedUris(): List<String> = stored

    override suspend fun saveSelectedUris(uris: List<String>) {
        saveSelectedCalls++
        saveSelectedFailure?.let { throw it }
        stored = uris
    }

    override suspend fun loadPendingCapture(): PendingCapture? = pending

    override suspend fun savePendingCapture(capture: PendingCapture?): Boolean {
        if (!pendingCaptureWriteSucceeds || !savePendingDecision(capture)) return false
        pending = capture
        return true
    }
}

/** PictureFlowState 两个测试文件共用的媒体仓库替身。 */
internal class FakeMediaRepository(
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

internal class NoopAlbumRepository : AlbumRepository {
    override suspend fun queryAlbums(): List<AlbumGroup> = emptyList()
    override suspend fun queryImages(albumId: String, offset: Int, limit: Int): AlbumPage =
        AlbumPage(emptyList(), false)
}
