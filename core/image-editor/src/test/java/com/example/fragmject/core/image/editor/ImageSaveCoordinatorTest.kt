package com.example.fragmject.core.image.editor

import com.example.fragmject.core.domain.repository.MediaRepository
import com.example.fragmject.core.domain.result.MediaSaveResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * [ImageSaveCoordinator] 保存业务规则测试（纯 JVM）。
 *
 * 经 [ImageSaveCoordinator.saveInternal] 直接验证三条规则，
 * 不依赖真实 android.graphics.Bitmap：
 * 1. 尺寸非法（宽或高 ≤ 1）拒绝；
 * 2. 编码失败拒绝并删除临时文件；
 * 3. 落盘 uri 非空才算成功，失败时删除临时文件。
 */
class ImageSaveCoordinatorTest {

    @Test
    fun `rejects invalid small bitmap`() = runTest {
        val coordinator = ImageSaveCoordinator(FakeMediaRepository())
        val file = tempFile()
        val result = coordinator.saveInternal(1, 1, file) {
            it.writeBytes(byteArrayOf(1, 2, 3))
            true
        }
        assertNull(result)
        file.delete()
    }

    @Test
    fun `rejects when encoding fails and deletes temp file`() = runTest {
        val coordinator = ImageSaveCoordinator(FakeMediaRepository())
        val file = tempFile()
        val result = coordinator.saveInternal(100, 100, file) { false }
        assertNull(result)
        assertFalse(file.exists())
    }

    @Test
    fun `rejects when save returns blank uri and deletes temp file`() = runTest {
        val repo = FakeMediaRepository(MediaSaveResult(success = true, path = "/tmp/x", uri = ""))
        val coordinator = ImageSaveCoordinator(repo)
        val file = tempFile()
        val result = coordinator.saveInternal(100, 100, file) {
            it.writeBytes(byteArrayOf(1))
            true
        }
        assertNull(result)
        assertFalse(file.exists())
    }

    @Test
    fun `rejects when save fails and deletes temp file`() = runTest {
        val repo = FakeMediaRepository(MediaSaveResult(success = false))
        val coordinator = ImageSaveCoordinator(repo)
        val file = tempFile()
        val result = coordinator.saveInternal(100, 100, file) {
            it.writeBytes(byteArrayOf(1))
            true
        }
        assertNull(result)
        assertFalse(file.exists())
    }

    @Test
    fun `returns result on success`() = runTest {
        val repo = FakeMediaRepository(
            MediaSaveResult(success = true, path = "/tmp/x.png", uri = "content://x"),
        )
        val coordinator = ImageSaveCoordinator(repo)
        val file = tempFile()
        val result = coordinator.saveInternal(100, 100, file) {
            it.writeBytes(byteArrayOf(1, 2))
            true
        }
        assertEquals(SaveResult("/tmp/x.png", "content://x"), result)
        // 真实实现由 MediaStore 接管并删除；测试替身不接管文件，手动清理
        file.delete()
    }

    private fun tempFile(): File = File.createTempFile("editor-test", ".png")
}

private class FakeMediaRepository(
    private val saveResult: MediaSaveResult = MediaSaveResult(success = false),
) : MediaRepository {
    override suspend fun saveImageToAlbum(url: String): MediaSaveResult = saveResult
    override suspend fun saveImageToAlbum(imageBytes: ByteArray): MediaSaveResult = saveResult
    override suspend fun saveImageFileToAlbum(filePath: String): MediaSaveResult = saveResult
    override suspend fun saveBase64ImageToAlbum(base64: String): MediaSaveResult = saveResult
    override suspend fun saveVideoToAlbum(filePath: String): MediaSaveResult = saveResult
    override suspend fun notifyMediaAdded(filePath: String): MediaSaveResult = saveResult
    override suspend fun createImageUri(): String = ""
    override suspend fun finishImageUri(uri: String): Boolean = true
    override suspend fun deleteImageUri(uri: String): Boolean = true
}
