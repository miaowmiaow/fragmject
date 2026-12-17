package com.example.fragmject.core.image.editor

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import java.io.File
import javax.inject.Inject

/**
 * 编辑会话的宿主 ViewModel：提供保存能力与**能跨 Activity 重建**的作用域。
 *
 * 为什么需要它：保存/合成都必须离开组合作用域。若用 `rememberCoroutineScope()`，
 * 切换深色模式等导致 Activity 重建的配置变化会直接取消在途保存；`viewModelScope`
 * 会跟随 ViewModel 存活，行为与改造前一致。
 *
 * 该 ViewModel 只由 [rememberImageEditorSession] 使用，业务方不应直接依赖。
 */
@HiltViewModel
internal class ImageEditorSessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saveCoordinator: ImageSaveCoordinator,
) : ViewModel() {

    internal val sessionScope: CoroutineScope get() = viewModelScope

    /** 把合成好的位图交给保存协调器落盘（含临时文件创建）。 */
    internal val saveBitmap: suspend (Bitmap) -> SaveResult? = { bitmap ->
        saveCoordinator.save(
            bitmap,
            File(context.cacheDir, "editor_${System.nanoTime()}.png"),
        )
    }
}
