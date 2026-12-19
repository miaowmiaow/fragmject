package com.example.fragmject.core.webview.cache

import android.util.Log
import java.io.File
import java.util.Properties

/**
 * HTML 缓存旁注：记录原始响应的 Content-Type（含 charset）。
 *
 * 缓存命中时响应头已丢失，不回填 charset 会让 GBK 等非 UTF-8 页面乱码。
 */
internal object WebHtmlCacheMeta {

    /** 旁注文件后缀；淘汰时随数据文件一起删除。 */
    const val SUFFIX = ".meta"

    private const val KEY_CONTENT_TYPE = "contentType"
    private const val TAG = "WebHtmlCacheMeta"

    fun file(cachePath: String, fileName: String): File = File(cachePath, fileName + SUFFIX)

    fun delete(cachePath: String, fileName: String) {
        file(cachePath, fileName).delete()
    }

    fun write(cachePath: String, fileName: String, contentType: String?) {
        // 写入失败只影响 charset 回填，不影响缓存本身是否可用
        runCatching {
            val meta = Properties().apply { setProperty(KEY_CONTENT_TYPE, contentType.orEmpty()) }
            file(cachePath, fileName).outputStream().use { meta.store(it, null) }
        }.onFailure { Log.w(TAG, "writeMeta failed: $fileName", it) }
    }

    fun read(cachePath: String, fileName: String): String? = runCatching {
        val meta = file(cachePath, fileName)
        if (!meta.isFile) {
            null
        } else {
            Properties().apply { meta.inputStream().use { load(it) } }
                .getProperty(KEY_CONTENT_TYPE)
                ?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()
}
