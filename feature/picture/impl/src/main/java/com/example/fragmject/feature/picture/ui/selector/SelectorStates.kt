package com.example.fragmject.feature.picture.ui.selector

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fragmject.core.designsystem.AppColors
import com.example.fragmject.feature.picture.impl.R
import com.example.fragmject.feature.picture.ui.editor.PictureBackButton

/** 相册查询失败：给出重试入口。 */
@Composable
internal fun SelectorErrorState(onRetry: () -> Unit) {
    SelectorMessageState(
        title = "相册加载失败",
        description = stringResource(R.string.picture_permission_denied_retry),
        actionText = stringResource(R.string.picture_retry),
        onAction = onRetry,
    )
}

/** 未授予存储权限：引导用户重新发起系统授权。 */
@Composable
internal fun SelectorPermissionState(
    onDismiss: () -> Unit,
    onRequestPermission: () -> Unit,
) {
    SelectorMessageState(
        title = "需要访问您的相册",
        description = "请授予存储权限以浏览照片",
        actionText = stringResource(R.string.picture_grant_permission),
        onAction = onRequestPermission,
        leading = { PictureBackButton(onClick = onDismiss) },
    )
}

@Composable
private fun SelectorMessageState(
    title: String,
    description: String,
    actionText: String,
    onAction: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.editorBackground)
            .windowInsetsPadding(WindowInsets.systemBars),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        leading?.invoke()
        Text(
            title,
            color = AppColors.editorOnBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onAction) {
            Text(actionText)
        }
    }
}
