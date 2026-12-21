package com.example.fragmject.feature.picture.ui.selector

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.feature.picture.impl.R
import com.example.fragmject.feature.picture.ui.editor.PictureBackButton
import com.example.fragmject.feature.picture.ui.editor.PictureTopBar

/** 预览页顶栏：返回、页码、以及选图流程才出现的「完成」。 */
@Composable
internal fun PreviewTopBar(
    page: Int,
    total: Int,
    showConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    PictureTopBar(insets = WindowInsets.statusBars) {
        PictureBackButton(onClick = onDismiss)
        Text(
            "${page + 1}/$total",
            color = AppColors.editorOnBackground,
            fontSize = 16.sp,
        )
        // 「完成」是选图流程的确认动作；纯看图靠返回箭头关闭，不再显示
        if (showConfirm) {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.picture_done), color = AppColors.editorOnBackground, fontSize = 16.sp)
            }
        }
    }
}
