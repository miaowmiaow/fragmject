package com.miaowmiaow.core.diagnostics.crash

/** 构建期注入的应用信息；崩溃信封里的版本与 buildId 必须与 mapping 归档一致。 */
data class CrashAppInfo(
    val versionName: String,
    val versionCode: Long,
    val buildType: String,
    val buildId: String,
)

/** 设备粗粒度信息：只取定位所必需的型号/系统/ABI，不采集任何设备标识。 */
data class CrashDeviceInfo(
    val manufacturer: String,
    val model: String,
    val sdkInt: Int,
    val abis: List<String>,
) {
    companion object {
        const val UNKNOWN = "unknown"
    }
}

data class CrashProcessInfo(
    val name: String,
    val pid: Int,
    val threadName: String,
    val threadId: Long,
    val foreground: Boolean,
)

data class CrashExceptionInfo(
    val className: String,
    val message: String?,
    val stack: String?,
)

/** 来自系统 [android.app.ApplicationExitInfo] 的补充信息，不是安全检测结果。 */
data class CrashExitInfo(
    val reason: String,
    val status: Int,
    val description: String?,
    val timestampMillis: Long,
    val trace: String?,
)

enum class CrashSource { JAVA, EXIT_INFO }

enum class CrashKind { JAVA, NATIVE, ANR, UNKNOWN }

/** 单条崩溃的落盘信封；`schema` 固定为 1，字段只增不改语义。 */
data class CrashEnvelope(
    val schema: Int = SCHEMA_VERSION,
    val crashId: String,
    val capturedAtMillis: Long,
    val source: CrashSource,
    val kind: CrashKind,
    val app: CrashAppInfo,
    val device: CrashDeviceInfo,
    val process: CrashProcessInfo,
    val exception: CrashExceptionInfo? = null,
    val exitInfo: CrashExitInfo? = null,
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/** 列表页使用的轻量摘要（不把整段栈加载进 UI 状态）。 */
data class CrashLogSummary(
    val fileName: String,
    val capturedAtMillis: Long,
    val source: CrashSource,
    val kind: CrashKind,
    val exceptionClass: String?,
    val sizeBytes: Long,
)

/** 预览/导出用的完整内容：`previewText` 供阅读与 GitHub issue，`jsonText` 供离线 retrace。 */
data class CrashLogDetail(
    val summary: CrashLogSummary,
    val previewText: String,
    val jsonText: String,
)
