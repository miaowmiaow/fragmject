package com.example.fragmject.core.qrscanner

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

/**
 * 从识别结果取出对外回调的内容（纯函数，不依赖 ML Kit 类型，便于 JVM 单测）。
 *
 * URL 类型优先取解析后的 URL；若没有解析出 URL，回退到原始值，避免丢失内容。
 */
internal fun resolveQrContent(isUrl: Boolean, url: String?, rawValue: String?): String? =
    if (isUrl) url ?: rawValue else rawValue

/**
 * 二维码扫描容器：CameraX + ML Kit，只识别 [Barcode.FORMAT_QR_CODE]。
 *
 * 归属 core 引擎层（与 `core:webview` / `core:image-editor` 同类）：feature 之间不能互相
 * 依赖，因此这类「平台相关 UI 能力」必须有共享落点，不能留在某个 feature 内。
 *
 * 职责边界：
 * - **负责**：CAMERA 权限申请、生命周期绑定、识别到后关闭分析器并只回调一次 [onResult]；
 * - **不负责**结果展示（提示、弹窗、后续业务），这些由调用方决定，
 *   避免引擎层夹带业务 UI。
 *
 * 调用方可用 [overlay] 在预览之上绘制取景框、扫描线、状态指示器等自有装饰；
 * 若自带装饰已足够表达「识别到了」，可用 [drawBoundingBox] = false 关掉引擎自带的黄框。
 * 两个参数都有默认值，不影响既有调用方（如 demo）。
 *
 * 识别成功或失败后分析器会被关闭（保证只回调一次）。需要重新扫描时，调用方递增
 * [restartKey] 即可重建 [AndroidView] 并重新注册分析器；当前会话的相机在重建/离开时
 * 会解绑，不会在后台继续采集。
 */
@Composable
fun QrCodeScannerContainer(
    onResult: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPermissionDenied: () -> Unit = {},
    drawBoundingBox: Boolean = true,
    restartKey: Any? = null,
    overlay: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            hasPermission = true
        } else {
            onPermissionDenied()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) requestPermission.launch(Manifest.permission.CAMERA)
    }

    if (!hasPermission) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var scanner by remember { mutableStateOf<BarcodeScanner?>(null) }
    // 跨重启复用同一个 controller：连接池/线程池不必反复创建，重启时只需重新注册分析器。
    val cameraController = remember { LifecycleCameraController(context) }

    DisposableEffect(cameraController) {
        onDispose {
            cameraController.clearImageAnalysisAnalyzer()
            cameraController.unbind()
            scanner?.close()
        }
    }

    Box(modifier = modifier) {
        key(restartKey) {
            AndroidView(
                modifier = Modifier.matchParentSize(),
                factory = { ctx ->
                    PreviewView(ctx).also { previewView ->
                        val options = BarcodeScannerOptions.Builder()
                            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                            .build()
                        scanner = BarcodeScanning.getClient(options).also { barcodeScanner ->
                            cameraController.setImageAnalysisAnalyzer(
                                ContextCompat.getMainExecutor(ctx),
                                MlKitAnalyzer(
                                    listOf(barcodeScanner),
                                    COORDINATE_SYSTEM_ORIGINAL,
                                    ContextCompat.getMainExecutor(ctx),
                                ) { result: MlKitAnalyzer.Result? ->
                                    val barcode = result?.getValue(barcodeScanner)?.firstOrNull()
                                        ?: return@MlKitAnalyzer
                                    // 先关闭分析器再回调，确保只回调一次且回调期间不再收到新帧
                                    barcodeScanner.close()
                                    deliverBarcode(barcode, previewView, drawBoundingBox, onResult)
                                },
                            )
                        }
                        cameraController.bindToLifecycle(lifecycleOwner)
                        previewView.controller = cameraController
                    }
                },
                onRelease = {
                    // 会话结束（重启或离开页面）：解绑并释放，避免相机在后台继续采集
                    cameraController.clearImageAnalysisAnalyzer()
                    cameraController.unbind()
                    scanner?.close()
                },
            )
        }
        overlay()
    }
}

/**
 * 识别结果落 UI：画可选黄框并回调内容。
 *
 * 抽出来是为了让 [QrCodeScannerContainer] 保持在 detekt 的 80 行阈值内。
 */
private fun deliverBarcode(
    barcode: Barcode,
    previewView: PreviewView,
    drawBoundingBox: Boolean,
    onResult: (String) -> Unit,
) {
    val content = resolveQrContent(
        isUrl = barcode.valueType == Barcode.TYPE_URL,
        url = barcode.url?.url,
        rawValue = barcode.rawValue,
    )
    val rect = barcode.boundingBox
    if (drawBoundingBox && rect != null) {
        previewView.overlay.clear()
        previewView.overlay.add(QrCodeDrawable(content.orEmpty(), rect))
    }
    content?.let(onResult)
}
