package com.example.fragmject.core.image.editor

import android.graphics.Bitmap
import com.example.fragmject.core.domain.repository.MediaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 图片保存业务规则（纯 JVM 可测部分：有效性校验 + PNG 流式编码 + 落盘判定）。
 *
 * 收敛原先散落在 UI 层的判断，避免各调用点判定口径不一致：
 * - 尺寸非法的位图（如未就绪时合成出的 1×1）不得进入保存流程；
 * - 编码失败不得继续落盘；
 * - 落盘结果必须 uri 非空才算成功（曾出现 success=true 但 uri 为空）。
 *
 * PNG 直接流式写入调用方提供的临时文件，不再经过 ByteArrayOutputStream：
 * 4K 级图片可少两份完整字节数组，显著降低保存峰值内存。
 *
 * 仅由同模块 [ImageEditorEngine] 注入使用；对外经 [ImageEditorSession] 暴露，业务方不应直接依赖本类。
 */
@Singleton
internal class ImageSaveCoordinator @Inject constructor(
    private val mediaRepository: MediaRepository,
) {

    private val _saveProgress = MutableStateFlow(0f)
    val saveProgress: Flow<Float> = _saveProgress.asStateFlow()

    /**
     * 保存位图；成功返回 [SaveResult]，失败返回 null。
     *
     * PNG 编码是纯 CPU 工作，大图可达数百毫秒：统一在 [Dispatchers.Default] 上执行；
     * 编码结果直接流式写入 [targetFile]，编码完成后由 data 层接管文件。
     * 取消时删除尚未交接的临时文件。
     */
    suspend fun save(bitmap: Bitmap, targetFile: File): SaveResult? =
        withContext(Dispatchers.Default) {
            try {
                saveInternal(bitmap.width, bitmap.height, targetFile) { file ->
                    file.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            } catch (e: CancellationException) {
                targetFile.delete()
                throw e
            }
        }

    /**
     * 核心保存流程（纯 JVM 可测，不依赖 android.graphics.Bitmap）：
     * - 尺寸非法（宽或高 ≤ 1）拒绝；
     * - 编码失败（[encode] 返回 false）拒绝并删除临时文件；
     * - 落盘结果 uri 非空才算成功，失败时删除临时文件。
     *
     * internal：供同模块单测直接验证业务规则，测试用 lambda 模拟编码结果。
     */
    internal suspend fun saveInternal(
        width: Int,
        height: Int,
        targetFile: File,
        encode: (File) -> Boolean,
    ): SaveResult? {
        _saveProgress.value = 0f
        return try {
            if (width <= 1 || height <= 1) return null
            targetFile.parentFile?.mkdirs()
            if (!encode(targetFile)) {
                targetFile.delete()
                return null
            }
            _saveProgress.value = 0.6f
            val result = mediaRepository.saveImageFileToAlbum(targetFile.absolutePath)
            if (result.success && result.uri.isNotBlank()) {
                SaveResult(result.path, result.uri)
            } else {
                targetFile.delete()
                null
            }
        } finally {
            _saveProgress.value = 1f
        }
    }
}
