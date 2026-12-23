package com.miaowmiaow.core.diagnostics.crash

import java.time.Instant

/**
 * 把落盘信封渲染成可读文本，供预览与复制到 GitHub issue。
 *
 * 只输出信封已有字段；不再访问系统/账号信息。文本可能被用户直接粘贴到公开 issue，
 * 因此调用方必须把预览放在分享之前。
 */
internal object CrashReportFormatter {

    fun format(envelope: CrashEnvelope): String = buildString(1024) {
        appendLine("崩溃时间: ${Instant.ofEpochMilli(envelope.capturedAtMillis)}")
        appendLine("来源: ${sourceLabel(envelope.source)}")
        appendLine("类型: ${kindLabel(envelope.kind)}")
        appendLine(
            "应用: ${envelope.app.versionName} (${envelope.app.versionCode}) ${envelope.app.buildType}",
        )
        appendLine("构建标识: ${envelope.app.buildId}")
        val device = envelope.device
        appendLine(
            "设备: ${device.manufacturer} ${device.model} / Android API ${device.sdkInt} / " +
                device.abis.joinToString(",").ifEmpty { CrashDeviceInfo.UNKNOWN },
        )
        val process = envelope.process
        appendLine("进程: ${process.name} (pid=${process.pid})")
        appendLine("线程: ${process.threadName} (id=${process.threadId})")
        appendLine("前台: ${process.foreground}")
        envelope.exception?.let { exception ->
            appendLine("异常: ${exception.className}: ${exception.message.orEmpty()}")
            appendLine("--- 堆栈 ---")
            appendLine(exception.stack ?: "<无堆栈>")
        }
        envelope.exitInfo?.let { exit ->
            appendLine("--- 系统退出信息 ---")
            appendLine("原因: ${exit.reason}")
            appendLine("状态: ${exit.status}")
            appendLine("描述: ${exit.description.orEmpty()}")
            appendLine("系统记录时间: ${Instant.ofEpochMilli(exit.timestampMillis)}")
            exit.trace?.takeIf { it.isNotBlank() }?.let { trace ->
                appendLine("--- 退出轨迹 ---")
                appendLine(trace)
            }
        }
    }

    private fun sourceLabel(source: CrashSource): String = when (source) {
        CrashSource.JAVA -> "Java 未捕获异常"
        CrashSource.EXIT_INFO -> "系统退出信息"
    }

    private fun kindLabel(kind: CrashKind): String = when (kind) {
        CrashKind.JAVA -> "Java 崩溃"
        CrashKind.NATIVE -> "Native 崩溃"
        CrashKind.ANR -> "ANR"
        CrashKind.UNKNOWN -> "未知"
    }
}
