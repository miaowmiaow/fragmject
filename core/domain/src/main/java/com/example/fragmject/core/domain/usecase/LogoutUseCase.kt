package com.example.fragmject.core.domain.usecase

import com.example.fragmject.core.domain.auth.AuthGateway
import javax.inject.Inject

/**
 * 登出：远端 best effort + 本地必清。
 *
 * 原实现把这段策略写在 `UserRepositoryImpl.logout()` 里；上移后 Repository 只保留
 * 存储原子操作，策略由 [AuthSessionCoordinator] 与用例共同表达，可被单测直接覆盖。
 */
class LogoutUseCase @Inject constructor(
    private val gateway: AuthGateway,
    private val session: AuthSessionCoordinator,
) {
    /**
     * 返回 [LogoutResult.COMPLETE] 表示远端与本地都已完成；
     * [LogoutResult.REMOTE_ONLY] 表示远端已退出但本地清理失败；
     * 远端与本地都失败时抛出异常（取消信号原样传播）。
     */
    suspend operator fun invoke(): LogoutResult = session.logout { gateway.logout() }
}
