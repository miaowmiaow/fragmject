package com.miaowmiaow.feature.article.ui.web

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.miaowmiaow.core.ui.components.StandardDialog
import androidx.compose.ui.res.stringResource
import com.miaowmiaow.feature.article.impl.R
import kotlinx.coroutines.flow.Flow

@Composable
fun rememberWebMediaController(): WebMediaController =
    remember { WebMediaController() }

/**
 * 渲染 WebView 媒体交互相关的对话框与 Toast。
 *
 * 实际图片保存编排通过 [onSaveImage] 交给 ViewModel，
 * 保存结果经 [effects] 一次性回传，本组件只负责对话框状态、旧版本存储权限申请与 Toast 反馈。
 */
@Composable
fun WebMediaDialogs(
    controller: WebMediaController,
    effects: Flow<WebUiEffect>,
    onSaveImage: (String?) -> Unit,
) {
    val context = LocalContext.current
    // 在组合期解析，避免在事件回调里用 LocalContext 读资源（配置变化时可能拿到旧值）
    val saveSuccessText = stringResource(R.string.article_save_image_success)
    val saveFailedText = stringResource(R.string.article_save_image_failure)
    val permissionDeniedText = stringResource(R.string.article_save_image_permission_denied)
    // 等待存储权限授权的图片 URI（仅 API ≤28 会用到）
    var pendingExtra by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(effects) {
        effects.collect { effect ->
            when (effect) {
                is WebUiEffect.ImageSaveFinished -> {
                    Toast.makeText(
                        context,
                        if (effect.success) saveSuccessText else saveFailedText,
                        Toast.LENGTH_SHORT
                    ).show()
                    controller.dismissImageDialog()
                }
            }
        }
    }

    val save = { extra: String ->
        onSaveImage(extra)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val extra = pendingExtra
        pendingExtra = null
        if (granted && extra != null) {
            save(extra)
        } else {
            Toast.makeText(
                context,
                permissionDeniedText,
                Toast.LENGTH_SHORT,
            ).show()
            controller.dismissImageDialog()
        }
    }

    // 图片保存确认
    StandardDialog(
        show = controller.showImageDialog,
        title = stringResource(R.string.article_dialog_hint),
        text = stringResource(R.string.article_save_image_confirm),
        onConfirm = {
            val extra = controller.imageExtra
            if (extra != null) {
                if (needsLegacyStoragePermission(context)) {
                    pendingExtra = extra
                    permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    save(extra)
                }
            }
        },
        onDismiss = { controller.dismissImageDialog() },
    )
}

/**
 * API ≤28 把图片复制到公共相册需要 `WRITE_EXTERNAL_STORAGE`（manifest 上 `maxSdkVersion=28`）；
 * Android 10 起走 MediaStore，不再需要该权限。
 */
@Suppress("DEPRECATION")
private fun needsLegacyStoragePermission(context: Context): Boolean =
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) != PackageManager.PERMISSION_GRANTED
