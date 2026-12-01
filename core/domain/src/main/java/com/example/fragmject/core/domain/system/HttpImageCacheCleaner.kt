package com.example.fragmject.core.domain.system

/**
 * 安全清理 OkHttp 磁盘缓存与 Coil 内存/磁盘缓存。
 *
 * 不能直接删目录：两者由进程内单例持有打开的文件与索引，必须走 `evictAll` / `clear`。
 */
interface HttpImageCacheCleaner {
    suspend fun clearCaches()
}
