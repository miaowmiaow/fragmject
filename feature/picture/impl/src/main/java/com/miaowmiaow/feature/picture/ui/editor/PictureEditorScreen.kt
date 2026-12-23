package com.miaowmiaow.feature.picture.ui.editor

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.miaowmiaow.core.ui.utils.needsLegacyStoragePermission
import com.miaowmiaow.core.designsystem.AppColors
import com.miaowmiaow.feature.picture.impl.R
import com.miaowmiaow.core.image.editor.ImageEditorSession
import com.miaowmiaow.core.image.editor.components.ImageEditorCanvas
import com.miaowmiaow.core.image.editor.components.layer.OnStickerClickListener
import com.miaowmiaow.core.image.editor.model.StickerAttrs
import com.miaowmiaow.core.image.editor.rememberImageEditorSession

@Composable
fun PictureEditorScreen(
    bitmapPath: String? = null,
    bitmapUri: Uri? = null,
    onFinish: (path: String, uri: Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    // 观察器、事件、保存管线、释放时机都在 core:image-editor 的会话里；
    // 本页面只保留产品外壳（工具栏、文案、Toast、导航）。
    val session = rememberImageEditorSession()
    val context = LocalContext.current
    val isSaving = session.isSaving
    val toolbar = rememberEditorToolbarController(session.editorState)

    // 子界面状态：文字面板是否展开；非空表示正在编辑已有点击的文字贴纸
    var showTextSheet by remember { mutableStateOf(false) }
    var textEditingAttrs by remember { mutableStateOf<StickerAttrs?>(null) }

    // 点击文字贴纸 → 重新打开文字面板（预填原文字）。
    // 点击时引擎会移除旧贴纸，取消编辑由 onDismiss 原样放回，确认编辑则用新内容替换。
    val textStickerListener = remember {
        object : OnStickerClickListener {
            override fun onClick(attrs: StickerAttrs) {
                textEditingAttrs = attrs
                showTextSheet = true
            }
        }
    }

    // 贴纸选择器：从系统图库选取贴纸图片
    val stickerLauncher = rememberStickerPickerLauncher(session, toolbar)

    // API ≤28 保存到公共相册需要写存储权限；待执行的保存用 rememberSaveable 跨重建保留
    var pendingSaveAfterPermission by rememberSaveable { mutableStateOf(false) }
    val permissionDeniedText = stringResource(R.string.picture_save_permission_denied)
    val saveEditor: () -> Unit = {
        if (!isSaving) {
            session.saveEditor(
                onSuccess = { result -> onFinish(result.path, result.uri.toUri()) },
                onError = {
                    Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
    val savePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val shouldSave = pendingSaveAfterPermission
        pendingSaveAfterPermission = false
        if (granted && shouldSave) {
            saveEditor()
        } else if (shouldSave) {
            Toast.makeText(context, permissionDeniedText, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(bitmapPath, bitmapUri) {
        session.setSource(bitmapPath, bitmapUri)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.editorBackground)
    ) {
        // 编辑画布
        ImageEditorCanvas(state = session.editorState)

        // 顶部栏
        EditorTopBar(
            modifier = Modifier.align(Alignment.TopCenter),
            isSaving = isSaving,
            onDismiss = onDismiss,
            onSave = {
                if (!isSaving) {
                    if (needsLegacyStoragePermission(context)) {
                        pendingSaveAfterPermission = true
                        savePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        saveEditor()
                    }
                }
            },
        )

        // 底部工具栏
        EditorBottomBar(
            modifier = Modifier.align(Alignment.BottomCenter),
            controller = toolbar,
            editorState = session.editorState,
            onRequestSticker = { stickerLauncher.launch("image/*") },
            onRequestText = {
                textEditingAttrs = null
                showTextSheet = true
            },
            onRequestClip = session::requestClip,
        )

        // 文字编辑面板（新增或点击已有文字后重新编辑）
        if (showTextSheet) {
            PictureTextSheet(
                attrs = textEditingAttrs,
                onFinish = { attrs ->
                    // 编辑已有文字时保留原来的位置/缩放/旋转，只替换文字与位图
                    val previous = textEditingAttrs
                    val result = if (previous == null) attrs else attrs.withTransformFrom(previous)
                    session.editorState.setSticker(result, textStickerListener)
                    textEditingAttrs = null
                    showTextSheet = false
                    // 文字贴纸加入后回到无选中（STICKER）：可拖拽刚加的文字，且不会继续落笔
                    toolbar.reset()
                },
                onDismiss = {
                    // 点击旧文字时引擎已移除它：取消编辑要原样放回，避免「点一下文字就消失」
                    textEditingAttrs?.let { session.editorState.setSticker(it, textStickerListener) }
                    textEditingAttrs = null
                    showTextSheet = false
                }
            )
        }

        // 裁剪子页面
        PictureClipContent(
            session = session,
            onFinish = { path, uri ->
                session.setSource(path, uri)
                session.dismissClip()
            },
            onDismiss = session::dismissClip,
        )

        // 保存 / 合成中遮罩：位图合成与编码都在后台线程，遮罩负责挡住期间的所有手势
        EditorSavingOverlay(
            visible = isSaving || session.isPreparingClip,
            text = if (session.isPreparingClip) "正在准备裁剪..." else "正在保存...",
        )
    }
}

/** 贴纸选择器：解码下沉到编辑会话（引擎 IO 线程），不在 ActivityResult 回调里做主线程解码。 */
@Composable
private fun rememberStickerPickerLauncher(
    session: ImageEditorSession,
    toolbar: EditorToolbarController,
): ManagedActivityResultLauncher<String, Uri?> =
    rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            session.addStickerFromUri(it.toString()) { toolbar.reset() }
        }
    }

/**
 * 文字重新编辑时沿用旧贴纸的位置/缩放/旋转/镜像，只替换位图与文案。
 *
 * 新生成的是默认居中的 attrs，直接用会让编辑后的文字「跳回屏幕中心」。
 */
private fun StickerAttrs.withTransformFrom(source: StickerAttrs): StickerAttrs = StickerAttrs(
    bitmap = bitmap,
    description = description,
    rotation = source.rotation,
    scale = source.scale,
    translateX = source.translateX,
    translateY = source.translateY,
    isFlipped = source.isFlipped,
)
