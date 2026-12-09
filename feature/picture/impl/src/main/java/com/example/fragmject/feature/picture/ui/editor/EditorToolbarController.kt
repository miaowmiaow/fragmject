package com.example.fragmject.feature.picture.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.fragmject.core.image.editor.components.ImageEditorMode
import com.example.fragmject.core.image.editor.components.ImageEditorState

/**
 * 底部工具栏的本地 UI 状态：当前选中工具、颜色栏与马赛克撤销入口的显隐。
 *
 * ============================ 选中态与编辑模式必须同步 ============================
 * [ImageEditorState] 的涂鸦/马赛克层是按 mode 开关的：**按钮未选中但 mode 仍是 GRAFFITI**
 * 就会出现「按钮没亮却还能画」的分叉。因此「选中哪个工具」与 `setMode` 只在这里成对发生：
 * - [toggle]：0/1/4 三种模式统一入口；
 * - [reset]：回到无选中，同时把 mode 归位到 STICKER（等价于「不绘制」）。
 *
 * 文字 / 裁剪是一次性动作，不占用选中态，子流程结束回到进入前的工具（见 `EditorToolRow`）。
 *
 * 构造参数用 `setMode` 回调而不是 [ImageEditorState]，是为了让 JVM 单测能直接断言模式序列。
 */
@Stable
internal class EditorToolbarController(
    private val setMode: (ImageEditorMode) -> Unit,
) {
    var selectedToolIndex by mutableIntStateOf(NO_TOOL)
        private set
    var showColorBar by mutableStateOf(false)
        private set
    var showMosaicUndo by mutableStateOf(false)
        private set

    /** 切换 0/1/4 三种模式；重复点击同一工具回到无选中（STICKER）。 */
    fun toggle(
        index: Int,
        mode: ImageEditorMode,
        colorBar: Boolean = false,
        mosaicUndo: Boolean = false,
    ) {
        if (selectedToolIndex == index) {
            reset()
            return
        }
        selectedToolIndex = index
        showColorBar = colorBar
        showMosaicUndo = mosaicUndo
        setMode(mode)
    }

    /**
     * 回到无选中：模式归位到 [ImageEditorMode.STICKER]。
     *
     * 「没有工具高亮」等价于「不绘制」——否则涂鸦/马赛克层仍是 enabled，点击画布会继续落笔。
     */
    fun reset() {
        selectedToolIndex = NO_TOOL
        showColorBar = false
        showMosaicUndo = false
        setMode(ImageEditorMode.STICKER)
    }

    companion object {
        const val NO_TOOL = -1
    }
}

@Composable
internal fun rememberEditorToolbarController(editorState: ImageEditorState): EditorToolbarController =
    remember(editorState) { EditorToolbarController(editorState::setMode) }
