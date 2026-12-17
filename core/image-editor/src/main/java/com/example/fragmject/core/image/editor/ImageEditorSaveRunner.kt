package com.example.fragmject.core.image.editor

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 保存管线：防重复、状态与异常收敛、合成离主线程。
 *
 * 从原 `feature` 侧 ViewModel 平移而来，只保留与平台无关的编排：
 * 位图怎么合成由调用方给 `produce` 的 lambda 决定，落盘由构造时传入的
 * [persistBitmap] 负责，ViewModel 不再持有 `Bitmap`。
 *
 * 两条约定：
 * 1. **同一时刻只允许一次保存**：`isSaving` 在 `launch` 之前同步置位，连点直接被丢弃；
 * 2. **取消不算失败**：`CancellationException` 必须原样抛回，不能降级成 `onError`，
 *    否则页面退出时的正常取消会弹「保存失败」。
 *
 * 合成放在 [Dispatchers.Default]：全尺寸位图分配 + 图层绘制是纯 CPU 工作，
 * 大图可达上百毫秒，留在主线程足以掉帧甚至 ANR。
 */
internal class ImageEditorSaveRunner(
    private val scope: CoroutineScope,
    private val persistBitmap: suspend (Bitmap) -> SaveResult?,
) {

    var isSaving by mutableStateOf(false)
        private set

    /**
     * 执行一次保存；[saveAction] 返回 null 表示失败。
     *
     * [saveAction] 由调用方提供完整动作（例如 `saveBitmap { editorState.saveBitmap() }`），
     * JVM 单测可以用任意挂起 lambda 覆盖成功、失败、异常与取消，无需构造 `Bitmap`。
     */
    @Suppress("SwallowedException") // 异常统一转成 onError 交给 UI 提示，无需额外日志
    fun save(
        saveAction: suspend () -> SaveResult?,
        onSuccess: (SaveResult) -> Unit,
        onError: () -> Unit,
    ) {
        if (isSaving) return
        isSaving = true
        scope.launch {
            try {
                val result = saveAction()
                if (result != null) onSuccess(result) else onError()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onError()
            } finally {
                isSaving = false
            }
        }
    }

    /** 合成位图并交给 [persistBitmap] 落盘；整段都在 [Dispatchers.Default] 上执行。 */
    suspend fun saveBitmap(produce: () -> Bitmap?): SaveResult? =
        withContext(Dispatchers.Default) {
            produce()?.let { persistBitmap(it) }
        }
}
