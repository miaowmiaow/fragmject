package com.example.fragmject.feature.authenticator.ui.list

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.authenticator.components.AppBarTextAction
import com.example.fragmject.feature.authenticator.components.AuthenticatorAppBar
import com.example.fragmject.feature.authenticator.impl.R
import com.example.fragmject.feature.authenticator.lock.AuthenticatorLockSettingsDialog

/**
 * 列表页顶栏：导出入口 + 生物识别锁设置。
 *
 * 单独成文件有两个原因：`AuthenticatorScreen.kt` 已接近架构守卫的 500 行上限；
 * 弹窗状态也应收在顶栏里，而不是继续堆进主内容（后者已接近 detekt 的 80 行阈值）。
 */
@Composable
internal fun AuthenticatorTopBar(
    onBackClick: () -> Unit,
    onTransferClick: () -> Unit,
) {
    var showLockSettings by remember { mutableStateOf(false) }
    AuthenticatorAppBar(
        title = stringResource(R.string.authenticator_title),
        onBackClick = onBackClick,
        actions = {
            IconButton(onClick = { showLockSettings = true }) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = stringResource(R.string.authenticator_lock_settings_title),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            AppBarTextAction(
                text = stringResource(R.string.authenticator_export),
                onClick = onTransferClick,
            )
        },
    )
    if (showLockSettings) {
        AuthenticatorLockSettingsDialog(onDismiss = { showLockSettings = false })
    }
}
