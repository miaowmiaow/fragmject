package com.example.fragmject.feature.picture.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.core.image.editor.components.ImageEditorMode

/** 工具栏项：名称 + 图标，顺序即 [EditorToolRow] 里的 index 语义。 */
private val TOOLS: List<Pair<String, ImageVector>> = listOf(
    "涂鸦" to Icons.Filled.Create,
    "贴纸" to Icons.Filled.EmojiEmotions,
    "文字" to Icons.Filled.TextFields,
    "裁剪" to Icons.Filled.Crop,
    "马赛克" to Icons.Filled.GridOn,
)

/** 工具下标：与 [TOOLS] 顺序一致。文字与裁剪是一次性动作，不占选中态。 */
private const val TOOL_GRAFFITI = 0
private const val TOOL_STICKER = 1
private const val TOOL_TEXT = 2
private const val TOOL_CROP = 3
private const val TOOL_MOSAIC = 4

/**
 * 底部工具栏：五个工具按钮。
 *
 * 点击语义：再次点击当前工具 = 收起；否则切换到该工具并收起其它附加栏。
 * 贴纸/文字/裁剪这三项需要外部配合（拉起图库、弹面板、开子页），故通过回调上抛。
 *
 * 选中态与 mode 的同步由 [EditorToolbarController] 负责；**文字/裁剪不改变选中态**，
 * 它们只是动作，关闭子流程后仍停留在进入前的工具上。
 */
@Composable
internal fun EditorToolRow(
    controller: EditorToolbarController,
    onRequestSticker: () -> Unit,
    onRequestText: () -> Unit,
    onRequestClip: () -> Unit,
) {
    fun onToolClick(index: Int) {
        when (index) {
            TOOL_GRAFFITI -> controller.toggle(
                index = TOOL_GRAFFITI,
                mode = ImageEditorMode.GRAFFITI,
                colorBar = true,
            )

            TOOL_STICKER -> {
                val wasSelected = controller.selectedToolIndex == TOOL_STICKER
                controller.toggle(index = TOOL_STICKER, mode = ImageEditorMode.STICKER)
                if (!wasSelected) onRequestSticker()
            }

            TOOL_TEXT -> onRequestText()

            TOOL_CROP -> onRequestClip()

            TOOL_MOSAIC -> controller.toggle(
                index = TOOL_MOSAIC,
                mode = ImageEditorMode.MOSAIC,
                mosaicUndo = true,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TOOLS.forEachIndexed { index, [name, icon] ->
            val isSelected = index == controller.selectedToolIndex
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { onToolClick(index) }
            ) {
                Icon(
                    icon,
                    contentDescription = name,
                    tint = if (isSelected) AppColors.blue else AppColors.editorOnBackground,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    name,
                    color = if (isSelected) AppColors.blue else AppColors.editorOnBackground,
                    fontSize = 11.sp
                )
            }
        }
    }
}
