package com.miaowmiaow.core.diagnostics.crash

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Java 未捕获异常处理器。
 *
 * 约束：先做有界记录（[onCrash] 内任何异常都吞掉，仅影响诊断，不影响崩溃链），
 * 再在 `finally` 中回调原处理器；原处理器为空时重新抛出，绝不吞掉原崩溃。
 * [handling] 防止处理器自身触发递归再次包装。
 */
internal class CrashUncaughtExceptionHandler(
    private val onCrash: (Thread, Throwable) -> Unit,
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    private val handling = AtomicBoolean(false)

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        if (handling.compareAndSet(false, true)) {
            try {
                onCrash(thread, throwable)
            } catch (_: Throwable) {
                // 诊断记录失败必须不影响原崩溃流程。
            }
        }
        val delegate = previous
        if (delegate != null) {
            delegate.uncaughtException(thread, throwable)
        } else {
            throw throwable
        }
    }
}
