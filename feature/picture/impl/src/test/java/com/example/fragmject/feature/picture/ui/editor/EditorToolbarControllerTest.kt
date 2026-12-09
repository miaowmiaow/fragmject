package com.example.fragmject.feature.picture.ui.editor

import com.example.fragmject.core.image.editor.components.ImageEditorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 工具栏选中态与编辑模式的同步契约。
 *
 * 历史 bug：选中贴纸/文字后按钮不再高亮，但 mode 仍是 GRAFFITI/MOSAIC，画布依然能落笔；
 * 裁剪结束后裁剪按钮一直保持选中。这里把「选中态 ⇔ mode」锁死，防止回归。
 */
class EditorToolbarControllerTest {

    private val modes = mutableListOf<ImageEditorMode>()
    private val controller = EditorToolbarController { modes += it }

    @Test
    fun `选择涂鸦后切到贴纸会把模式切回 STICKER`() {
        controller.toggle(TOOL_GRAFFITI, ImageEditorMode.GRAFFITI, colorBar = true)
        assertEquals(ImageEditorMode.GRAFFITI, modes.last())

        controller.toggle(TOOL_STICKER, ImageEditorMode.STICKER)

        assertEquals(TOOL_STICKER, controller.selectedToolIndex)
        assertEquals(ImageEditorMode.STICKER, modes.last())
        assertFalse(controller.showColorBar)
        assertFalse(controller.showMosaicUndo)
    }

    @Test
    fun `再次点击当前工具回到无选中并归位 STICKER`() {
        controller.toggle(TOOL_MOSAIC, ImageEditorMode.MOSAIC, mosaicUndo = true)

        controller.toggle(TOOL_MOSAIC, ImageEditorMode.MOSAIC, mosaicUndo = true)

        assertEquals(EditorToolbarController.NO_TOOL, controller.selectedToolIndex)
        assertEquals(ImageEditorMode.STICKER, modes.last())
        assertFalse(controller.showMosaicUndo)
    }

    @Test
    fun `reset 清空选中与附加栏并归位 STICKER`() {
        controller.toggle(TOOL_GRAFFITI, ImageEditorMode.GRAFFITI, colorBar = true)

        controller.reset()

        assertEquals(EditorToolbarController.NO_TOOL, controller.selectedToolIndex)
        assertEquals(ImageEditorMode.STICKER, modes.last())
        assertFalse(controller.showColorBar)
        assertFalse(controller.showMosaicUndo)
    }

    private companion object {
        const val TOOL_GRAFFITI = 0
        const val TOOL_STICKER = 1
        const val TOOL_MOSAIC = 4
    }
}
