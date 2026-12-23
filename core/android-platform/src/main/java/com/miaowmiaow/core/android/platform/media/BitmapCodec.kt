package com.miaowmiaow.core.android.platform.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 图片编解码能力：Base64 / Bitmap 解码与 PNG 重编码。
 *
 * 供 data 层（MediaRepository 实现）复用，避免其直接触碰 android.graphics / android.util.Base64。
 */
object BitmapCodec {

    /** Base64 字符串长度上限（约 3.7MB 原始字节）。 */
    private const val MAX_BASE64_LENGTH = 5 * 1024 * 1024

    /** 目标最长边上限（ARGB_8888 下约 16MB；编辑器还会持有旋转副本与图层）。 */
    private const val MAX_EDGE_PX = 2048

    /**
     * 将 base64（兼容 `data:image/...;base64,` 前缀）解码为 PNG 字节。
     *
     * 超长输入拒绝；大图先读尺寸再按 [MAX_EDGE_PX] 与堆上限取较小目标降采样，
     * 解码失败或压缩失败时抛出 [IllegalArgumentException]。
     */
    fun base64ToPngBytes(base64: String): ByteArray {
        require(base64.length <= MAX_BASE64_LENGTH) { "image base64 too large" }
        val pure = base64.substringAfter(",", base64)
        val bytes = Base64.decode(pure, Base64.NO_WRAP)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("decode bitmap failed")
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight)
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IllegalArgumentException("decode bitmap failed")
        try {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            return baos.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    /** 按目标最长边与堆上限取较小值计算 2 的幂采样率。 */
    private fun computeInSampleSize(width: Int, height: Int): Int {
        val maxMemory = Runtime.getRuntime().maxMemory()
        // 按每像素 4 字节、最多占用 1/4 堆估算可接受的最长边
        val heapEdge = sqrt((maxMemory / 4L) / 4.0).toInt().coerceAtLeast(256)
        val targetEdge = min(MAX_EDGE_PX, heapEdge)
        val longEdge = max(width, height)
        var sample = 1
        while (longEdge / sample > targetEdge) sample *= 2
        return sample
    }
}
