package com.example.fragmject.feature.authenticator.scanner

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * 从相册图片中识别二维码（不依赖相机权限）。
 *
 * 与 [QrCodeScannerContainer] 共用同一套内容解析规则（URL 优先、回退原始值），
 * 只把「相机取景」换成「静态图片」。解码与识别都在 IO 线程执行，调用方在协程里 await 即可。
 *
 * @return 识别到的内容；图片无法解码、没有二维码或识别失败时返回 null。
 */
suspend fun scanQrFromUri(context: Context, uri: Uri): String? {
    val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    val scanner = BarcodeScanning.getClient(options)
    return try {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
        val barcodes = scanner.process(image).awaitOrNull() ?: return null
        barcodes.firstNotNullOfOrNull { barcode ->
            resolveQrContent(
                isUrl = barcode.valueType == Barcode.TYPE_URL,
                url = barcode.url?.url,
                rawValue = barcode.rawValue,
            )
        }
    } catch (e: CancellationException) {
        // 页面离开导致的正常取消：原样抛回，不能降级成「未识别到二维码」
        throw e
    } catch (_: Exception) {
        // 图片损坏 / 无法读取：与「未识别到二维码」同一出口，由调用方提示重试
        null
    } finally {
        scanner.close()
    }
}

/** 把 ML Kit 的 Task 桥接成可取消的挂起调用；失败视为 null，不把异常抛给 UI。 */
private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result -> continuation.resume(result) }
    addOnFailureListener { continuation.resume(null) }
    addOnCanceledListener { continuation.cancel() }
}
