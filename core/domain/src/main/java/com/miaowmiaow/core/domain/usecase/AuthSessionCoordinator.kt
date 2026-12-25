package com.miaowmiaow.core.domain.usecase

import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.result.AuthExchange
import com.miaowmiaow.core.domain.result.AuthResult
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.domain.session.SessionCacheCleaner
import com.miaowmiaow.core.domain.session.SessionHosts
import com.miaowmiaow.core.domain.session.runAllCleanupSteps
import com.miaowmiaow.core.domain.state.AuthSessionChange
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 认证会话编排（应用层）：把「一次认证请求」与「会话一致性」绑在一起。
 *
 * 为什么在 domain 而不是 Repository：
 * - 这里是不变量而不是存储细节 —— 「认证失败不能留下半登录态」「写库失败要连带清 Cookie」
 *   「取消要原样传播但仍完成清理」，这些规则不应埋在 data 层实现里；
 * - 放在 domain 后，[UserRepository] 只剩 observe/save/clear 三个原子操作，
 *   [AuthGateway][com.miaowmiaow.core.domain.auth.AuthGateway] 只做 transport，编排可以被纯 JVM 单测直接覆盖（`AuthSessionCoordinatorTest`）。
 *
 * 并发模型：登录/注册/登出共用一把 [Mutex]，避免两次认证交错写 Cookie 与用户表。
 * 必须是 [Singleton]：每个用例各自注入新实例时，Mutex 不共享，锁等于没有。
 *
 * 本地清理包含三段：撤销 Cookie → 清用户 → 清会话残留缓存（所有 [SessionCacheCleaner] 绑定）。
 * 顺序固定：缓存必须在 Cookie 撤销之后清，否则清理窗口内仍可能发起带 Cookie 的请求，
 * 把带身份的响应重新写回磁盘缓存。
 */
@Singleton
class AuthSessionCoordinator @Inject constructor(
    private val cookies: CookieStore,
    private val users: UserRepository,
    private val sessionCaches: Set<@JvmSuppressWildcards SessionCacheCleaner> = emptySet(),
    private val sessionHosts: SessionHosts = SessionHosts.DEFAULT,
) {

    private val mutex = Mutex()
    private var nextCommitId = 0L
    private var cleanupGeneration = 0L
    private val mutableSessionChange = MutableStateFlow<AuthSessionChange>(AuthSessionChange.Restored)
    val sessionChange: StateFlow<AuthSessionChange> = mutableSessionChange.asStateFlow()

    /**
     * 执行一次认证并保证会话一致：
     * 请求前快照 Cookie → 请求 → 失败时按需回滚 → 成功时持久化用户（失败则清理）。
     */
    suspend fun authenticate(exchange: suspend () -> AuthExchange): AuthResult = mutex.withLock {
        val previousCookies = try {
            readSessionCookies()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock AuthResult.Error("登录状态读取失败，请重试")
        }
        val result = try {
            exchange()
        } catch (e: CancellationException) {
            clearChangedSessionAttachingTo(e, previousCookies)
            throw e
        } catch (_: Exception) {
            return@withLock AuthResult.Error(
                withCleanupFailure("认证请求失败，请稍后重试", clearChangedSession(previousCookies)),
            )
        }
        when (result) {
            is AuthExchange.Success -> persist(result)
            is AuthExchange.Failure -> AuthResult.Error(
                withCleanupFailure(
                    result.message,
                    // HTTP 成功但缺用户体：会话可能已建立，必须无条件清理；
                    // 普通失败只在 Cookie 真的变了时才回滚，避免误清既有登录态。
                    if (result.sessionTouched) clearLocalSession() else clearChangedSession(previousCookies),
                ),
            )
        }
    }

    /** 登出编排：远端 best effort，本地必须清理；异常优先级见方法内注释。 */
    suspend fun logout(remoteLogout: suspend () -> Unit): LogoutResult = mutex.withLock {
        var remoteFailure: Exception? = null
        try {
            remoteLogout()
        } catch (e: Exception) {
            remoteFailure = e
        }

        // 本地清理不在 finally 里抛异常：异常只在这里统一抛出，
        // 取消优先；两侧都失败时保留本地清理失败为主因。
        var cleanupFailure: Exception? = null
        var localCancellation: CancellationException? = null
        try {
            cleanupFailure = clearLocalSession()
        } catch (e: CancellationException) {
            localCancellation = e
        }
        val remoteCancellation = remoteFailure as? CancellationException
        if (remoteCancellation != null) {
            // 取消优先：远端与本地清理抛出的取消合并为一个，其余挂 suppressed
            if (localCancellation != null && localCancellation !== remoteCancellation) {
                remoteCancellation.addSuppressed(localCancellation)
            }
            cleanupFailure?.let { remoteCancellation.addSuppressed(it) }
            throw remoteCancellation
        }
        if (localCancellation != null) {
            remoteFailure?.let { localCancellation.addSuppressed(it) }
            throw localCancellation
        }
        if (cleanupFailure != null && remoteFailure != null) {
            if (cleanupFailure !== remoteFailure) cleanupFailure.addSuppressed(remoteFailure)
            throw cleanupFailure
        }
        // 远端登出已生效：本地清理失败不能翻转成异常（会诱导用户重复点击，而远端会话
        // 此时已不存在），但也不能谎报完全成功。返回 REMOTE_ONLY 让 UI 提示「已退出，
        // 本地数据待清理」，残留由下次启动的会话校验兜底。
        if (cleanupFailure != null) LogoutResult.REMOTE_ONLY else LogoutResult.COMPLETE
    }

    /**
     * 服务端会话已失效时的本地清理入口（业务码 -1001）。
     *
     * 不发起远端登出：调用方通常正是在一次失败的业务请求里发现会话失效。
     * 返回 false 表示本地有清理失败项；调用方仍应把用户送回登录页，残留由下次启动兜底。
     */
    suspend fun invalidateSession(): Boolean = mutex.withLock {
        clearLocalSession() == null
    }

    /** 认证成功后持久化用户；写库失败与取消都要清掉本地会话，避免半登录状态。 */
    private suspend fun persist(exchange: AuthExchange.Success): AuthResult {
        return try {
            users.saveUser(exchange.user)
            val commitId = ++nextCommitId
            mutableSessionChange.value = AuthSessionChange.Committed(commitId, exchange.user.id, cleanupGeneration)
            AuthResult.Success(exchange.message, commitId)
        } catch (e: CancellationException) {
            clearLocalSessionAttachingTo(e)
            throw e
        } catch (_: Exception) {
            AuthResult.Error(withCleanupFailure("登录状态保存失败，请重试", clearLocalSessionSafely()))
        }
    }

    /** 清理本地会话；清理链内部的 CE 挂到外层取消的 suppressed 上，不覆盖主取消。 */
    private suspend fun clearLocalSessionAttachingTo(e: CancellationException) {
        try {
            clearLocalSession()?.let { e.addSuppressed(it) }
        } catch (ce: CancellationException) {
            if (ce !== e) e.addSuppressed(ce)
        }
    }

    private suspend fun clearChangedSessionAttachingTo(
        e: CancellationException,
        previousCookies: List<String?>,
    ) {
        try {
            clearChangedSession(previousCookies)?.let { e.addSuppressed(it) }
        } catch (ce: CancellationException) {
            if (ce !== e) e.addSuppressed(ce)
        }
    }

    /** 非取消路径上的清理：清理链内部若抛出 CE 原样传播（取消本就应优先），其余失败返回给调用方。 */
    private suspend fun clearLocalSessionSafely(): Exception? = clearLocalSession()

    /** 清理失败不改变主因，只在用户可见文案后追加提示。 */
    private fun withCleanupFailure(message: String, failure: Exception?): String =
        if (failure == null) message else "$message，本地会话清理失败"

    // 仅比较已知业务根 Cookie；CookieManager 不暴露完整属性，不能安全恢复旧 Cookie。
    private fun readSessionCookies(): List<String?> =
        sessionHosts.cookieUrls.map { url ->
            cookies.getCookie(url)?.split(';')?.map(String::trim)?.sorted()?.joinToString(";")
        }

    private suspend fun clearChangedSession(previousCookies: List<String?>): Exception? =
        withContext(NonCancellable) {
            val changed = try {
                readSessionCookies() != previousCookies
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true
            }
            if (changed) clearLocalSession() else null
        }

    /**
     * 本地清理：撤 Cookie → 清 user → 各 [SessionCacheCleaner]。
     *
     * 全部步骤按顺序执行，遇取消记录后继续、非取消异常按「首个主因 + suppressed」聚合，
     * 最后由 [runAllCleanupSteps] 统一抛出取消或返回失败的聚合结果。
     */
    private suspend fun clearLocalSession(): Exception? = withContext(NonCancellable) {
        val generation = ++cleanupGeneration
        mutableSessionChange.value = AuthSessionChange.Cleaning(generation)
        val steps = buildList<suspend () -> Unit> {
            add { cookies.clearSession() }
            add { users.clearUser() }
            // 最后清残留缓存：先撤 Cookie 才能保证清理窗口内不再产生新的带身份缓存。
            sessionCaches.forEach { cleaner ->
                add { cleaner.clearSessionCaches() }
            }
        }
        try {
            runAllCleanupSteps(steps)
        } finally {
            mutableSessionChange.value = AuthSessionChange.Cleared(generation)
        }
    }
}
