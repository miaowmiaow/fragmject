package com.example.fragmject.feature.authenticator.scanner

import androidx.camera.core.ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
 * 归属 `feature:authenticator:impl` 的 scanner 子包（2026-12 由 `:core:qrscanner` 并入）：
 * 唯一消费方是认证器的扫码导入；CameraX / ML Kit 的独占由规则 34 收窄到本子包路径强制，
 * 其它 feature 与认证器其余代码仍不得直接引入这些 SDK。
 *
 * ============================ 权限与会话都交给 [state] ============================
 * - 权限：未授权时本容器**不渲染相机**，由调用方按 `state.permissionStatus` 展示引导卡片；
 *   权限请求、永久拒绝判定、跳系统设置都在 [rememberQrScannerSession] 里，只有一份实现。
 * - 会话：识别成功后分析器会被关闭；需要重扫时调用 `state.restart()`，重建细节（AndroidView
 *   的 key）在容器内部，调用方不再需要自己维护 restartKey。
 *
 * 职责边界：
 * - **负责**：生命周期绑定、识别后关闭分析器并只回调一次 [onResult]；
 * - **不负责**结果展示（提示、弹窗、后续业务），这些由调用方决定，
 *   避免引擎层夹带业务 UI。
 *
 * 调用方可用 [overlay] 在预览之上绘制取景框、扫描线、状态指示器等自有装饰；
 * 若自带装饰已足够表达「识别到了」，可用 [drawBoundingBox] = false 关掉引擎自带的黄框。
 */
@Composable
fun QrCodeScannerContainer(
    state: QrScannerSession,
    onResult: (String) -> Unit,
    modifier: Modifier = Modifier,
    drawBoundingBox: Boolean = true,
    overlay: @Composable () -> Unit = {},
) {
    if (!state.permissionStatus.isGranted) return

    val context = LocalContext.current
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
        key(state.restartToken) {
            AndroidView(
                modifier = Modifier.matchParentSize(),
                factory = { ctx ->
                    state.onScanStarted()
                    PreviewView(ctx).also { previewView ->
                        runCatching {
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
                                        state.onScanDelivered()
                                        deliverBarcode(barcode, previewView, drawBoundingBox, onResult)
                                    },
                                )
                            }
                            cameraController.bindToLifecycle(lifecycleOwner)
                            previewView.controller = cameraController
                        }.onFailure { error ->
                            // 相机被占用 / 无可用相机：交给调用方提示，而不是静默黑屏
                            state.onCameraError(error.message ?: "相机启动失败")
                        }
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
