package com.miaowmiaow.core.diagnostics.store

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.miaowmiaow.core.diagnostics.crash.CrashEnvelope
import com.miaowmiaow.core.diagnostics.crash.CrashQuotaPolicy
import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys

/** 扫描游标与恢复捕获的基线时间；由非崩溃路径读写，崩溃处理器不读取本状态。 */
internal data class CrashCaptureState(
    val lastScanAtMillis: Long,
    val captureResumedAtMillis: Long,
)

/**
 * 本地崩溃文件仓库。
 *
 * 并发约定：
 * - 崩溃写使用唯一文件名 + 临时文件 + 原子重命名，且**不获取** [lock]，避免崩溃线程被清理任务阻塞；
 * - 关闭捕获时先落 `capture.disabled`，再删文件/状态，并保留 `cleanup.pending` 供下次启动再清；
 * - 清理/切换/状态写入走 [lock]；与崩溃写之间的竞态由 marker + 清理标志兜底。
 */
internal class CrashFileStore(
    private val rootDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val crashDir = File(rootDir, CrashStorageKeys.CRASHES_DIR)
    private val disabledMarker = File(rootDir, CrashStorageKeys.CAPTURE_DISABLED_MARKER)
    private val cleanupMarker = File(rootDir, CrashStorageKeys.CLEANUP_PENDING_MARKER)
    private val stateFile = File(rootDir, CrashStorageKeys.STATE_FILE)
    private val lock = Any()

    fun isCaptureEnabled(): Boolean = !disabledMarker.exists()

    fun ensureInitialized() {
        synchronized(lock) {
            ensureDirs()
            if (isCaptureEnabled() && !cleanupMarker.exists() && !stateFile.exists()) {
                val now = clock()
                writeStateLocked(CrashCaptureState(now, now))
            }
        }
    }

    /** 首次启动/升级后的异步初始化：清理禁用期间残留、裁剪旧文件、清理过期临时文件。 */
    fun onStartupBackground() {
        synchronized(lock) {
            ensureDirs()
            if (!isCaptureEnabled()) {
                ensureMarker(cleanupMarker)
                deleteCrashFilesLocked()
                stateFile.delete()
                return
            }
            if (cleanupMarker.exists()) {
                // 上次关闭/重开流程被进程死亡打断：先彻底清理，再以当前时间为新基线。
                deleteCrashFilesLocked()
                stateFile.delete()
                cleanupMarker.delete()
                val now = clock()
                writeStateLocked(CrashCaptureState(now, now))
                return
            }
            val now = clock()
            if (readStateLocked() == null) writeStateLocked(CrashCaptureState(now, now))
            pruneLocked(now)
            cleanupStaleTempsLocked(now)
        }
    }

    /** 切换捕获开关；返回 false 表示 marker/状态写入失败，调用方不得假定开关已生效。 */
    fun setCaptureEnabled(enabled: Boolean): Boolean {
        synchronized(lock) {
            ensureDirs()
            return if (enabled) enableLocked() else disableLocked()
        }
    }

    /** 用户手动清除日志：删文件但保留捕获状态；推进扫描游标避免重开后被旧退出信息“复活”。 */
    fun clearCrashFilesAndAdvanceScan(): Boolean {
        synchronized(lock) {
            val filesDeleted = deleteCrashFilesLocked()
            if (isCaptureEnabled() && !cleanupMarker.exists()) {
                val now = clock()
                val state = readStateLocked() ?: CrashCaptureState(now, now)
                writeStateLocked(state.copy(lastScanAtMillis = maxOf(state.lastScanAtMillis, now)))
            }
            return filesDeleted
        }
    }

    fun listCrashFiles(): List<File> =
        crashDir.listFiles { file ->
            file.isFile && file.name.startsWith(CrashStorageKeys.CRASH_FILE_PREFIX) &&
                file.name.endsWith(CrashStorageKeys.CRASH_FILE_SUFFIX)
        }?.sortedByDescending { it.name }.orEmpty()

    fun resolveCrashFile(fileName: String): File? {
        if (!isSafeCrashFileName(fileName)) return null
        val file = File(crashDir, fileName)
        return file.takeIf { it.isFile }
    }

    /**
     * 崩溃路径写盘：不持有 [lock]；marker 检查与写入之间若发生关闭捕获，
     * 残留文件由 cleanup 标志在下次启动删除且永远不会被列表/分享。
     */
    fun writeCrash(envelope: CrashEnvelope, json: String): Boolean {
        if (!isCaptureEnabled()) return false
        val fileName = crashFileName(envelope)
        val temp = File(crashDir, "$fileName${CrashStorageKeys.TEMP_FILE_SUFFIX}")
        val target = File(crashDir, fileName)
        return try {
            if (!crashDir.exists() && !crashDir.mkdirs()) return false
            if (!isCaptureEnabled()) return false
            FileOutputStream(temp).use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            moveAtomically(temp, target)
            true
        } catch (_: Throwable) {
            try {
                temp.delete()
            } catch (_: Throwable) {
                // 清理失败不影响崩溃链；残留 tmp 由后续启动清理。
            }
            false
        }
    }

    fun readState(): CrashCaptureState? = synchronized(lock) { readStateLocked() }

    /** 退出信息扫描完成后推进游标；关闭捕获/清理中不重建状态文件。 */
    fun advanceLastScanAt(scanStartedAtMillis: Long): Boolean {
        synchronized(lock) {
            if (!isCaptureEnabled() || cleanupMarker.exists()) return false
            val state = readStateLocked() ?: return false
            return writeStateLocked(state.copy(lastScanAtMillis = maxOf(state.lastScanAtMillis, scanStartedAtMillis)))
        }
    }

    private fun enableLocked(): Boolean {
        if (isCaptureEnabled() && !cleanupMarker.exists()) return true
        val cleaned = deleteCrashFilesLocked()
        stateFile.delete()
        if (!cleaned) return false
        cleanupMarker.delete()
        disabledMarker.delete()
        if (!isCaptureEnabled()) return false
        val now = clock()
        return writeStateLocked(CrashCaptureState(now, now))
    }

    private fun disableLocked(): Boolean {
        if (!isCaptureEnabled()) {
            ensureMarker(cleanupMarker)
            deleteCrashFilesLocked()
            stateFile.delete()
            return true
        }
        // 先确认 marker 已落盘，再删除历史日志；marker 写失败时保持开启，避免“日志删了但仍在抓”。
        if (!ensureMarker(disabledMarker)) return false
        ensureMarker(cleanupMarker)
        deleteCrashFilesLocked()
        stateFile.delete()
        return true
    }

    private fun deleteCrashFilesLocked(): Boolean {
        var allDeleted = true
        crashDir.listFiles()?.forEach { file ->
            if (file.isFile && !file.delete() && file.exists()) allDeleted = false
        }
        return allDeleted
    }

    private fun pruneLocked(nowMillis: Long) {
        val entries = listCrashFiles().map { file ->
            CrashQuotaPolicy.Entry(
                fileName = file.name,
                capturedAtMillis = capturedAtFromName(file.name) ?: file.lastModified(),
                sizeBytes = file.length(),
            )
        }
        val remove = CrashQuotaPolicy.selectForRemoval(entries, nowMillis)
        remove.forEach { fileName -> File(crashDir, fileName).delete() }
    }

    private fun cleanupStaleTempsLocked(nowMillis: Long) {
        crashDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(CrashStorageKeys.TEMP_FILE_SUFFIX) &&
                nowMillis - file.lastModified() > CrashStorageKeys.STALE_TMP_AGE_MILLIS
            ) {
                file.delete()
            }
        }
    }

    private fun readStateLocked(): CrashCaptureState? {
        if (!stateFile.isFile) return null
        return try {
            val values = stateFile.readLines().mapNotNull { line ->
                val index = line.indexOf('=')
                if (index <= 0) null else line.substring(0, index) to line.substring(index + 1)
            }.toMap()
            val lastScan = values[KEY_LAST_SCAN]?.toLongOrNull() ?: return null
            val resumedAt = values[KEY_CAPTURE_RESUMED]?.toLongOrNull() ?: return null
            CrashCaptureState(lastScan, resumedAt)
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeStateLocked(state: CrashCaptureState): Boolean {
        val temp = File(rootDir, "${CrashStorageKeys.STATE_FILE}${CrashStorageKeys.TEMP_FILE_SUFFIX}")
        return try {
            if (!rootDir.exists() && !rootDir.mkdirs()) return false
            val text = "$KEY_LAST_SCAN=${state.lastScanAtMillis}\n$KEY_CAPTURE_RESUMED=${state.captureResumedAtMillis}\n"
            FileOutputStream(temp).use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            moveAtomically(temp, stateFile)
            true
        } catch (_: Throwable) {
            temp.delete()
            false
        }
    }

    private fun ensureDirs() {
        if (!crashDir.exists()) crashDir.mkdirs()
    }

    private fun ensureMarker(marker: File): Boolean = try {
        if (!rootDir.exists()) rootDir.mkdirs()
        marker.writeText("1")
        marker.exists()
    } catch (_: Throwable) {
        false
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath())
        }
    }

    private fun crashFileName(envelope: CrashEnvelope): String {
        val safeId = envelope.crashId.replace(Regex("[^A-Za-z0-9-]"), "_")
        return "${CrashStorageKeys.CRASH_FILE_PREFIX}${envelope.capturedAtMillis}-${envelope.process.pid}-" +
            "$safeId${CrashStorageKeys.CRASH_FILE_SUFFIX}"
    }

    private fun capturedAtFromName(fileName: String): Long? =
        FILE_NAME_PATTERN.matchEntire(fileName)?.groupValues?.getOrNull(1)?.toLongOrNull()

    private fun isSafeCrashFileName(fileName: String): Boolean =
        fileName.startsWith(CrashStorageKeys.CRASH_FILE_PREFIX) &&
            fileName.endsWith(CrashStorageKeys.CRASH_FILE_SUFFIX) &&
            FILE_NAME_PATTERN.matches(fileName)

    private companion object {
        const val KEY_LAST_SCAN = "last_scan_at"
        const val KEY_CAPTURE_RESUMED = "capture_resumed_at"
        val FILE_NAME_PATTERN = Regex("""^crash-(\d+)-(\d+)-([A-Za-z0-9_-]+)\.json$""")
    }
}
