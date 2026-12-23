package com.miaowmiaow.feature.otp.ui.add

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.miaowmiaow.core.ui.text.asString
import com.miaowmiaow.core.ui.text.resolve
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.domain.otp.OtpAlgorithm
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.feature.otp.scanner.QrScannerSession
import com.miaowmiaow.feature.otp.scanner.rememberQrScannerSession
import com.miaowmiaow.feature.otp.components.AnimatedTabBar
import com.miaowmiaow.feature.otp.components.AuthenticatorAppBar
import com.miaowmiaow.feature.otp.components.OptionButton
import com.miaowmiaow.feature.otp.model.ScanState
import com.miaowmiaow.feature.otp.utils.SecureWindowEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.res.stringResource
import com.miaowmiaow.feature.otp.impl.R

/** 新增方式：扫码导入或手输密钥。 */
private enum class AddMode(val title: String) { SCAN("扫码添加"), MANUAL("手动输入") }

@Composable
fun AuthenticatorAddScreen(
    viewModel: AuthenticatorAddViewModel = hiltViewModel(),
) {
    // 跟随 app 当前的亮/暗方案（见 AuthenticatorScreen 同款注释）
    AuthenticatorAddScreenContent(viewModel = viewModel)
}

@Composable
private fun AuthenticatorAddScreenContent(
    viewModel: AuthenticatorAddViewModel,
) {
    // 手输页面会出现密钥，扫码页会取景含二维码（种子），两种模式都不允许截屏或录屏
    SecureWindowEffect()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val onNavigateUp = LocalOnNavigateUp.current
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // 相机权限与「识别一次后如何重扫」都由引擎的会话状态负责，页面只消费状态
    val scannerState = rememberQrScannerSession()
    // 默认进扫码：绝大多数场景来自二维码，手输是兜底
    var mode by remember { mutableStateOf(AddMode.SCAN) }
    var scanState by remember { mutableStateOf<ScanState>(ScanState.Scanning) }
    var switchToManualAfterFeedback by remember { mutableStateOf(false) }
    // 迁移码含无法识别账户时的数量；在组合期格式化提示，避免在回调里用 LocalContext 取资源
    var rejectedCount by remember { mutableStateOf<Int?>(null) }
    val rejectedMessage = rejectedCount?.let {
        stringResource(R.string.authenticator_import_rejected, it)
    }
    LaunchedEffect(rejectedMessage) {
        if (rejectedMessage != null) {
            snackbarHostState.showSnackbar(rejectedMessage)
            rejectedCount = null
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            handleAddEffect(effect, snackbarHostState, context, onNavigateUp) {
                // 失败时停留原页：表单页可重试保存，扫码页恢复取景以便重扫
                scanState = ScanState.Scanning
                scannerState.restart()
            }
        }
    }

    // 相机被占用 / 无可用相机等启动失败：提示后清空，避免重复弹窗
    CameraErrorEffect(scannerState, snackbarHostState)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AuthenticatorAppBar(title = stringResource(R.string.authenticator_add_title), onBackClick = onNavigateUp) },
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AddModeTabs(
                mode = mode,
                onModeChange = { mode = it },
            )
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    addModeTransition(targetState.ordinal > initialState.ordinal)
                },
                label = "addMode",
                modifier = Modifier.fillMaxSize(),
            ) { current ->
                when (current) {
                    AddMode.SCAN -> AddScannerContent(
                        viewModel = viewModel,
                        scannerState = scannerState,
                        scanState = scanState,
                        snackbarHostState = snackbarHostState,
                        actions = AddScanActions(
                            onScanStateChange = { scanState = it },
                            onModeChange = { mode = it },
                            onRejected = { rejectedCount = it },
                            onFeedbackThenManual = { switchToManualAfterFeedback = true },
                        ),
                    )
                    AddMode.MANUAL -> ManualForm(uiState = uiState, viewModel = viewModel)
                }
            }
        }
    }

    LaunchedEffect(scanState) {
        if (switchToManualAfterFeedback && scanState is ScanState.Success) {
            delay(600.milliseconds)
            switchToManualAfterFeedback = false
            mode = AddMode.MANUAL
        }
    }
}

/** 扫码识别结果的回调集合，避免扫码区块参数超过 detekt 阈值。 */
private class AddScanActions(
    val onScanStateChange: (ScanState) -> Unit,
    val onModeChange: (AddMode) -> Unit,
    val onRejected: (Int) -> Unit,
    val onFeedbackThenManual: () -> Unit,
)

/**
 * 扫码模式：处理识别结果并驱动页内状态。
 *
 * 抽出来是为了让 [AuthenticatorAddScreenContent] 保持在 detekt 的 80 行阈值内。
 */
@Composable
private fun AddScannerContent(
    viewModel: AuthenticatorAddViewModel,
    scannerState: QrScannerSession,
    scanState: ScanState,
    snackbarHostState: SnackbarHostState,
    actions: AddScanActions,
) {
    val scope = rememberCoroutineScope()
    ScannerSection(
        onResult = { raw ->
            when (val outcome = viewModel.applyScan(raw)) {
                ScanOutcome.Filled -> {
                    actions.onScanStateChange(ScanState.Success)
                    // 先给「识别成功」的反馈，再切到表单让用户确认
                    actions.onFeedbackThenManual()
                }
                is ScanOutcome.Imported -> actions.onScanStateChange(ScanState.Success)
                is ScanOutcome.Rejected -> {
                    actions.onScanStateChange(ScanState.Error("存在无法识别的账户"))
                    actions.onRejected(outcome.count)
                }
                ScanOutcome.Unrecognized -> {
                    actions.onScanStateChange(ScanState.Error("无法识别的二维码"))
                    scope.launch { snackbarHostState.showSnackbar("无法识别的二维码，请改用手动输入") }
                }
            }
        },
        scanState = scanState,
        scannerState = scannerState,
        snackbarHostState = snackbarHostState,
        onErrorShown = {
            scannerState.restart()
            actions.onScanStateChange(ScanState.Scanning)
        },
        onBackToManual = { actions.onModeChange(AddMode.MANUAL) },
    )
}

/**
 * 相机启动失败的提示：逐个消费一次性错误事件，避免组合重建后重复弹同一提示。
 * 单独成函数，避免主组合函数超过 detekt 的 80 行阈值。
 */
@Composable
private fun CameraErrorEffect(
    scannerState: QrScannerSession,
    snackbarHostState: SnackbarHostState,
) {
    LaunchedEffect(scannerState) {
        scannerState.cameraErrors.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
}

/**
 * 处理新增页副作用：保存/导入成功后退出，失败则恢复扫码并提示。
 *
 * 抽出来是为了让 [AuthenticatorAddScreenContent] 保持在 detekt 的 80 行阈值内。
 */
private suspend fun handleAddEffect(
    effect: AuthenticatorAddUiEffect,
    snackbarHostState: SnackbarHostState,
    context: Context,
    onNavigateUp: () -> Unit,
    onScanReset: () -> Unit,
) {
    when (effect) {
        AuthenticatorAddUiEffect.Saved -> onNavigateUp()
        is AuthenticatorAddUiEffect.Imported -> {
            snackbarHostState.showSnackbar(
                context.getString(R.string.authenticator_imported_count, effect.count),
            )
            onNavigateUp()
        }
        is AuthenticatorAddUiEffect.Failed -> {
            onScanReset()
            snackbarHostState.showSnackbar(effect.message.resolve(context))
        }
    }
}
/**
 * 手输表单。
 *
 * 输入框用 M3 `OutlinedTextField`（主题感知的自带配色）而不是固定文字色的
 * `WhiteTextField`：固定色会在主题切换时出现「浅字浅底」（真机验收发现）。
 */
@Composable
private fun ManualForm(
    uiState: AuthenticatorAddUiState,
    viewModel: AuthenticatorAddViewModel,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        OutlinedTextField(
            value = uiState.issuer,
            onValueChange = viewModel::updateIssuer,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.authenticator_issuer_label)) },
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.accountName,
            onValueChange = viewModel::updateAccountName,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.authenticator_account_name_label)) },
            isError = uiState.nameError != null,
            supportingText = { uiState.nameError?.let { Text(it.asString()) } },
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.secret,
            onValueChange = viewModel::updateSecret,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.authenticator_secret_label)) },
            isError = uiState.secretError != null,
            supportingText = {
                Text(
                    uiState.secretError?.asString()
                        ?: stringResource(R.string.authenticator_secret_hint),
                )
            },
            singleLine = true,
        )
        AlgorithmSelector(
            selected = uiState.algorithm,
            onSelect = viewModel::updateAlgorithm,
        )
        DigitsSelector(
            digits = uiState.digits,
            onSelect = viewModel::updateDigits,
        )
        FormTypeFields(uiState = uiState, viewModel = viewModel)
        Spacer(Modifier.height(24.dp))
        ManualFormSubmitButton(saving = uiState.saving, onSave = viewModel::save)
        Spacer(Modifier.height(20.dp))
    }
}

/** TOTP 周期 / HOTP 计数器字段：按账户类型二选一。 */
@Composable
private fun FormTypeFields(
    uiState: AuthenticatorAddUiState,
    viewModel: AuthenticatorAddViewModel,
) {
    if (uiState.type == OtpType.TOTP) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.periodText,
            onValueChange = viewModel::updatePeriod,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.authenticator_period_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
        )
    } else {
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.authenticator_hotp_hint),
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.counterText,
            onValueChange = viewModel::updateCounter,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.authenticator_counter_label)) },
            isError = uiState.counterError != null,
            supportingText = { uiState.counterError?.let { Text(it.asString()) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
        )
    }
}

/** 扫码 / 手输切换。 */
@Composable
private fun AddModeTabs(
    mode: AddMode,
    onModeChange: (AddMode) -> Unit,
) {
    AnimatedTabBar(
        selectedTab = if (mode == AddMode.SCAN) 0 else 1,
        onTabSelected = { onModeChange(if (it == 0) AddMode.SCAN else AddMode.MANUAL) },
        tabs = AddMode.entries.map { it.title },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** 两个方向共用的左右滑动切换动画。 */
private fun addModeTransition(forward: Boolean): ContentTransform = if (forward) {
    (slideInHorizontally(tween(250)) { it } + fadeIn(tween(250))) togetherWith
        (slideOutHorizontally(tween(250)) { -it } + fadeOut(tween(200)))
} else {
    (slideInHorizontally(tween(250)) { -it } + fadeIn(tween(250))) togetherWith
        (slideOutHorizontally(tween(250)) { it } + fadeOut(tween(200)))
}

/** 算法选择行。 */
@Composable
private fun AlgorithmSelector(
    selected: OtpAlgorithm,
    onSelect: (OtpAlgorithm) -> Unit,
) {
    Text(text = stringResource(R.string.authenticator_algorithm), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
    Row {
        OtpAlgorithm.entries.forEach { algorithm ->
            OptionButton(
                text = algorithm.wireValue,
                selected = selected == algorithm,
                onClick = { onSelect(algorithm) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(5.dp))
        }
    }
}

/** 位数选择行。 */
@Composable
private fun DigitsSelector(
    digits: Int,
    onSelect: (Int) -> Unit,
) {
    Text(text = stringResource(R.string.authenticator_digits), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
    Row {
        listOf(6, 8).forEach { option ->
            OptionButton(
                text = stringResource(R.string.authenticator_digits_option, option),
                selected = digits == option,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(5.dp))
        }
    }
}

/** 底部提交按钮，保存中显示进度。 */
@Composable
private fun ManualFormSubmitButton(
    saving: Boolean,
    onSave: () -> Unit,
) {
    Button(
        onClick = onSave,
        enabled = !saving,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(vertical = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        if (saving) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primaryContainer,
                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
            )
        } else {
            Text(text = stringResource(R.string.authenticator_add_button), fontSize = 15.sp)
        }
    }
}
