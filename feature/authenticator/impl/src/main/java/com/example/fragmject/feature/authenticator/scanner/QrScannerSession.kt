package com.example.fragmject.feature.authenticator.scanner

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

    /** 相机启动/采集失败的提示；null 表示正常。由容器写入，调用方决定怎么提示。 */
    var cameraError: String? by mutableStateOf(null)
        private set

    /** 是否已收到过权限请求结果：区分「还没问过」与「用户明确拒绝」，避免提前弹拒绝提示。 */
    var hasPermissionResult by mutableStateOf(false)
        private set

    internal var permissionRequestToken by mutableIntStateOf(0)
        private set

    internal var restartToken by mutableIntStateOf(0)
        private set

    /** 请求相机权限；结果由 [rememberQrScannerSession] 内的 launcher 写回。 */
    fun requestPermission() {
        permissionRequestToken++
    }

    /** 权限被永久拒绝后的唯一恢复入口。 */
    fun openAppSettings() = openSettings()

    /** 识别成功或需要重扫时调用：销毁并重建分析器，重新开始一帧帧识别。 */
    fun restart() {
        isScanning = true
        cameraError = null
        restartToken++
    }

    /** 调用方提示过相机错误后清空，避免重复弹窗。 */
    fun clearCameraError() {
        cameraError = null
    }

    internal fun onCameraError(message: String) {
        cameraError = message
        isScanning = false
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

/** 从 Context 链中找到 Activity：Compose 的 LocalContext 可能是 ContextThemeWrapper。 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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
