package com.miaowmiaow.core.diagnostics.crash

/**
 * 崩溃文件淘汰策略（纯函数）。
 *
 * 约束：
 * - 最多保留 30 条、总计不超过 2 MiB、只保留 14 天内；
 * - 按捕获时间从新到旧保留，最新一条即使超限也优先保留（单条上限在写入侧已封顶）；
 * - 任何不满足保留条件的条目都进入“删除集合”，不依赖调用方二次判断。
 */
internal object CrashQuotaPolicy {

    data class Entry(
        val fileName: String,
        val capturedAtMillis: Long,
        val sizeBytes: Long,
    )

    fun selectForRemoval(
        entries: List<Entry>,
        nowMillis: Long,
        maxFiles: Int = CrashStorageKeys.MAX_CRASH_FILES,
        maxTotalBytes: Long = CrashStorageKeys.MAX_TOTAL_BYTES,
        maxAgeMillis: Long = CrashStorageKeys.MAX_AGE_MILLIS,
    ): Set<String> {
        val sorted = entries.sortedWith(compareByDescending<Entry> { it.capturedAtMillis }.thenByDescending { it.fileName })
        val keep = mutableSetOf<String>()
        var keptBytes = 0L
        sorted.forEachIndexed { index, entry ->
            val tooOld = nowMillis - entry.capturedAtMillis > maxAgeMillis
            val overCount = keep.size >= maxFiles
            val overBytes = index > 0 && keptBytes + entry.sizeBytes > maxTotalBytes
            if (!tooOld && !overCount && !overBytes) {
                keep += entry.fileName
                keptBytes += entry.sizeBytes
            }
        }
        return entries.map { it.fileName }.filterNot { it in keep }.toSet()
    }
}
