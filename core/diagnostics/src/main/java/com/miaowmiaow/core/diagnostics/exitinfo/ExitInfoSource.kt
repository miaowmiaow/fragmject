package com.miaowmiaow.core.diagnostics.exitinfo

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.ByteArrayOutputStream
import com.miaowmiaow.core.diagnostics.crash.CrashKind
import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys

/** 与 Android 框架解耦的退出记录，便于用 JVM 单测验证过滤/去重逻辑。 */
internal data class ExitInfoRecord(
    val reason: Int,
    val status: Int,
    val description: String?,
    val timestampMillis: Long,
    val pid: Int,
    val processName: String?,
    val importance: Int,
    val trace: String?,
)

internal interface ExitInfoSource {
    fun read(): List<ExitInfoRecord>
}

internal object ExitInfoMapper {
    const val REASON_CRASH = "CRASH"
    const val REASON_CRASH_NATIVE = "CRASH_NATIVE"
    const val REASON_ANR = "ANR"

    /** 只收本应用真正的崩溃/ANR；`SIGNALED`、低内存、用户强杀等一律不进崩溃记录。 */
    fun kindOf(reason: Int): CrashKind? = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> CrashKind.JAVA
        ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.NATIVE
        ApplicationExitInfo.REASON_ANR -> CrashKind.ANR
        else -> null
    }

    fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> REASON_CRASH
        ApplicationExitInfo.REASON_CRASH_NATIVE -> REASON_CRASH_NATIVE
        ApplicationExitInfo.REASON_ANR -> REASON_ANR
        else -> "UNKNOWN"
    }
}

/** 读取本应用自身的系统退出信息；trace 仅 API 31+ 尝试读取，缺失/异常降级为 null。 */
internal class AndroidExitInfoSource(private val context: Context) : ExitInfoSource {

    override fun read(): List<ExitInfoRecord> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return emptyList()
        val exits = try {
            // pid=0 / maxNum=0：本应用全部进程、全部可用历史记录；下方再按 processName 过滤。
            activityManager.getHistoricalProcessExitReasons(context.packageName, 0, 0)
        } catch (_: Throwable) {
            return emptyList()
        }
        return exits.mapNotNull { info ->
            try {
                ExitInfoRecord(
                    reason = info.reason,
                    status = info.status,
                    description = info.description,
                    timestampMillis = info.timestamp,
                    pid = info.pid,
                    processName = info.processName,
                    importance = info.importance,
                    trace = readTrace(info),
                )
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun readTrace(info: ApplicationExitInfo): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            val bytes = readTraceBytes(info.traceInputStream)
            bytes?.let(ExitTraceSanitizer::extract)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readTraceBytes(input: java.io.InputStream?): ByteArray? {
        if (input == null) return null
        return input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(TRACE_BUFFER_BYTES)
            var total = 0
            while (total < CrashStorageKeys.MAX_EXIT_TRACE_READ_BYTES) {
                val remaining = CrashStorageKeys.MAX_EXIT_TRACE_READ_BYTES - total
                val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
                if (read <= 0) break
                output.write(buffer, 0, read)
                total += read
            }
            output.toByteArray()
        }
    }

    private companion object {
        const val TRACE_BUFFER_BYTES = 8 * 1024
    }
}
