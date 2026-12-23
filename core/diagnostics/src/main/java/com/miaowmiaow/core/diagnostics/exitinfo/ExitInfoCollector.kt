package com.miaowmiaow.core.diagnostics.exitinfo

import java.util.UUID
import kotlin.math.abs
import com.miaowmiaow.core.diagnostics.crash.CrashAppInfo
import com.miaowmiaow.core.diagnostics.crash.CrashDeviceInfo
import com.miaowmiaow.core.diagnostics.crash.CrashEnvelope
import com.miaowmiaow.core.diagnostics.crash.CrashEnvelopeEncoder
import com.miaowmiaow.core.diagnostics.crash.CrashExitInfo
import com.miaowmiaow.core.diagnostics.crash.CrashJsonCodec
import com.miaowmiaow.core.diagnostics.crash.CrashKind
import com.miaowmiaow.core.diagnostics.crash.CrashProcessInfo
import com.miaowmiaow.core.diagnostics.crash.CrashSource
import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys
import com.miaowmiaow.core.diagnostics.redaction.CrashRedactor
import com.miaowmiaow.core.diagnostics.store.CrashFileStore

/**
 * 系统退出信息采集器（API 30+ 由 [AndroidExitInfoSource] 提供数据）。
 *
 * 两条硬规则：
 * 1. 只接收 `max(lastScanAt, captureResumedAt)` 之后产生的退出信息：关闭捕获期间发生的退出，
 *    即使系统保留了记录，也不会在重新开启后补录；
 * 2. 与 Java handler 已落盘的记录按 `pid + 时间窗` 关联，避免同一次崩溃出现两条。
 */
// 采集所需依赖较多但均已独立可测；拆成参数对象只会增加转发层。
@Suppress("LongParameterList")
internal class ExitInfoCollector(
    private val store: CrashFileStore,
    private val codec: CrashJsonCodec,
    private val redactor: CrashRedactor,
    private val appInfo: CrashAppInfo,
    private val deviceInfo: CrashDeviceInfo,
    private val processName: String,
    private val clock: () -> Long,
    private val source: ExitInfoSource,
) {

    fun collect() {
        if (!store.isCaptureEnabled()) return
        val state = store.readState() ?: return
        val threshold = maxOf(state.lastScanAtMillis, state.captureResumedAtMillis)
        val scanStartedAt = clock()
        val existing = loadExistingEnvelopes()
        val records = try {
            source.read()
        } catch (_: Throwable) {
            emptyList()
        }
        records.forEach { record ->
            if (!store.isCaptureEnabled()) return
            if (record.processName != null && record.processName != processName) return@forEach
            if (record.timestampMillis <= threshold) return@forEach
            val kind = ExitInfoMapper.kindOf(record.reason) ?: return@forEach
            if (hasRecentJavaCrash(existing, record.pid, record.timestampMillis)) return@forEach
            val envelope = buildEnvelope(record, kind)
            val json = CrashEnvelopeEncoder.encodeWithinLimit(envelope, codec, redactor) ?: return@forEach
            store.writeCrash(envelope, json)
        }
        store.advanceLastScanAt(scanStartedAt)
    }

    private fun loadExistingEnvelopes(): List<CrashEnvelope> =
        store.listCrashFiles().mapNotNull { file ->
            try {
                codec.decode(file.readText(Charsets.UTF_8))
            } catch (_: Throwable) {
                null
            }
        }

    private fun hasRecentJavaCrash(existing: List<CrashEnvelope>, pid: Int, timestampMillis: Long): Boolean =
        existing.any { envelope ->
            envelope.source == CrashSource.JAVA &&
                envelope.process.pid == pid &&
                abs(envelope.capturedAtMillis - timestampMillis) <= CrashStorageKeys.DEDUPE_WINDOW_MILLIS
        }

    private fun buildEnvelope(record: ExitInfoRecord, kind: CrashKind): CrashEnvelope = CrashEnvelope(
        crashId = UUID.randomUUID().toString(),
        capturedAtMillis = record.timestampMillis,
        source = CrashSource.EXIT_INFO,
        kind = kind,
        app = appInfo,
        device = deviceInfo,
        process = CrashProcessInfo(
            name = record.processName ?: processName,
            pid = record.pid,
            threadName = "exit_info",
            threadId = -1L,
            foreground = record.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE,
        ),
        exitInfo = CrashExitInfo(
            reason = ExitInfoMapper.reasonName(record.reason),
            status = record.status,
            description = redactor.redactAndTruncate(record.description, CrashStorageKeys.MAX_EXIT_DESCRIPTION_BYTES),
            timestampMillis = record.timestampMillis,
            trace = record.trace?.takeIf { it.isNotBlank() }?.let { trace ->
                redactor.redactAndTruncate(trace, CrashStorageKeys.MAX_EXIT_TRACE_BYTES)
            },
        ),
    )
}
