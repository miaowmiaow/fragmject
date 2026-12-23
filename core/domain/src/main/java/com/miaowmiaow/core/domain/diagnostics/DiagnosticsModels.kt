package com.miaowmiaow.core.domain.diagnostics

enum class DiagnosticsCrashSource { JAVA, EXIT_INFO }

enum class DiagnosticsCrashKind { JAVA, NATIVE, ANR, UNKNOWN }

/** 诊断页列表项：只含展示所需摘要，不携带整段堆栈。 */
data class DiagnosticsLog(
    val id: String,
    val capturedAtMillis: Long,
    val source: DiagnosticsCrashSource,
    val kind: DiagnosticsCrashKind,
    val exceptionClass: String?,
    val sizeBytes: Long,
)

data class DiagnosticsState(
    val captureEnabled: Boolean = true,
    val logs: List<DiagnosticsLog> = emptyList(),
    val totalBytes: Long = 0L,
    /** 最近一次 refresh 是否失败（IO 异常等），供页面展示错误态。 */
    val loadFailed: Boolean = false,
)

/** 预览/导出用完整内容：`previewText` 供展示与 GitHub 分享，`jsonText` 供离线 retrace。 */
data class DiagnosticsLogDetail(
    val id: String,
    val previewText: String,
    val jsonText: String,
)
