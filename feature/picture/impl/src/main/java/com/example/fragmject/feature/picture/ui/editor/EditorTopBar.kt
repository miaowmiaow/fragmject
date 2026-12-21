package com.example.fragmject.feature.picture.ui.editor

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.feature.picture.impl.R

/** 编辑器顶栏：返回 + 保存。 */
@Composable
internal fun EditorTopBar(
    modifier: Modifier = Modifier,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    PictureTopBar(insets = WindowInsets.statusBars, modifier = modifier) {
        PictureBackButton(onClick = onDismiss)
        TextButton(
            onClick = onSave,
            enabled = !isSaving,
        ) {
            Text(stringResource(R.string.picture_done), color = AppColors.editorOnBackground, fontSize = 16.sp)
        }
    }
}
