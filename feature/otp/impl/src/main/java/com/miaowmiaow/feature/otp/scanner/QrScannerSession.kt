package com.miaowmiaow.feature.otp.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.miaowmiaow.feature.otp.utils.findActivity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** 相机权限状态：区分「可以再问」与「永久拒绝（只能去设置页）」。 */
enum class CameraPermissionStatus {
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
    ;

    val isGranted: Boolean get() = this == GRANTED
}

/**
 * 扫码会话状态：相机权限 + 「识别一次后如何重新开始」两件事的唯一归属。
 *
 * 为什么要收拢：
 * - 权限判定（`checkSelfPermission` / `shouldShowRequestPermissionRationale` / 设置页跳转）
 *   以前在引擎和 feature 各写一份，且引擎的 `onPermissionDenied` 区分不了永久拒绝；
 * - 识别成功后分析器会被关闭，旧 API 要求调用方「递增 restartKey 重建 AndroidView」，
 *   忘了就静默停住。现在改为调用 [restart]，重建细节留在容器内部。
 *
 * 业务状态（识别成功/失败提示、是否切到手动输入）不属于本类，仍由调用方维护。
 */
@Stable
class QrScannerSession internal constructor(
    initialPermission: CameraPermissionStatus,
    private val openSettings: () -> Unit,
) {

    /** 当前相机权限；未授权时 [QrCodeScannerContainer] 不渲染相机。 */
    var permissionStatus by mutableStateOf(initialPermission)
        private set

    /** 当前会话是否在识别中；结果回调后为 false，[restart] 后恢复 true。 */
    var isScanning by mutableStateOf(true)
        private set

    /** 相机启动/采集失败的提示事件；由容器写入，调用方收集后逐条提示。 */
    private val _cameraErrors = Channel<String>(Channel.BUFFERED)
    val cameraErrors: Flow<String> = _cameraErrors.receiveAsFlow()

    /** 是否已收到过权限请求结果：区分「还没问过」与「用户明确拒绝」，避免提前弹拒绝提示。 */
    var hasPermissionResult by mutableStateOf(false)
        private set

    /**
     * 权限请求触发键：每次 [requestPermission] 自增，供外层 `LaunchedEffect` 启动 launcher。
     * 这是组合驱动键，不是待消费事件，不能改为一次性消费流。
     */
    internal var permissionRequestToken by mutableIntStateOf(0)
        private set

    /** 扫码器重建键：作为 `key()` 驱动 AndroidView 重建，不是待消费事件。 */
    internal var restartToken by mutableIntStateOf(0)
        private set

    /** 请求相机权限；结果由 [rememberQrScannerSession] 内的 launcher 写回。 */
    fun requestPermission() {
        permissionRequestToken++
    }

    /** 权限被永久拒绝后的唯一恢复入口。 */
    fun openAppSettings() = openSettings()

    /** 识别成功或需要重扫时调用：销毁并重建分析器，重新开始一帧帧识别；丢弃尚未消费的错误提示。 */
    fun restart() {
        isScanning = true
        var drained = _cameraErrors.tryReceive().getOrNull()
        while (drained != null) {
            drained = _cameraErrors.tryReceive().getOrNull()
        }
        restartToken++
    }

    internal fun onCameraError(message: String) {
        isScanning = false
        _cameraErrors.trySend(message)
    }

    internal fun onPermissionResult(granted: Boolean, permanentlyDenied: Boolean) {
        hasPermissionResult = true
        permissionStatus = when {
            granted -> CameraPermissionStatus.GRANTED
            permanentlyDenied -> CameraPermissionStatus.PERMANENTLY_DENIED
            else -> CameraPermissionStatus.DENIED
        }
    }

    /**
     * 回前台时刷新权限：用户可能刚从系统设置页开启/关闭了相机权限。
     *
     * 只在「已授权」或「之前是已授权但现在被撤销」时更新；仍处于拒绝态时保留原状态，
     * 不把 PERMANENTLY_DENIED 降级成 DENIED（否则引导去设置页的入口会消失）。
     */
    internal fun onPermissionRefreshed(current: CameraPermissionStatus) {
        if (current.isGranted || permissionStatus.isGranted) {
            permissionStatus = current
        }
    }

    internal fun onScanStarted() {
        isScanning = true
    }

    internal fun onScanDelivered() {
        isScanning = false
    }
}

/**
 * 创建扫码会话状态：读取初始权限，并在首次进入时自动发起一次权限请求（与旧行为一致）。
 *
 * @param autoRequestPermission 设为 false 时由调用方自己决定何时 [QrScannerSession.requestPermission]
 */
@Composable
fun rememberQrScannerSession(autoRequestPermission: Boolean = true): QrScannerSession {
    val context = LocalContext.current
    val state = remember(context) {
        QrScannerSession(
            initialPermission = context.cameraPermissionStatus(),
            openSettings = { context.openAppSettings() },
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // 拒绝后不再弹系统对话框 = 永久拒绝（含「不再询问」），引导去设置页
        val activity = context.findActivity()
        val permanentlyDenied = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        state.onPermissionResult(granted, permanentlyDenied)
    }
    LaunchedEffect(state, autoRequestPermission) {
        if (autoRequestPermission && !state.permissionStatus.isGranted) {
            state.requestPermission()
        }
    }
    LaunchedEffect(state.permissionRequestToken) {
        if (state.permissionRequestToken > 0) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    // 从系统设置页返回时重新读取权限，否则永久拒绝的引导卡片会一直留在屏幕上
    LifecycleResumeEffect(state) {
        state.onPermissionRefreshed(context.cameraPermissionStatus())
        onPauseOrDispose { }
    }
    return state
}

private fun Context.cameraPermissionStatus(): CameraPermissionStatus =
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        CameraPermissionStatus.GRANTED
    } else {
        CameraPermissionStatus.DENIED
    }

/** 打开本应用的系统设置页。 */
private fun Context.openAppSettings() {
    startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
