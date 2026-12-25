package com.miaowmiaow.core.navigation.contract

import androidx.compose.runtime.compositionLocalOf

/** 当前认证 entry 的进程内身份；提交时捕获，不能在结果到达时重新取得。 */
class AuthEntryToken {
    private var latestAttempt: AuthAttemptToken? = null

    fun beginAttempt(): AuthAttemptToken = AuthAttemptToken().also { latestAttempt = it }

    fun owns(attempt: AuthAttemptToken): Boolean = latestAttempt === attempt
}

class AuthAttemptToken internal constructor()

val LocalAuthEntryToken = compositionLocalOf<AuthEntryToken?> { null }

/**
 * 认证域导航契约（语义动作，不含任何 NavKey）。
 *
 * 由 `:app` 组合根实现并映射到具体路由；调用方（home 等）依赖本接口
 * 而非 auth feature 的 NavKey。
 */
interface AuthNavigator {

    /** 打开登录页。 */
    fun openLogin()

    /** 打开注册页。 */
    fun openRegister()

    /** 提交成功后仅允许发起该请求的 entry 完成回跳，并等待与本次提交对应的登录态。 */
    fun onAuthSuccess(attempt: AuthAttemptToken, commitId: Long)
}
