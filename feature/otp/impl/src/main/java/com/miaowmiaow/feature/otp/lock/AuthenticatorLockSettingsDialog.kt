package com.miaowmiaow.feature.otp.lock

import androidx.biometric.AuthenticationResult
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.feature.otp.impl.R

/**
 * 生物识别锁开关弹窗。
 *
 * 开启与关闭都要求先认证成功（设备已无可用认证方式时允许直接关闭，避免锁死）。
 * **关闭必须单独验证**：列表页不再加锁，否则任何人打开验证器就能一键解除导出保护。
 */
@Composable
internal fun AuthenticatorLockSettingsDialog(
    onDismiss: () -> Unit,
    viewModel: AuthenticatorLockSettingsViewModel = hiltViewModel(),
) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    val canAuthenticate = remember { viewModel.canAuthenticate() }
    // 在组合期取字符串：回调里读 LocalContext 的资源不感知配置变化
    val canceledText = stringResource(R.string.authenticator_lock_canceled)
    val lockoutText = stringResource(R.string.authenticator_lock_lockout)
    val unavailableText = stringResource(R.string.authenticator_lock_unavailable)
    val saveFailedText = stringResource(R.string.authenticator_lock_save_failed)
    var errorText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(saveFailed) {
        if (saveFailed) errorText = saveFailedText
    }
    /** null=无待处理动作；true=开启；false=关闭。 */
    var pendingEnable by remember { mutableStateOf<Boolean?>(null) }

    val launcher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> {
                errorText = null
                when (pendingEnable) {
                    true -> {
                        pendingEnable = null
                        viewModel.enable()
                        onDismiss()
                    }

                    false -> {
                        pendingEnable = null
                        viewModel.disable()
                    }

                    null -> Unit
                }
            }

            is AuthenticationResult.Error -> {
                pendingEnable = null
                errorText = authErrorMessage(
                    errorCode = result.errorCode,
                    errString = result.errString,
                    canceledText = canceledText,
                    lockoutText = lockoutText,
                    unavailableText = unavailableText,
                )
            }

            is AuthenticationResult.CustomFallbackSelected -> pendingEnable = null
        }
    }
    val enableRequest = rememberLockRequest(
        title = stringResource(R.string.authenticator_lock_enable_prompt_title),
        subtitle = stringResource(R.string.authenticator_lock_prompt_subtitle),
        cancelLabel = stringResource(R.string.authenticator_lock_cancel),
    )
    val disableRequest = rememberLockRequest(
        title = stringResource(R.string.authenticator_lock_disable_prompt_title),
        subtitle = stringResource(R.string.authenticator_lock_disable_prompt_subtitle),
        cancelLabel = stringResource(R.string.authenticator_lock_cancel),
    )

    LockSettingsAlertDialog(
        enabled = enabled,
        canAuthenticate = canAuthenticate,
        errorText = errorText,
        onToggle = { checked ->
            errorText = null
            when {
                checked && !canAuthenticate -> errorText = unavailableText

                checked -> {
                    pendingEnable = true
                    launcher.launch(enableRequest)
                }

                // 设备已没有任何认证方式时直接关：否则删掉锁屏密码的用户永远关不掉导出锁
                !canAuthenticate -> viewModel.disable()

                else -> {
                    // 列表页不再加锁，关闭锁必须再认证一次，否则任何人可以一键解除导出保护
                    pendingEnable = false
                    launcher.launch(disableRequest)
                }
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun LockSettingsAlertDialog(
    enabled: Boolean?,
    canAuthenticate: Boolean,
    errorText: String?,
    onToggle: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.authenticator_lock_settings_title)) },
        text = {
            LockSettingsBody(
                enabled = enabled,
                canAuthenticate = canAuthenticate,
                errorText = errorText,
                onToggle = onToggle,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.authenticator_lock_close))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LockSettingsBody(
    enabled: Boolean?,
    canAuthenticate: Boolean,
    errorText: String?,
    onToggle: (Boolean) -> Unit,
) {
    Column {
        Text(
            text = stringResource(R.string.authenticator_lock_settings_description),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.authenticator_lock_settings_label),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            // 开关值未读出前不可操作；已有锁但设备能力丢失时仍允许关闭，避免锁死
            Switch(
                checked = enabled == true,
                enabled = enabled != null && (enabled || canAuthenticate),
                onCheckedChange = onToggle,
            )
        }
        if (!canAuthenticate) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.authenticator_lock_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        errorText?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
