package com.miaowmiaow.feature.otp.lock

import androidx.activity.compose.LocalActivity
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import com.miaowmiaow.core.designsystem.icons.LocalIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.feature.otp.components.AuthenticatorAppBar
import com.miaowmiaow.feature.otp.impl.R

/**
 * 导出流程的生物识别锁闸门：未通过认证时不组合被保护内容。
 *
 * 只在 `AuthenticatorNavContentContributor` 给「转移 / 导出二维码」两个路由各包一层，
 * 列表与添加不锁（日常看验证码不做二次验证）。详情弹窗因此不再展示 seed，
 * 否则会绕过导出锁。
 *
 * 与 `SecureWindowEffect` 同类，这是 UI 层的平台交互（需要 Activity 承载系统弹窗），
 * 不下沉 core 端口；需要跨模块复用的只有「开关」这一持久化状态。
 */
@Composable
internal fun AuthenticatorLockGate(
    viewModel: AuthenticatorLockViewModel = hiltViewModel(),
    content: @Composable (canRender: () -> Boolean) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 锁的宽限由 Activity 前后台决定；导航 entry 的 PAUSE/STOP 只控制渲染。
    val lifecycleOwner = LocalActivity.current as? LifecycleOwner ?: LocalLifecycleOwner.current
    val onNavigateUp = LocalOnNavigateUp.current
    // 在组合期取字符串而不是在回调里读 context：LocalContext 读资源不感知配置变化
    val canceledText = stringResource(R.string.authenticator_lock_canceled)
    val lockoutText = stringResource(R.string.authenticator_lock_lockout)
    val unavailableText = stringResource(R.string.authenticator_lock_screen_unavailable)
    var errorText by remember { mutableStateOf<String?>(null) }
    var autoPrompted by remember { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        viewModel.onGateAttached()
        onDispose { viewModel.onGateDetached() }
    }
    ObserveLockLifecycle(lifecycleOwner, viewModel)

    val launcher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> {
                errorText = null
                viewModel.onAuthSucceeded()
            }

            is AuthenticationResult.Error -> {
                errorText = authErrorMessage(
                    errorCode = result.errorCode,
                    errString = result.errString,
                    canceledText = canceledText,
                    lockoutText = lockoutText,
                    unavailableText = unavailableText,
                )
                if (isAuthenticatorUnavailable(result.errorCode)) viewModel.onAuthenticatorUnavailable()
            }

            is AuthenticationResult.CustomFallbackSelected -> Unit
        }
    }
    val request = rememberLockRequest(
        title = stringResource(R.string.authenticator_lock_prompt_title),
        subtitle = stringResource(R.string.authenticator_lock_prompt_subtitle),
        cancelLabel = stringResource(R.string.authenticator_lock_cancel),
    )
    val triggerAuth = {
        errorText = null
        autoPrompted = true
        launcher.launch(request)
    }

    // 每次进入锁定态自动弹一次；取消/失败后改用锁屏上的按钮，不无限重试。
    // 退后台时状态变 Locked，launcher 内部会在宿主非 STARTED 时挂起请求，回到前台再弹。
    LaunchedEffect(state) {
        val current = state
        if (current is AuthenticatorLockGateState.Locked && current.canAuthenticate) {
            if (!autoPrompted) triggerAuth()
        } else {
            autoPrompted = false
        }
    }

    when (val current = state) {
        AuthenticatorLockGateState.Loading -> LockLoading(onNavigateUp)
        AuthenticatorLockGateState.Unlocked -> content(viewModel::canRenderExport)
        is AuthenticatorLockGateState.Locked -> AuthenticatorLockScreen(
            canAuthenticate = current.canAuthenticate,
            errorText = errorText,
            onUnlock = triggerAuth,
            onRefreshCapability = {
                errorText = null
                viewModel.refreshCapability()
            },
            onDisableLock = viewModel::disableLock,
            onNavigateUp = onNavigateUp,
        )
    }
}

/** 退后台开始计时锁定；回到前台取消待锁定并重新探测设备能力。 */
@Composable
private fun ObserveLockLifecycle(
    lifecycleOwner: LifecycleOwner,
    viewModel: AuthenticatorLockViewModel,
) {
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                Lifecycle.Event.ON_START -> {
                    viewModel.onAppForeground()
                    viewModel.refreshCapability()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * 锁屏。
 *
 * 设备没有任何可用认证方式时不能只给「重试」：那样删掉锁屏密码的用户会被永久挡在门外，
 * 因此额外提供「关闭生物识别锁」（二次确认）作为兜底出口。
 */
@Composable
private fun AuthenticatorLockScreen(
    canAuthenticate: Boolean,
    errorText: String?,
    onUnlock: () -> Unit,
    onRefreshCapability: () -> Unit,
    onDisableLock: () -> Unit,
    onNavigateUp: () -> Unit,
) {
    var confirmDisable by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AuthenticatorAppBar(
                title = stringResource(R.string.authenticator_title),
                onBackClick = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LockHeader(canAuthenticate = canAuthenticate, errorText = errorText)
            Spacer(Modifier.height(32.dp))
            if (canAuthenticate) {
                Button(onClick = onUnlock) {
                    Text(stringResource(R.string.authenticator_lock_unlock))
                }
            } else {
                LockUnavailableActions(
                    onRetry = onRefreshCapability,
                    onDisable = { confirmDisable = true },
                )
            }
        }
    }
    if (confirmDisable) {
        DisableLockDialog(
            onConfirm = {
                confirmDisable = false
                onDisableLock()
            },
            onDismiss = { confirmDisable = false },
        )
    }
}

@Composable
private fun LockHeader(canAuthenticate: Boolean, errorText: String?) {
    Icon(
        imageVector = if (canAuthenticate) LocalIcons.Fingerprint else Icons.Default.Lock,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(72.dp),
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = stringResource(R.string.authenticator_lock_screen_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = if (canAuthenticate) {
            stringResource(R.string.authenticator_lock_screen_description)
        } else {
            stringResource(R.string.authenticator_lock_screen_unavailable)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    errorText?.let { message ->
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LockUnavailableActions(onRetry: () -> Unit, onDisable: () -> Unit) {
    TextButton(onClick = onRetry) {
        Text(stringResource(R.string.authenticator_lock_retry))
    }
    TextButton(onClick = onDisable) {
        Text(stringResource(R.string.authenticator_lock_disable))
    }
}

@Composable
private fun DisableLockDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.authenticator_lock_disable_confirm_title)) },
        text = { Text(stringResource(R.string.authenticator_lock_disable_confirm_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.authenticator_lock_disable))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.authenticator_lock_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LockLoading(onNavigateUp: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AuthenticatorAppBar(
                title = stringResource(R.string.authenticator_title),
                onBackClick = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    }
}

/** 认证请求的统一配置：弱生物识别 + 设备凭据兜底，取消项交给系统弹窗展示。 */
@Composable
internal fun rememberLockRequest(
    title: String,
    subtitle: String,
    cancelLabel: String,
): AuthenticationRequest = remember(title, subtitle, cancelLabel) {
    AuthenticationRequest.biometricRequest(
        title = title,
        AuthenticationRequest.Biometric.Fallback.DeviceCredential,
        AuthenticationRequest.Biometric.Fallback.CustomOption(cancelLabel),
    ) {
        setSubtitle(subtitle)
        setMinStrength(AuthenticationRequest.Biometric.Strength.Class2)
    }
}

/** 认证错误 → 文案；无法归类的错误使用系统自带描述。文案由调用方在组合期取好传入。 */
internal fun authErrorMessage(
    errorCode: Int,
    errString: CharSequence,
    canceledText: String,
    lockoutText: String,
    unavailableText: String,
): String = when (errorCode) {
    BiometricPrompt.ERROR_CANCELED,
    BiometricPrompt.ERROR_USER_CANCELED,
    BiometricPrompt.ERROR_NEGATIVE_BUTTON -> canceledText

    BiometricPrompt.ERROR_LOCKOUT,
    BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> lockoutText

    in UNAVAILABLE_ERROR_CODES -> unavailableText

    else -> errString.toString()
}

/** 设备已没有任何可用认证方式：需要切到「关闭锁」出口，而不是让用户无限重试。 */
internal fun isAuthenticatorUnavailable(errorCode: Int): Boolean =
    errorCode in UNAVAILABLE_ERROR_CODES

private val UNAVAILABLE_ERROR_CODES = setOf(
    BiometricPrompt.ERROR_HW_NOT_PRESENT,
    BiometricPrompt.ERROR_NO_BIOMETRICS,
    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
)
