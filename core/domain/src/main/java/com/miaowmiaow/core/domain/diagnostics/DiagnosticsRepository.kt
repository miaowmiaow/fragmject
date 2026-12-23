package com.miaowmiaow.core.domain.diagnostics

import com.miaowmiaow.core.domain.result.SimpleResult
import kotlinx.coroutines.flow.StateFlow

/**
 * 本地崩溃诊断的领域端口。
 *
 * 只暴露本地读取、开关与清除能力：当前版本没有崩溃上传，也没有自动发送。
 * 关闭捕获即删除全部本地日志；重新开启不会追溯关闭期间的退出信息（由实现保证）。
 */
interface DiagnosticsRepository {

    val state: StateFlow<DiagnosticsState>

    /** 从本地存储重新加载状态；在 IO 调度器上调用。 */
    suspend fun refresh()

    suspend fun setCaptureEnabled(enabled: Boolean): SimpleResult

    suspend fun clearAll(): SimpleResult

    suspend fun readDetail(id: String): DiagnosticsLogDetail?
}
