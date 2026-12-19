package com.example.fragmject.feature.authenticator.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.fragmject.core.designsystem.icons.LocalIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fragmject.feature.authenticator.scanner.CameraPermissionStatus
import com.example.fragmject.feature.authenticator.scanner.QrCodeScannerContainer
import com.example.fragmject.feature.authenticator.scanner.QrScannerSession
import com.example.fragmject.feature.authenticator.scanner.scanQrFromUri
import com.example.fragmject.feature.authenticator.components.CameraPermissionCard
import com.example.fragmject.feature.authenticator.components.ScanFrameOverlay
import com.example.fragmject.feature.authenticator.components.ScanLineAnimation
import com.example.fragmject.feature.authenticator.components.ScanStatusIndicator
import com.example.fragmject.feature.authenticator.impl.R
import com.example.fragmject.feature.authenticator.model.ScanState
import kotlinx.coroutines.launch


/**
 * 扫码区（交互对齐 HugeRivers/Authenticator）：
 * 遮罩取景框 + 扫描线 + 居中状态指示器 + 底部说明；权限未授予时显示引导卡片。
 *
 * 权限判定与请求由 [QrScannerSession] 提供；「从相册识别」不依赖相机权限，
 * 因此在有相机/无相机两种状态下都保留入口。
 */
@Composable
internal fun ScannerSection(
    scanState: ScanState,
    scannerState: QrScannerSession,
    snackbarHostState: SnackbarHostState,
    onResult: (String) -> Unit,
    onErrorShown: () -> Unit,
    onBackToManual: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isImporting by remember { mutableStateOf(false) }
    // 在组合期解析，保证 Configuration 变化（语言/字体）后提示同步更新；
    // 协程里直接用 context.getString 会触发 LocalContextGetResourceValueCall。
    val importFailedMessage = stringResource(R.string.authenticator_scan_from_album_failed)
    val albumLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            try {
                val raw = scanQrFromUri(context, uri)
                if (raw == null) {
                    snackbarHostState.showSnackbar(importFailedMessage)
                } else {
                    onResult(raw)
                }
            } finally {
                isImporting = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (scannerState.permissionStatus.isGranted) {
            CameraScanContent(
                scanState = scanState,
                scannerState = scannerState,
                onResult = onResult,
                onErrorShown = onErrorShown,
            )
        } else {
            CameraPermissionCard(
                onRequest = scannerState::requestPermission,
                onBackToManual = onBackToManual,
                onOpenSettings = if (scannerState.permissionStatus == CameraPermissionStatus.PERMANENTLY_DENIED) {
                    scannerState::openAppSettings
                } else {
                    null
                },
            )
        }
        AlbumScanButton(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
            loading = isImporting,
            onClick = { albumLauncher.launch("image/*") },
        )
    }
}

/** 相机取景内容：容器 + 取景框/扫描线 + 状态指示器 + 底部说明。 */
@Composable
private fun CameraScanContent(
    scanState: ScanState,
    scannerState: QrScannerSession,
    onResult: (String) -> Unit,
    onErrorShown: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        QrCodeScannerContainer(
            modifier = Modifier.fillMaxSize(),
            state = scannerState,
            drawBoundingBox = false,
            overlay = {
                ScanFrameOverlay(state = scanState)
                if (scannerState.isScanning && scanState is ScanState.Scanning) {
                    ScanLineAnimation()
                }
            },
            onResult = onResult,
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

/** 「从相册识别」入口：与相机权限无关，两种权限状态都可见。 */
@Composable
private fun AlbumScanButton(
    modifier: Modifier = Modifier,
    loading: Boolean,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = !loading,
        modifier = modifier,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                LocalIcons.PhotoLibrary,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.authenticator_scan_from_album), fontSize = 13.sp)
    }
}

