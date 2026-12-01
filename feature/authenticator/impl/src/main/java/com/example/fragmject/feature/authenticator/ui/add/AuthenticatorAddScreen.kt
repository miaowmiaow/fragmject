package com.example.fragmject.feature.authenticator.ui.add

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.fragmject.core.ui.text.asString
import com.example.fragmject.core.ui.text.resolve
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fragmject.core.domain.otp.OtpAlgorithm
import com.example.fragmject.core.domain.otp.OtpType
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.qrscanner.QrCodeScannerContainer
import com.example.fragmject.feature.authenticator.components.AnimatedTabBar
import com.example.fragmject.feature.authenticator.components.AuthenticatorAppBar
import com.example.fragmject.feature.authenticator.components.CameraPermissionCard
import com.example.fragmject.feature.authenticator.components.OptionButton
import com.example.fragmject.feature.authenticator.components.ScanFrameOverlay
import com.example.fragmject.feature.authenticator.components.ScanLineAnimation
import com.example.fragmject.feature.authenticator.components.ScanStatusIndicator
import com.example.fragmject.feature.authenticator.model.ScanState
import com.example.fragmject.feature.authenticator.utils.SecureWindowEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.authenticator.impl.R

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
    val scope = rememberCoroutineScope()
    // 默认进扫码：绝大多数场景来自二维码，手输是兜底
    var mode by remember { mutableStateOf(AddMode.SCAN) }
    var scanState by remember { mutableStateOf<ScanState>(ScanState.Scanning) }
    // 扫描器在首次识别后就会关闭分析器；递增该值会重建 AndroidView 并重新注册，才能再次扫码
    var scanSession by remember { mutableIntStateOf(0) }
    var switchToManualAfterFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            handleAddEvent(event, snackbarHostState, context, onNavigateUp) {
                // 失败时停留原页：表单页可重试保存，扫码页恢复取景以便重扫
                scanState = ScanState.Scanning
                scanSession++
            }
        }
    }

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
                    AddMode.SCAN -> ScannerSection(
                        onResult = { raw ->
                            when (viewModel.applyScan(raw)) {
                                ScanOutcome.Filled -> {
                                    scanState = ScanState.Success
                                    // 先给「识别成功」的反馈，再切到表单让用户确认
                                    switchToManualAfterFeedback = true
                                }
                                is ScanOutcome.Imported -> scanState = ScanState.Success
                                ScanOutcome.Unrecognized -> {
                                    scanState = ScanState.Error("无法识别的二维码")
                                    scope.launch { snackbarHostState.showSnackbar("无法识别的二维码，请改用手动输入") }
                                }
                            }
                        },
                        scanState = scanState,
                        restartKey = scanSession,
                        onErrorShown = {
                            scanSession++
                            scanState = ScanState.Scanning
                        },
                        onBackToManual = { mode = AddMode.MANUAL },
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

/** 从 Context 链中找到 Activity：Compose 的 LocalContext 可能是 ContextThemeWrapper。 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** 打开本应用的系统设置页：权限被永久拒绝后的唯一恢复入口。 */
private fun Context.openAppSettings() {
    startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/**
 * 处理新增页事件：保存/导入成功后退出，失败则恢复扫码并提示。
 *
 * 抽出来是为了让 [AuthenticatorAddScreenContent] 保持在 detekt 的 80 行阈值内。
 */
private suspend fun handleAddEvent(
    event: AuthenticatorAddEvent,
    snackbarHostState: SnackbarHostState,
    context: Context,
    onNavigateUp: () -> Unit,
    onScanReset: () -> Unit,
) {
    when (event) {
        AuthenticatorAddEvent.Saved -> onNavigateUp()
        is AuthenticatorAddEvent.Imported -> {
            snackbarHostState.showSnackbar(
                context.getString(R.string.authenticator_imported_count, event.count),
            )
            onNavigateUp()
        }
        is AuthenticatorAddEvent.Failed -> {
            onScanReset()
            snackbarHostState.showSnackbar(event.message.resolve(context))
        }
    }
}

/**
 * 扫码区（交互对齐 HugeRivers/Authenticator）：
 * 遮罩取景框 + 扫描线 + 居中状态指示器 + 底部说明；权限未授予时显示引导卡片。
 *
 * 权限判断放在 feature：引擎只在「已授权」时被渲染，
 * 这样未授权时整块换成引导卡片，也不会出现「引擎静默什么都不画」的黑屏。
 */
@Composable
private fun ScannerSection(
    scanState: ScanState,
    restartKey: Int,
    onResult: (String) -> Unit,
    onErrorShown: () -> Unit,
    onBackToManual: () -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var deniedPermanently by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (!granted) {
            val activity = context.findActivity()
            // 拒绝后不再弹系统对话框 = 永久拒绝（含「不再询问」），需要引导去设置
            deniedPermanently = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.CAMERA,
                )
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    if (!hasPermission) {
        CameraPermissionCard(
            onRequest = { launcher.launch(Manifest.permission.CAMERA) },
            onBackToManual = onBackToManual,
            onOpenSettings = if (deniedPermanently) {
                { context.openAppSettings() }
            } else {
                null
            },
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        QrCodeScannerContainer(
            modifier = Modifier.fillMaxSize(),
            drawBoundingBox = false,
            restartKey = restartKey,
            overlay = {
                ScanFrameOverlay(state = scanState)
                if (scanState is ScanState.Scanning) {
                    ScanLineAnimation()
                }
            },
            onResult = onResult,
            onPermissionDenied = { hasPermission = false },
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            ScanStatusIndicator(state = scanState, onErrorShown = onErrorShown)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 32.dp, end = 32.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.authenticator_scan_hint),
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.authenticator_scan_support),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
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
            Text(
                text = stringResource(R.string.authenticator_hotp_hint),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        ManualFormSubmitButton(saving = uiState.saving, onSave = viewModel::save)
        Spacer(Modifier.height(20.dp))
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
