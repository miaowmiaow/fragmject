package com.miaowmiaow.core.domain.session

import kotlinx.coroutines.CancellationException

/**
 * 按固定顺序执行全部清理步骤，返回聚合后的非取消失败。
 *
 * 语义（与会话清理的既有契约对齐）：
 * - 每一步都会执行，单步失败不中断后续步骤；
 * - 取消异常（[CancellationException]）先记录后继续，**不**作为 failure 参与 `REMOTE_ONLY` 判定；
 * - 非取消异常按「首个主因 + suppressed」聚合；
 * - 全部执行完后：若出现过取消异常，抛出首个取消异常（其余取消异常与非取消失败挂在 suppressed 上）；
 *   否则返回聚合后的 failure（无失败返回 null）。
 *
 * 供 `AuthSessionCoordinator.clearLocalSession` 与 `WebSessionCacheCleaner` 复用，
 * 保证两处的「全部执行、最后抛」口径一致。
 */
suspend fun runAllCleanupSteps(steps: List<suspend () -> Unit>): Exception? {
    var cancellation: CancellationException? = null
    var failure: Exception? = null
    for (step in steps) {
        try {
            step()
        } catch (e: CancellationException) {
            if (cancellation == null) {
                cancellation = e
            } else {
                cancellation.addSuppressed(e)
            }
        } catch (e: Exception) {
            failure = failure?.apply { addSuppressed(e) } ?: e
        }
    }
    if (cancellation != null) {
        failure?.let { cancellation.addSuppressed(it) }
        throw cancellation
    }
    return failure
}
