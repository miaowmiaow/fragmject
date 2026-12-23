package com.miaowmiaow.core.data.repository.diagnostics

import com.miaowmiaow.core.diagnostics.crash.CrashBootstrap
import com.miaowmiaow.core.diagnostics.crash.CrashKind
import com.miaowmiaow.core.diagnostics.crash.CrashLogSummary
import com.miaowmiaow.core.diagnostics.crash.CrashSource
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashKind
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashSource
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLog
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLogDetail
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsRepository
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsState
import com.miaowmiaow.core.domain.result.SimpleResult
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 领域端口实现：把崩溃引擎的同步文件操作切到 IO，并映射为无 Android 依赖的领域模型。
 *
 * 引擎由 `:app` 在 `Application.attachBaseContext` 安装；这里只取已安装实例，
 * 不负责初始化，也不接触文件路径/Context。
 */
@Singleton
class DiagnosticsRepositoryImpl @Inject constructor() : DiagnosticsRepository {

    private val _state = MutableStateFlow(DiagnosticsState())
    override val state: StateFlow<DiagnosticsState> = _state.asStateFlow()

    override suspend fun refresh() {
        try {
            val snapshot = withContext(Dispatchers.IO) {
                val engine = CrashBootstrap.installedOrNull() ?: return@withContext null
                val logs = engine.listLogs().map { it.toDomain() }
                DiagnosticsState(
                    captureEnabled = engine.isCaptureEnabled(),
                    logs = logs,
                    totalBytes = logs.sumOf { it.sizeBytes },
                )
            }
            if (snapshot != null) _state.value = snapshot
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // 读日志失败不应让调用方协程崩溃，转为可展示的错误态
            Log.e("DiagnosticsRepository", "refresh failed", e)
            _state.value = _state.value.copy(loadFailed = true)
        }
    }

    override suspend fun setCaptureEnabled(enabled: Boolean): SimpleResult {
        val engine = CrashBootstrap.installedOrNull()
            ?: return SimpleResult(success = false, message = ENGINE_UNAVAILABLE)
        val success = withContext(Dispatchers.IO) { engine.setCaptureEnabled(enabled) }
        refresh()
        return SimpleResult(success = success)
    }

    override suspend fun clearAll(): SimpleResult {
        val engine = CrashBootstrap.installedOrNull()
            ?: return SimpleResult(success = false, message = ENGINE_UNAVAILABLE)
        val success = withContext(Dispatchers.IO) { engine.clearAll() }
        refresh()
        return SimpleResult(success = success)
    }

    override suspend fun readDetail(id: String): DiagnosticsLogDetail? {
        val engine = CrashBootstrap.installedOrNull() ?: return null
        val detail = withContext(Dispatchers.IO) { engine.readLog(id) } ?: return null
        return DiagnosticsLogDetail(
            id = id,
            previewText = detail.previewText,
            jsonText = detail.jsonText,
        )
    }

    private fun CrashLogSummary.toDomain(): DiagnosticsLog = DiagnosticsLog(
        id = fileName,
        capturedAtMillis = capturedAtMillis,
        source = when (source) {
            CrashSource.JAVA -> DiagnosticsCrashSource.JAVA
            CrashSource.EXIT_INFO -> DiagnosticsCrashSource.EXIT_INFO
        },
        kind = when (kind) {
            CrashKind.JAVA -> DiagnosticsCrashKind.JAVA
            CrashKind.NATIVE -> DiagnosticsCrashKind.NATIVE
            CrashKind.ANR -> DiagnosticsCrashKind.ANR
            CrashKind.UNKNOWN -> DiagnosticsCrashKind.UNKNOWN
        },
        exceptionClass = exceptionClass,
        sizeBytes = sizeBytes,
    )

    private companion object {
        const val ENGINE_UNAVAILABLE = "diagnostics engine unavailable"
    }
}
