package com.miaowmiaow.app.diagnostics

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.miaowmiaow.core.diagnostics.crash.CrashBootstrap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 崩溃诊断的启动期维护触发器。
 *
 * 不在 `attachBaseContext` / `onCreate` 做磁盘扫描或系统退出信息读取：
 * 等首次 Activity `onResumed` 后再延迟到后台单线程执行，避免抢首帧。
 * 仅执行本地维护（清理残留/TTL/配额/过期 tmp + API 30+ 退出信息补盲），无任何网络行为。
 */
@Singleton
class AppDiagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val started = AtomicBoolean(false)
    private val maintenanceScheduled = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "app-diagnostics").apply { isDaemon = true }
    }
    private val lifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            scheduleMaintenance()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /** 在 `Application.onCreate`（Hilt 注入完成后）调用；幂等。 */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        val application = context.applicationContext as? Application ?: return
        application.registerActivityLifecycleCallbacks(lifecycleCallbacks)
    }

    private fun scheduleMaintenance() {
        if (!maintenanceScheduled.compareAndSet(false, true)) return
        executor.schedule(
            {
                try {
                    CrashBootstrap.installedOrNull()?.runDeferredMaintenance()
                } catch (_: Throwable) {
                    // 延后维护失败不应用启动/交互；下次进程启动再重试。
                }
            },
            STARTUP_MAINTENANCE_DELAY_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    private companion object {
        const val STARTUP_MAINTENANCE_DELAY_MS = 2_000L
    }
}
