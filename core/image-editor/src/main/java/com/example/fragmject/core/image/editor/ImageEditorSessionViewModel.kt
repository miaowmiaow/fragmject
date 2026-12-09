package com.example.fragmject.core.image.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject

/**
 * 编辑会话的宿主 ViewModel：只提供引擎与**能跨 Activity 重建**的作用域。
 *
 * 为什么需要它：保存/合成都必须离开组合作用域。若用 `rememberCoroutineScope()`，
 * 切换深色模式等导致 Activity 重建的配置变化会直接取消在途保存；`viewModelScope`
 * 会跟随 ViewModel 存活，行为与改造前一致。
 *
 * 该 ViewModel 只由 [rememberImageEditorSession] 使用，业务方不应直接依赖。
 */
@HiltViewModel
internal class ImageEditorSessionViewModel @Inject constructor(
    val engine: ImageEditorEngine,
) : ViewModel() {

    internal val sessionScope: CoroutineScope get() = viewModelScope
}
