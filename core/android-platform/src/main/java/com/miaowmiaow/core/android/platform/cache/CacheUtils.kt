package com.miaowmiaow.core.android.platform.cache


import android.content.Context
import com.miaowmiaow.core.android.platform.file.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object CacheUtils {

    fun getDirFile(context: Context, name: String): File {
        return if (FileUtils.isSDCardAlive()) {
            File(context.externalCacheDir, name).apply { mkdirs() }
        } else {
            File(context.cacheDir, name).apply { mkdirs() }
        }
    }

    fun getDirPath(context: Context, name: String): String {
        return getDirFile(context, name).absolutePath
    }

    /**
     * 固定落在 internal `cacheDir` 的子目录（不随 SD 卡切换）。
     *
     * 用于**内容本身可能含身份信息**的缓存：外置缓存目录（`externalCacheDir`）在部分设备上
     * 对 shell / 备份工具可读，保护强度低于 internal storage。
     */
    fun getInternalDirFile(context: Context, name: String): File {
        return File(context.cacheDir, name).apply { mkdirs() }
    }

    fun getInternalDirPath(context: Context, name: String): String {
        return getInternalDirFile(context, name).absolutePath
    }

    suspend fun getTotalSize(context: Context): String {
        return withContext(Dispatchers.IO) {
            var cacheSize = FileUtils.getSize(context.cacheDir)
            if (FileUtils.isSDCardAlive()) {
                context.externalCacheDir?.apply {
                    cacheSize += FileUtils.getSize(this)
                }
            }
            FileUtils.formatSize(cacheSize.toDouble())
        }
    }

    /**
     * 清理缓存目录，保留 [protectedNames] 中列出的子目录。
     *
     * 这些目录由进程内单例长期持有（Coil DiskCache、OkHttp 磁盘缓存），
     * 整体删除会破坏其索引/锁，因此必须排除。
     *
     * 注：本函数的清理范围与 [getTotalSize] 的统计范围由此出现差异（统计含常驻目录，
     * 清理不含）。若要求二者一致，需改造统计口径；当前取舍是「宁可少删，不可删坏」。
     */
    suspend fun clearAllCache(
        context: Context,
        protectedNames: Set<String> = emptySet(),
    ) {
        withContext(Dispatchers.IO) {
            deleteChildren(context.cacheDir, protectedNames)
            if (FileUtils.isSDCardAlive()) {
                deleteChildren(context.externalCacheDir, protectedNames)
            }
        }
    }

    /**
     * 删除目录下除 [protectedNames] 外的全部内容（目录本身保留）。
     *
     * 子目录只清内容、保留子目录自身：与修复前「清空缓存但 cacheDir 下子目录仍存在」的效果一致，
     * 避免把 Chromium 等第三方放在 cacheDir 下的目录整体移除。
     */
    private fun deleteChildren(dir: File?, protectedNames: Set<String>) {
        val target = dir ?: return
        target.listFiles()?.forEach { child ->
            if (child.name !in protectedNames) {
                if (child.isDirectory) FileUtils.deleteContents(child) else FileUtils.delete(child)
            }
        }
    }

}
