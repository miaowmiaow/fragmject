package com.miaowmiaow.core.diagnostics.crash

import android.app.Application
import android.content.Context
import android.os.Build
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import com.miaowmiaow.core.diagnostics.exitinfo.AndroidExitInfoSource
import com.miaowmiaow.core.diagnostics.exitinfo.ExitInfoCollector
import com.miaowmiaow.core.diagnostics.redaction.CrashRedactor
import com.miaowmiaow.core.diagnostics.store.CrashFileStore

/**
 * 进程级崩溃诊断引擎。
 *
 * 只由 [CrashBootstrap.install] 在 `Application.attachBaseContext` 早期创建；
 * 构造后即可用于崩溃写盘，不依赖 Hilt/Repository/Activity。UI 与数据层通过
 * [CrashBootstrap.installedOrNull] 取得同一实例。
 */
// 引擎构造参数是崩溃信封所需的运行期依赖集合；拆分只增加转发层，不改善可测性（各组件已可独立单测）。
@Suppress("LongParameterList")
class CrashDiagnostics internal constructor(
    private val appInfo: CrashAppInfo,
    private val deviceInfo: CrashDeviceInfo,
    private val processName: String,
    private val store: CrashFileStore,
    private val redactor: CrashRedactor,
    private val codec: CrashJsonCodec,
    private val foreground: () -> Boolean,
    private val clock: () -> Long,
    private val exitCollector: ExitInfoCollector?,
) {

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun isCaptureEnabled(): Boolean = store.isCaptureEnabled()

    /** 切换本地保存；关闭即删除文件与状态，重新开启先清理残留并重置退出信息基线。 */
    fun setCaptureEnabled(enabled: Boolean): Boolean = store.setCaptureEnabled(enabled)

    /** 用户清除全部本地日志；保留捕获开关，推进扫描游标避免旧退出信息被重新采集。 */
    fun clearAll(): Boolean = store.clearCrashFilesAndAdvanceScan()

    /**
     * 首次前台可见后的后台维护：处理禁用/重开残留、配额淘汰、过期 tmp，并补充系统退出信息。
     * 不允许在 `attachBaseContext` / 主线程调用。
     */
    fun runDeferredMaintenance() {
        try {
            store.onStartupBackground()
            if (store.isCaptureEnabled()) {
                exitCollector?.collect()
            }
        } catch (_: Throwable) {
            // 维护失败不影响应用运行；下次启动再试。
        }
    }

    fun listLogs(): List<CrashLogSummary> =
        store.listCrashFiles().mapNotNull { file -> readEnvelope(file)?.toSummary(file) }

    fun readLog(fileName: String): CrashLogDetail? {
        val file = store.resolveCrashFile(fileName) ?: return null
        val envelope = readEnvelope(file) ?: return null
        val sanitized = envelope.sanitizedForExport()
        val json = CrashEnvelopeEncoder.encodeWithinLimit(sanitized, codec, redactor) ?: return null
        return CrashLogDetail(
            summary = sanitized.toSummary(file),
            previewText = CrashReportFormatter.format(sanitized),
            jsonText = json,
        )
    }

    internal fun installCrashHandler() {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is CrashUncaughtExceptionHandler) return
        previousHandler = current
        Thread.setDefaultUncaughtExceptionHandler(CrashUncaughtExceptionHandler(::recordJavaCrash, current))
    }

    internal fun restoreHandlerForTests() {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is CrashUncaughtExceptionHandler) {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
        previousHandler = null
    }

    @Suppress("DEPRECATION")
    internal fun recordJavaCrash(thread: Thread, throwable: Throwable) {
        if (!store.isCaptureEnabled()) return
        try {
            val exception = CrashExceptionInfo(
                className = throwable.javaClass.name,
                message = redactor.redactAndTruncate(safeMessage(throwable), CrashStorageKeys.MAX_MESSAGE_BYTES),
                stack = redactor.redactAndTruncate(safeStack(throwable), CrashStorageKeys.MAX_STACK_BYTES),
            )
            val envelope = CrashEnvelope(
                crashId = UUID.randomUUID().toString(),
                capturedAtMillis = clock(),
                source = CrashSource.JAVA,
                kind = CrashKind.JAVA,
                app = appInfo,
                device = deviceInfo,
                process = CrashProcessInfo(
                    name = processName,
                    pid = android.os.Process.myPid(),
                    threadName = thread.name,
                    threadId = thread.id,
                    foreground = foreground(),
                ),
                exception = exception,
            )
            val json = CrashEnvelopeEncoder.encodeWithinLimit(envelope, codec, redactor) ?: return
            store.writeCrash(envelope, json)
        } catch (_: Throwable) {
            // 记录侧异常全部吞掉：不能影响原崩溃处理器与系统终止流程。
        }
    }

    /** 安装期的轻量初始化：只在首次缺少状态时写基线，不扫目录/不联网。 */
    internal fun runInstallInitialization() {
        try {
            store.ensureInitialized()
        } catch (_: Throwable) {
            // 首次基线写入失败不阻止启动；后续启动会重新建立基线。
        }
    }

    private fun readEnvelope(file: java.io.File): CrashEnvelope? {
        if (file.length() > CrashStorageKeys.MAX_FILE_BYTES) return null
        return try {
            codec.decode(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    private fun CrashEnvelope.sanitizedForExport(): CrashEnvelope = copy(
        exception = exception?.let { info ->
            info.copy(
                message = redactor.redact(info.message),
                stack = redactor.redact(info.stack),
            )
        },
        exitInfo = exitInfo?.let { info ->
            info.copy(
                description = redactor.redact(info.description),
                trace = redactor.redact(info.trace),
            )
        },
    )

    private fun CrashEnvelope.toSummary(file: java.io.File): CrashLogSummary = CrashLogSummary(
        fileName = file.name,
        capturedAtMillis = capturedAtMillis,
        source = source,
        kind = kind,
        exceptionClass = exception?.className,
        sizeBytes = file.length(),
    )

    private fun safeMessage(throwable: Throwable): String? = try {
        throwable.message
    } catch (_: Throwable) {
        null
    }

    private fun safeStack(throwable: Throwable): String? = try {
        throwable.stackTraceToString()
    } catch (_: Throwable) {
        null
    }

    internal companion object {
        fun create(
            context: Context,
            appInfo: CrashAppInfo,
            clock: () -> Long = System::currentTimeMillis,
        ): CrashDiagnostics {
            val appContext = context.applicationContext ?: context
            val rootDir = java.io.File(appContext.noBackupFilesDir, CrashStorageKeys.DIAGNOSTICS_DIR)
            val store = CrashFileStore(rootDir, clock)
            val redactor = CrashRedactor()
            val codec = CrashJsonCodec()
            val deviceInfo = readDeviceInfo()
            val processName = readProcessName(appContext)
            val foregroundTracker = ForegroundTracker()
            (appContext as? Application)?.registerActivityLifecycleCallbacks(foregroundTracker)
            val exitSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                AndroidExitInfoSource(appContext)
            } else {
                null
            }
            val exitCollector = exitSource?.let {
                ExitInfoCollector(
                    store = store,
                    codec = codec,
                    redactor = redactor,
                    appInfo = appInfo,
                    deviceInfo = deviceInfo,
                    processName = processName,
                    clock = clock,
                    source = it,
                )
            }
            return CrashDiagnostics(
                appInfo = appInfo,
                deviceInfo = deviceInfo,
                processName = processName,
                store = store,
                redactor = redactor,
                codec = codec,
                foreground = foregroundTracker::isForeground,
                clock = clock,
                exitCollector = exitCollector,
            )
        }

        private fun readDeviceInfo(): CrashDeviceInfo = CrashDeviceInfo(
            manufacturer = Build.MANUFACTURER.takeIf { it.isNotBlank() } ?: CrashDeviceInfo.UNKNOWN,
            model = Build.MODEL.takeIf { it.isNotBlank() } ?: CrashDeviceInfo.UNKNOWN,
            sdkInt = Build.VERSION.SDK_INT,
            abis = Build.SUPPORTED_ABIS.take(2).toList(),
        )

        private fun readProcessName(context: Context): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    Application.getProcessName()?.takeIf { it.isNotBlank() }?.let { return it }
                } catch (_: Throwable) {
                    // 回落到 manifest 进程名。
                }
            }
            return context.applicationInfo.processName.takeIf { it.isNotBlank() } ?: context.packageName
        }
    }
}

/** 仅用于崩溃信封的“是否前台”辅助标记，不采集 Activity 名称或页面路径。 */
private class ForegroundTracker : Application.ActivityLifecycleCallbacks {
    private val startedActivities = AtomicInteger(0)

    fun isForeground(): Boolean = startedActivities.get() > 0

    override fun onActivityStarted(activity: android.app.Activity) {
        startedActivities.incrementAndGet()
    }

    override fun onActivityStopped(activity: android.app.Activity) {
        startedActivities.updateAndGet { count -> (count - 1).coerceAtLeast(0) }
    }

    override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
    override fun onActivityResumed(activity: android.app.Activity) = Unit
    override fun onActivityPaused(activity: android.app.Activity) = Unit
    override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
    override fun onActivityDestroyed(activity: android.app.Activity) = Unit
}

/** 早期安装入口；幂等，不覆盖已安装的处理器，也不抛异常阻断启动。 */
object CrashBootstrap {
    private val lock = Any()

    @Volatile
    private var current: CrashDiagnostics? = null

    fun install(context: Context, appInfo: CrashAppInfo): CrashDiagnostics? {
        current?.let { return it }
        synchronized(lock) {
            current?.let { return it }
            val appContext = context.applicationContext ?: context
            val engine = try {
                CrashDiagnostics.create(appContext, appInfo)
            } catch (_: Throwable) {
                return null
            }
            current = engine
            try {
                engine.installCrashHandler()
            } catch (_: Throwable) {
                // 处理器安装失败时仍保留引擎供 UI 读取，但不阻断启动。
            }
            try {
                engine.runInstallInitialization()
            } catch (_: Throwable) {
                // 首次基线写入失败不阻止启动；下次启动会重新建立基线。
            }
            return engine
        }
    }

    fun installedOrNull(): CrashDiagnostics? = current

    internal fun resetForTests() {
        synchronized(lock) {
            current?.restoreHandlerForTests()
            current = null
        }
    }
}
