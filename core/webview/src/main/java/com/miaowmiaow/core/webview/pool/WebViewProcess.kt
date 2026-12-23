package com.miaowmiaow.core.webview.pool

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

/**
 * WebView 的进程边界。
 *
 * WebView 与 `CookieManager` 共用 Chromium 的数据目录，且该目录是**按进程**初始化的：
 * 两个进程同时使用同一个 data directory 会抛
 * `RuntimeException: Using WebView from more than one process...`。
 * 本项目是单进程应用（manifest 未声明 `android:process`），因此约定 **WebView 只在主进程使用**：
 *
 * - [WebViewPoolManager.install] 在非主进程直接跳过，不注册内存回调、不预热；
 * - [WebViewPoolManager] 创建实例前用 [isMainProcess] 兜底，将来新增进程时得到明确异常，
 *   而不是 Chromium 的数据目录冲突。
 *
 * 若将来确实要在非主进程使用 WebView，必须在该进程首次调用任何 WebView / `CookieManager` API
 * **之前**执行 `WebView.setDataDirectorySuffix(...)`（API 28+，后缀在每个进程内唯一且跨重启稳定）；
 * API 26/27 没有该 API，只能保持主进程独占。
 */
internal object WebViewProcess {

    /** 当前进程名；读不到时返回 `null`。 */
    fun currentProcessName(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            readProcessNameFromProc()
        }

    /** 当前是否为主进程。读不到进程名时按主进程处理，避免普通设备上误伤预热。 */
    fun isMainProcess(context: Context): Boolean =
        isMainProcessName(currentProcessName(), context.packageName)

    private fun readProcessNameFromProc(): String? =
        runCatching {
            File("/proc/self/cmdline").readText().substringBefore('\u0000').trim()
        }.getOrNull()?.takeIf(String::isNotEmpty)
}

/** 纯函数，便于 JVM 单测覆盖进程名判据。 */
internal fun isMainProcessName(processName: String?, packageName: String): Boolean =
    processName == null || processName == packageName
