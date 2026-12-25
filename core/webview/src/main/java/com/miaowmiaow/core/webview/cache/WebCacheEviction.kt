package com.miaowmiaow.core.webview.cache

import android.util.Log
import java.io.File

/** 缓存容量维护：按 mtime 淘汰最旧条目，只在溢出时遍历文件系统。 */
internal object WebCacheEviction {

    private const val TAG = "WebCacheEviction"

    /**
     * 当目录下文件数超过 [maxFiles] 或总字节数超过 [maxBytes] 时，
     * 按文件最后修改时间（mtime）升序淘汰最旧文件，直到同时满足两个上限。
     *
     * `.meta` 旁注不单独计数/计量：随所属数据文件一起删除。
     */
    fun byMtime(dirs: List<File>, maxFiles: Int, maxBytes: Long, gate: Any) {
        try {
            val files = dirs.flatMap { it.listFiles().orEmpty().asList() }.filterNot {
                val name = it.name
                name.endsWith(WebHtmlCacheMeta.SUFFIX) || name.endsWith(".part") || name.endsWith(HTML_TMP_SUFFIX)
            }
            evictionCandidates(files, maxFiles, maxBytes).forEach { file ->
                // HTML 正文与旁注的删除也不与打开流、提交交错。遍历和排序在闸门之外。
                synchronized(gate) {
                    file.delete()
                    WebHtmlCacheMeta.delete(file.parent.orEmpty(), file.name)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "evictByMtime failed", e)
        }
    }
}

/**
 * 计算需要淘汰的文件：按 mtime 升序，直到文件数与总字节数都满足上限。
 *
 * 纯函数（只读 `lastModified` / `length`），便于 JVM 单测；删除与 `.meta` 清理留在调用方。
 */
internal fun evictionCandidates(files: List<File>, maxFiles: Int, maxBytes: Long): List<File> {
    if (files.isEmpty()) return emptyList()
    // 先一次性取出 mtime / size 再排序：选择器不能放在 sortedBy 里反复 stat
    val entries = files.map { file -> Triple(file, file.lastModified(), file.length()) }
    var totalBytes = entries.sumOf { it.third }
    var excessFiles = (entries.size - maxFiles).coerceAtLeast(0)
    if (excessFiles == 0 && totalBytes <= maxBytes) return emptyList()

    val victims = ArrayList<File>()
    for ((file, _, size) in entries.sortedBy { it.second }) {
        if (excessFiles <= 0 && totalBytes <= maxBytes) break
        totalBytes -= size
        excessFiles--
        victims += file
    }
    return victims
}
