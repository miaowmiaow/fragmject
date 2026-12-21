package com.example.fragmject.core.android.platform.file

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader

/**
 * FileUtils 拆分文件之二：流读写。
 *
 * [readStreamBytesInternal] 当流提前结束时返回的 buffer 后段全为 0，已改为 `copyOf(offset)` 裁剪；
 * 全部 `e.printStackTrace()` 替换为 `Log.e(TAG, msg, e)`，与项目统一日志范式保持一致。
 */
private const val TAG = "FileUtils"

internal fun readStreamBytesInternal(inputStream: InputStream?, readCount: Int): ByteArray? {
    if (inputStream == null) {
        return null
    }
    var count = readCount
    try {
        if (count <= 0) {
            count = inputStream.available()
        }
        val buffer = ByteArray(count)
        var temp: Int
        var offset = 0
        var maxTime = 10000
        while (offset < count) {
            if (maxTime < 0) {
                throw IOException("failed to complete after 10000 reads;")
            }
            temp = inputStream.read(buffer, offset, count - offset)
            if (temp < 0) {
                break
            }
            offset += temp
            maxTime--
        }
        // 之前直接返回 buffer，当流末尾提前结束时尾部全为 0，
        // 这里仅返回真实读取到的字节数。
        return if (offset == count) buffer else buffer.copyOf(offset)
    } catch (e: Exception) {
        Log.e(TAG, "readStreamBytes failed", e)
        quickCloseInternal(inputStream)
    }
    return null
}

internal fun readAssetStringInternal(context: Context, fileName: String): String {
    // 先检查存在性：不存在时直接返回空串，避免 assets.open 抛 FileNotFoundException 并打错误日志。
    if (!assetExists(context, fileName)) {
        return ""
    }
    val sb = StringBuilder()
    var inputStream: InputStream? = null
    var bufferedReader: BufferedReader? = null
    try {
        inputStream = context.assets.open(fileName)
        bufferedReader = BufferedReader(InputStreamReader(inputStream))
        var line: String?
        do {
            line = bufferedReader.readLine()
            if (line != null) {
                sb.append(line)
            }
        } while (line != null)
    } catch (e: Exception) {
        Log.e(TAG, "readAssetString failed: $fileName", e)
    } finally {
        // 之前只在 catch 里关闭流，成功路径会泄露 asset 文件句柄。
        quickCloseInternal(bufferedReader)
        quickCloseInternal(inputStream)
    }
    return sb.toString()
}

/** 判断 assets 下是否存在指定文件；通过列举父目录实现，不触发 open 异常。 */
internal fun assetExists(context: Context, fileName: String): Boolean {
    val normalized = fileName.trimStart('/')
    if (normalized.isEmpty()) return false
    val slash = normalized.lastIndexOf('/')
    val dir = if (slash >= 0) normalized.substring(0, slash) else ""
    val name = if (slash >= 0) normalized.substring(slash + 1) else normalized
    return try {
        context.assets.list(dir)?.contains(name) == true
    } catch (_: Exception) {
        false
    }
}

internal fun quickCloseInternal(closeable: Closeable?) {
    if (closeable != null) {
        try {
            closeable.close()
        } catch (e: Exception) {
            Log.e(TAG, "quickClose failed", e)
        }
    }
}
