package com.miaowmiaow.core.image.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.miaowmiaow.core.android.platform.media.getBitmapFromUri
import com.miaowmiaow.core.image.editor.components.ImageClipState
import com.miaowmiaow.core.image.editor.components.ImageEditorState
import com.miaowmiaow.core.image.editor.model.StickerAttrs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 图片编辑会话：**编辑页与裁剪页的唯一入口**。
 *
 * 收敛原先散在 feature 里的引擎级编排，调用方不再需要知道：
 * - 离开页面时要 `release()`（本类在 `DisposableEffect` 里自动做）；
 * - 进裁剪前要合成全尺寸位图、且必须离开主线程（[requestClip] 内部处理）；
 * - 保存要防重复、合成与编码要离开主线程（[ImageEditorSaveRunner] 内部处理）；
 * - 贴纸解码离开主线程（[addStickerFromUri] 内部处理）。
 *
 * 保留给调用方的只剩产品外壳：工具栏、文案、Toast、导航。
 *
 * 生命周期：由 [rememberImageEditorSession] 创建，随组合进出；作用域来自
 * [ImageEditorSessionViewModel]，保存不会因 Activity 重建被取消。
 */
@Stable
class ImageEditorSession internal constructor(
    private val context: Context,
    saveBitmap: suspend (Bitmap) -> SaveResult?,
    private val scope: CoroutineScope,
) {

    /** 编辑画布与工具命令（涂鸦/马赛克/贴纸/撤销）使用的状态。 */
    val editorState = ImageEditorState(context)

    /** 裁剪画布与旋转/重置使用的状态。 */
    val clipState = ImageClipState()

    private val saver = ImageEditorSaveRunner(scope, saveBitmap)

    /** 保存中（防重复点击、遮罩、顶栏置灰）。 */
    val isSaving: Boolean get() = saver.isSaving

    /** 进裁剪前的全尺寸合成中。 */
    var isPreparingClip by mutableStateOf(false)
        private set

    /** 已合成好的裁剪源图；非空表示裁剪子页可见。 */
    var clipSource by mutableStateOf<Bitmap?>(null)
        private set

    private var clipJob: Job? = null
    private var stickerJob: Job? = null

    /** 设置底图（路径与 Uri 二选一）；裁剪回写也走这里。 */
    fun setSource(path: String?, uri: Uri?) {
        editorState.setBitmapPathOrUri(path, uri)
    }

    /**
     * 进入裁剪：后台合成全尺寸位图，期间 [isPreparingClip] 为 true。
     *
     * 合成期间与保存期间都不接受新的裁剪请求（遮罩负责挡手势，这里再兜一层）。
     */
    fun requestClip() {
        if (isPreparingClip || isSaving) return
        isPreparingClip = true
        clipJob = scope.launch {
            try {
                val composed = withContext(Dispatchers.Default) { editorState.saveBitmap() }
                if (composed != null) clipSource = composed
            } finally {
                // 异常 / 取消同样复位，避免遮罩与入口永久卡住
                isPreparingClip = false
            }
        }
    }

    /** 关闭裁剪子页：清空源图引用，释放裁剪态持有的位图。 */
    fun dismissClip() {
        clipSource = null
        clipState.clear()
    }

    /** 保存编辑结果；成功/失败由调用方决定提示与导航。 */
    fun saveEditor(onSuccess: (SaveResult) -> Unit, onError: () -> Unit) {
        saver.save(
            saveAction = { saver.saveBitmap(editorState::saveBitmap) },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    /** 保存裁剪结果；旋转中直接忽略。 */
    fun saveClip(onSuccess: (SaveResult) -> Unit, onError: () -> Unit) {
        if (clipState.isRotating) return
        saver.save(
            saveAction = { saver.saveBitmap(clipState::saveBitmap) },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    /**
     * 从图库选中的 Uri 添加贴纸：在 IO 线程解码完成后直接写入编辑态，
     * [onAdded] 只用于调用方重置工具栏选中态。
     */
    fun addStickerFromUri(uri: String, onAdded: () -> Unit) {
        stickerJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                context.getBitmapFromUri(uri.toUri(), STICKER_TARGET_WIDTH)
            }?.takeIf { it.width > 1 && it.height > 1 }
            if (bitmap != null) {
                editorState.setSticker(StickerAttrs(bitmap))
                onAdded()
            }
        }
    }

    /** 离开组合时调用：取消在途任务、清空位图引用，避免解码/合成协程泄漏。 */
    fun release() {
        clipJob?.cancel()
        clipJob = null
        stickerJob?.cancel()
        stickerJob = null
        isPreparingClip = false
        // 裁剪源图由会话自己合成持有，离开时回收
        clipSource?.takeIf { !it.isRecycled }?.recycle()
        clipSource = null
        clipState.release()
        editorState.release()
    }

    private companion object {
        /** 贴纸解码目标宽度：与原 ViewModel 的默认值保持一致。 */
        const val STICKER_TARGET_WIDTH = 512
    }
}

/**
 * 创建编辑会话：内部通过 [ImageEditorSessionViewModel] 拿到保存能力与跨重建作用域，
 * 并在离开组合时自动调用 [ImageEditorSession.release]。
 *
 * 这是 `core:image-editor` 对编辑页的唯一入口；`ImageEditorCanvas` / `ImageClipCanvas`
 * 仍公开，便于布局放置与截图测试。
 *
 * ============================ 使用约束 ============================
 * 需要宿主提供 `ViewModelStoreOwner`（Hilt 的 `hiltViewModel`）：保存作用域跟随 ViewModel，
 * Activity 重建（如切换深色模式）时不中断在途保存。因此纯 Preview / 截图测试或非 Hilt 宿主
 * **不要**调用本函数——直接使用 `ImageEditorState` + `ImageEditorCanvas`
 * （裁剪用 `ImageClipState` + `ImageClipCanvas`）即可；只有需要加载/保存/裁剪合成时才用会话。
 */
@Composable
fun rememberImageEditorSession(): ImageEditorSession {
    val viewModel: ImageEditorSessionViewModel = hiltViewModel()
    val context = LocalContext.current
    val session = remember(viewModel, context) {
        ImageEditorSession(
            context = context,
            saveBitmap = viewModel.saveBitmap,
            scope = viewModel.sessionScope,
        )
    }
    DisposableEffect(session) {
        onDispose { session.release() }
    }
    return session
}
