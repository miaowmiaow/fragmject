package com.miaowmiaow.core.domain.authenticator

import kotlinx.coroutines.flow.Flow

/**
 * 身份验证器「生物识别锁」开关的领域端口。
 *
 * 只持久化开关本身。解锁会话是进程内状态，**不落库**：进程重启或退到后台即失效，
 * 调用方不应把「已解锁」当成可持久化的设置。
 *
 * 实现负责缺键回退：从未写入过时为 `false`（默认关闭）。
 */
interface AuthenticatorLockSettings {

    /** 观察开关；首次读取到之前不应假定任何一侧的值。 */
    fun observeEnabled(): Flow<Boolean>

    suspend fun setEnabled(enabled: Boolean): Boolean
}
