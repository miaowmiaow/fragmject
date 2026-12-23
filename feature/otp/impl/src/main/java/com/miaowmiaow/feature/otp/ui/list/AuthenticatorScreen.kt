package com.miaowmiaow.feature.otp.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import com.miaowmiaow.core.designsystem.icons.LocalIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.navigation.contract.LocalNavigators
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.components.EmptyContent
import com.miaowmiaow.feature.otp.components.AccountCard
import com.miaowmiaow.feature.otp.components.AnimatedFab
import com.miaowmiaow.feature.otp.model.OtpCodeItem
import com.miaowmiaow.feature.otp.utils.SecureWindowEffect
import com.miaowmiaow.feature.otp.utils.SensitiveClipboard
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import com.miaowmiaow.feature.otp.impl.R

/** 弹窗动作集合：删除确认、详情里的复制/上移/下移与关闭。 */
@Stable
private class AuthenticatorDialogActions(
    val onDelete: (Long) -> Unit,
    val onMoveUp: (Long) -> Unit,
    val onMoveDown: (Long) -> Unit,
    val onCopy: (String) -> Unit,
    val onDismissDelete: () -> Unit,
    val onDismissDetail: () -> Unit,
)

@Composable
fun AuthenticatorScreen(
    viewModel: AuthenticatorViewModel = hiltViewModel(),
) {
    // 跟随 app 当前的亮/暗方案（根节点 AppTheme 已注入），不再强制暗色：
    // 顶栏 #272A36 与强调色 #FF8B80 在两套方案中取值相同，不受影响
    AuthenticatorScreenContent(viewModel = viewModel)
}

@Composable
private fun AuthenticatorScreenContent(
    viewModel: AuthenticatorViewModel,
) {
    // 列表展示验证码，详情对话框展示密钥：本页与其对话框都不允许截屏或录屏
    SecureWindowEffect()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigators = LocalNavigators.current
    val onNavigateUp = LocalOnNavigateUp.current
    val onTransferClick =
        remember(navigators) { { navigators.authenticator.openAuthenticatorTransfer() } }
    val onAddClick = remember(navigators) { { navigators.authenticator.openAuthenticatorAdd() } }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    var detailItem by remember { mutableStateOf<OtpCodeItem?>(null) }
    val items = uiState.items
    val copyToClipboard: (String, String) -> Unit = { text, message ->
        SensitiveClipboard.copy(context, text)
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    // 在组合期取资源字符串：事件回调里不使用 LocalContext 查询资源，避免配置变化后拿到旧值
    val hotpAdvanceFailedMessage = stringResource(R.string.authenticator_hotp_advance_failed)
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            val message = when (effect) {
                AuthenticatorEffect.HotpAdvanceFailed -> hotpAdvanceFailedMessage
            }
            snackbarHostState.showSnackbar(message)
        }
    }
    AuthenticatorDialogs(
        pendingDeleteId = pendingDeleteId,
        detailItem = detailItem,
        items = items,
        actions = AuthenticatorDialogActions(
            onDelete = { id -> viewModel.delete(id); pendingDeleteId = null },
            onMoveUp = { id -> viewModel.moveUp(id); detailItem = null },
            onMoveDown = { id -> viewModel.moveDown(id); detailItem = null },
            onCopy = { text -> copyToClipboard(text, "已复制") },
            onDismissDelete = { pendingDeleteId = null },
            onDismissDetail = { detailItem = null },
        ),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // 顶栏自绘背景并自己处理状态栏 inset（与 core:designsystem 的 TitleBar 同一做法），
        // 因此放入 topBar 槽位，内容的 innerPadding 不再包含状态栏，避免双重留白
        topBar = {
            AuthenticatorTopBar(
                onBackClick = onNavigateUp,
                onTransferClick = onTransferClick,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            AnimatedFab(onClick = onAddClick, modifier = Modifier.padding(bottom = 20.dp))
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.timeDriftMillis != 0L) {
                TimeDriftWarning(
                    driftMillis = uiState.timeDriftMillis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            AuthenticatorListSection(
                uiState = uiState,
                items = items,
                nowMillis = viewModel.displayNowMillis,
                onCopyCode = { code -> copyToClipboard(code, "已复制验证码") },
                onLongClick = { detailItem = it },
                onDeleteRequest = { pendingDeleteId = it },
                onRetry = viewModel::retry,
                onNextHotp = viewModel::onNextHotpCode,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 列表主体：加载中 / 空态 / 账户列表三选一。
 *
 * 抽出来是为了让 [AuthenticatorScreenContent] 保持在 detekt 的 80 行阈值内。
 */
@Composable
private fun AuthenticatorListSection(
    uiState: AuthenticatorUiState,
    items: List<OtpCodeItem>,
    nowMillis: StateFlow<Long>,
    onCopyCode: (String) -> Unit,
    onLongClick: (OtpCodeItem) -> Unit,
    onDeleteRequest: (Long) -> Unit,
    onRetry: () -> Unit,
    onNextHotp: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        // 首帧 stateIn 还是 Loading：此前会落到空列表分支，闪一下「还没有账户」
        uiState.isLoading -> Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        uiState is AuthenticatorUiState.Failure -> Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.authenticator_load_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onRetry) { Text(stringResource(R.string.authenticator_retry)) }
        }
        items.isEmpty() -> EmptyContent(
            title = stringResource(R.string.authenticator_empty_title),
            description = stringResource(R.string.authenticator_empty_description),
            modifier = modifier,
            leading = {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "\uD83D\uDD10", fontSize = 36.sp)
                }
            },
        )
        else -> AuthenticatorAccountList(
            modifier = modifier,
            items = items,
            nowMillis = nowMillis,
            onCopy = { item -> onCopyCode(item.code) },
            onLongClick = onLongClick,
            onDeleteRequest = onDeleteRequest,
            onNextHotp = onNextHotp,
        )
    }
}

/** 账户列表：左滑露出删除背景，松手即请求确认。 */
@Composable
private fun AuthenticatorAccountList(
    items: List<OtpCodeItem>,
    nowMillis: StateFlow<Long>,
    onCopy: (OtpCodeItem) -> Unit,
    onLongClick: (OtpCodeItem) -> Unit,
    onDeleteRequest: (Long) -> Unit,
    onNextHotp: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.account.id }) { index, item ->
            val dismissState = rememberSwipeToDismissBoxState()
            LaunchedEffect(dismissState.currentValue) {
                if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                    onDeleteRequest(item.account.id)
                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                }
            }
            SwipeToDismissBox(
                state = dismissState,
                enableDismissFromStartToEnd = false,
                backgroundContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 2.dp)
                            .alpha(0.85f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.authenticator_delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(end = 24.dp),
                        )
                    }
                },
            ) {
                AccountCard(
                    item = item,
                    nowMillis = nowMillis,
                    onCopy = { onCopy(item) },
                    onLongClick = { onLongClick(item) },
                    onNext = { onNextHotp(item.account.id) },
                )
            }
            if (index == items.lastIndex) {
                Spacer(Modifier.height(60.dp))
            }
        }
    }
}

/** 删除确认与账户详情两个弹窗，按当前状态按需展示。 */
@Composable
private fun AuthenticatorDialogs(
    pendingDeleteId: Long?,
    detailItem: OtpCodeItem?,
    items: List<OtpCodeItem>,
    actions: AuthenticatorDialogActions,
) {
    pendingDeleteId?.let { id ->
        items.firstOrNull { it.account.id == id }?.let { target ->
            DeleteConfirmDialog(
                issuer = target.account.displayIssuer,
                onConfirm = { actions.onDelete(id) },
                onDismiss = actions.onDismissDelete,
            )
        }
    }
    detailItem?.let { item ->
        AccountDetailDialog(
            item = item,
            canMoveUp = items.firstOrNull()?.account?.id != item.account.id,
            canMoveDown = items.lastOrNull()?.account?.id != item.account.id,
            onCopy = actions.onCopy,
            onMoveUp = { actions.onMoveUp(item.account.id) },
            onMoveDown = { actions.onMoveDown(item.account.id) },
            onDismiss = actions.onDismissDetail,
        )
    }
}

@Composable
private fun DeleteConfirmDialog(
    issuer: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.authenticator_delete_title)) },
        text = {
            SecureWindowEffect()
            Text(stringResource(R.string.authenticator_delete_confirm, issuer))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.authenticator_delete),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AccountDetailDialog(
    item: OtpCodeItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCopy: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.account.displayIssuer) },
        text = {
            SecureWindowEffect()
            Column {
                // 这里不展示 seed：密钥只能经「导出」流程查看，而导出流程有生物识别锁；
                // 详情弹窗在列表页，若显示 seed 就绕过了导出锁（锁只覆盖导出流程）。
                DetailRow("账户名", item.account.accountName, onCopy)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                val meta = "${item.account.algorithm.wireValue} · ${item.account.digits} 位 · ${item.account.period}s"
                DetailRow("算法 / 位数 / 周期", meta, onCopy)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) { Text(stringResource(R.string.authenticator_move_up)) }
                    TextButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) { Text(stringResource(R.string.authenticator_move_down)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) { Text(stringResource(R.string.authenticator_close)) }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    onCopy: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = value,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onCopy(value) }) {
                Icon(
                    imageVector = LocalIcons.ContentCopy,
                    contentDescription = stringResource(R.string.authenticator_copy_code, label),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** 设备时间与标准时间偏差过大时的提示条（TOTP 依赖时间，偏差会导致验证码错误）。 */
@Composable
private fun TimeDriftWarning(
    driftMillis: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // 错误容器是纯红，onError 已定义为白色：统一用 onError 保证「红底白字」
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(22.dp),
                )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.authenticator_drift_title),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onError,
                )
                Text(
                    text = stringResource(R.string.authenticator_drift_message, kotlin.math.abs(driftMillis) / 1000),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onError.copy(alpha = 0.85f),
                )
            }
            Button(
                onClick = {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_DATE_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onError,
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(stringResource(R.string.authenticator_drift_action), fontSize = 12.sp)
            }
        }
    }
}
