package com.miaowmiaow.feature.picture.ui.editor

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import com.miaowmiaow.core.designsystem.icons.LocalIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.miaowmiaow.core.ui.utils.needsLegacyStoragePermission
import com.miaowmiaow.core.designsystem.AppColors
import com.miaowmiaow.core.image.editor.ImageEditorSession
import com.miaowmiaow.core.image.editor.components.ImageClipCanvas
import com.miaowmiaow.feature.picture.impl.R
import kotlinx.coroutines.launch

@Composable
fun PictureClipContent(
    session: ImageEditorSession,
    onFinish: (path: String, uri: Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val bitmap = session.clipSource ?: return
    val clipState = session.clipState
    val isSaving = session.isSaving
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBusy = isSaving || clipState.isRotating
    LaunchedEffect(bitmap) {
        clipState.setBitmap(bitmap)
    }
    val permissionDeniedText = stringResource(R.string.picture_save_permission_denied)
    var pendingSaveAfterPermission by rememberSaveable { mutableStateOf(false) }
    val saveClip: () -> Unit = {
        if (!isSaving && !clipState.isRotating) {
            if (!clipState.isBitmapReady) {
                Toast.makeText(context, "图片加载失败，请重试", Toast.LENGTH_SHORT).show()
            } else {
                // 裁剪合成（整块区域重绘）由会话切到后台执行，不在点击回调（主线程）里做
                session.saveClip(
                    onSuccess = { result -> onFinish(result.path, result.uri.toUri()) },
                    onError = {
                        Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }
    val savePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val shouldSave = pendingSaveAfterPermission
        pendingSaveAfterPermission = false
        if (granted && shouldSave) {
            saveClip()
        } else if (shouldSave) {
            Toast.makeText(context, permissionDeniedText, Toast.LENGTH_SHORT).show()
        }
    }
    val onConfirm: () -> Unit = {
        if (!isSaving && !clipState.isRotating) {
            if (needsLegacyStoragePermission(context)) {
                pendingSaveAfterPermission = true
                savePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveClip()
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.editorBackground)
    ) {
        // 裁剪画布
        ImageClipCanvas(
            state = clipState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 90.dp, bottom = 140.dp)
        )
        ClipTopBar(
            isBusy = isBusy,
            onDismiss = onDismiss,
            onRotate = { scope.launch { clipState.rotate() } },
            onReset = { clipState.reset() },
            onConfirm = onConfirm,
        )
        ClipBottomHint()
        // 保存（含裁剪合成 + PNG 编码）全程在后台线程，遮罩必须真正拦截手势
        EditorSavingOverlay(
            visible = isBusy,
            text = if (clipState.isRotating) "正在旋转..." else "正在保存...",
        )
    }
}

/** 顶部工具栏：取消 / 旋转 / 重置 / 确定。 */
@Composable
private fun BoxScope.ClipTopBar(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onRotate: () -> Unit,
    onReset: () -> Unit,
    onConfirm: () -> Unit,
) {
    PictureTopBar(
        insets = WindowInsets.systemBars,
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.picture_cancel), color = AppColors.editorOnBackground, fontSize = 16.sp)
        }
        Row {
            IconButton(onClick = onRotate, enabled = !isBusy) {
                Icon(
                    LocalIcons.RotateRight,
                    contentDescription = stringResource(R.string.picture_rotate),
                    tint = AppColors.editorOnBackground
                )
            }
            IconButton(onClick = onReset, enabled = !isBusy) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.picture_reset),
                    tint = AppColors.editorOnBackground
                )
            }
        }
        TextButton(
            onClick = onConfirm,
            enabled = !isBusy
        ) {
            Text(stringResource(R.string.picture_confirm), color = AppColors.editorOnBackground, fontSize = 16.sp)
        }
    }
}

/** 底部操作提示。 */
@Composable
private fun BoxScope.ClipBottomHint() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.editorBackground.copy(alpha = 0.6f))
            .windowInsetsPadding(WindowInsets.systemBars)
            .align(Alignment.BottomCenter)
    ) {
        Text(
            "拖动边框调整裁剪区域",
            modifier = Modifier.padding(16.dp),
            color = AppColors.editorOnBackground.copy(alpha = 0.6f),
            fontSize = 13.sp
        )
    }
}
