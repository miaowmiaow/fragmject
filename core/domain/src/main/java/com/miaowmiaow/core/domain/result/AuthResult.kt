package com.miaowmiaow.core.domain.result

/**
 * 认证领域结果：登录 / 注册共用。
 *
 * 表达「成功 / 失败」，均携带可读消息。
 */
sealed class AuthResult {
    /** [commitId] 仅在当前进程有效，用来确认本次持久化提交，而不是授权状态。 */
    data class Success(val message: String, val commitId: Long) : AuthResult()
    data class Error(val message: String) : AuthResult()
}
