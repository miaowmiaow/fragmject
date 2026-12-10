package com.example.fragmject.feature.authenticator.lock

import javax.inject.Qualifier

/**
 * 锁会话专用的进程级 [kotlinx.coroutines.CoroutineScope]。
 *
 * 单独加限定符而不是直接注入裸 `CoroutineScope`：避免与宿主工程里其他
 * 应用级 scope（如 `AppCoroutineScope`）冲突，也避免锁模块被误解为可提供通用 scope。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthenticatorLockScope
