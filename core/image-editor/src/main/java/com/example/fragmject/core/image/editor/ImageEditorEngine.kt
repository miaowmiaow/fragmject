package com.example.fragmject.core.image.editor

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.example.fragmject.core.android.platform.media.getBitmapFromPath
import com.example.fragmject.core.android.platform.media.getBitmapFromUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 图片保存结果：[path] 为缓存文件路径，[uri] 为相册 uri（url）。
 */
data class SaveResult(val path: String, val uri: String)

/**
 * 图片编辑引擎：模块内部的「位图加载 + 编辑保存」能力。
 *
 * 不对外暴露：UI 入口是 [ImageEditorSession]；本接口只用于同模块测试注入替身
 * （`Bitmap` 无法在 JVM 单测中构造，具体实现依赖 `Context` 与平台解码）。
 */
internal interface ImageEditorEngine {

    /** 保存进度 0f~1f，供 UI 显示「保存中」。 */
    val saveProgress: Flow<Float>

    /**
     * 按来源加载位图（path 与 uri 二选一，优先 path），在 IO 线程解码。
     * 解码失败或尺寸 ≤ 1 的位图一律视为无效，返回 null。
     */
    suspend fun loadBitmap(path: String?, uri: String?, targetWidth: Int = 0): Bitmap?

    /** 保存位图；成功返回 [SaveResult]，失败返回 null。 */
    suspend fun save(bitmap: Bitmap): SaveResult?
}

/**
 * 默认实现：解码走 android-platform，落盘走 [ImageSaveCoordinator]。
 *
 * [ImageEditorSession] 通过本接口加载/保存位图，不直接接触平台解码
 * （android-platform）或数据实现（data-repository）的任何类型。
 */
@Singleton
internal class DefaultImageEditorEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saveCoordinator: ImageSaveCoordinator,
) : ImageEditorEngine {

    override val saveProgress: Flow<Float> = saveCoordinator.saveProgress

    override suspend fun loadBitmap(path: String?, uri: String?, targetWidth: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val bitmap = when {
                path != null -> context.getBitmapFromPath(path, targetWidth)
                uri != null -> context.getBitmapFromUri(uri.toUri(), targetWidth)
                else -> null
            }
            bitmap?.takeIf { it.width > 1 && it.height > 1 }
        }

    override suspend fun save(bitmap: Bitmap): SaveResult? =
        saveCoordinator.save(
            bitmap,
            File(context.cacheDir, "editor_${System.nanoTime()}.png"),
        )
}
