package com.miaowmiaow.app.session

import android.util.Log
import com.miaowmiaow.core.domain.session.SessionExpiryNotifier
import com.miaowmiaow.core.domain.session.SessionExpirySignal
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/** 会话失效后需要导航层处理的事件。 */
sealed interface SessionNavEvent {
    /** 已登录会话过期：清理本地会话后回首页 + 登录页，并提示。 */
    data object Expired : SessionNavEvent

    /** 未登录状态下收到 -1001：只引导登录页，不提示「登录已过期」。 */
    data object LoginRequired : SessionNavEvent
}

/**
 * 进程级会话失效协调器（D1.2 A'）。
 *
 * 为什么必须在进程级而不是导航层 ViewModel 内收集：
 * - `SessionExpiryNotifier` 是 `replay=0` 的 SharedFlow，冷启动首帧组合前或 Activity
 *   重建间隙发生的 -1001 没有订阅者会直接丢失；
 * - 清理本地会话不应依赖某个 UI 订阅者是否存活。
 *
 * 启动时机：`FragmjectApplication.onCreate` 同步调用 [start]（`UNDISPATCHED`），
 * 此时合并清单中的 ContentProvider 都不发网络请求，因此订阅早于首个业务请求。
 *
 * 事件消费为「先消费后处理」：导航层通过 [consume] 做 CAS，避免 Activity 重建后
 * 新 ViewModel 重复处理同一事件（`StateFlow` 是进程级，VM 内记录不可靠）。
 */
@Singleton
class SessionExpiryCoordinator internal constructor(
    private val authState: AuthState,
    private val notifier: SessionExpiryNotifier,
    private val authSessionCoordinator: AuthSessionCoordinator,
    private val appScope: CoroutineScope,
    private val nanoClock: () -> Long,
) {

    @Inject
    constructor(
        authState: AuthState,
        notifier: SessionExpiryNotifier,
        authSessionCoordinator: AuthSessionCoordinator,
    ) : this(
        authState,
        notifier,
        authSessionCoordinator,
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
                Log.e("SessionExpiry", "uncaught exception in session expiry scope", throwable)
            },
        ),
        { System.nanoTime() },
    )

    private val _pending = MutableStateFlow<SessionNavEvent?>(null)
    val pending: StateFlow<SessionNavEvent?> = _pending.asStateFlow()
    private val _invalidating = MutableStateFlow(false)
    internal val invalidating: StateFlow<Boolean> = _invalidating.asStateFlow()

    private val stateLock = Any()
    private var started = false

    /** 最近一次进入 LOGGED_IN 的时刻（nanoTime），用于识别上一会话残留的失效信号。 */
    private var loggedInAtNanos: Long = Long.MIN_VALUE

    /** 上一次观察到的登录态；用于区分「新登录」与冷启动 UNKNOWN → LOGGED_IN 的状态恢复。 */
    private var lastStatus: AuthStatus? = null

    /** 产生过一次 Expired 后的抑制期：直到下一次 LOGGED_IN 之前，后续信号全部丢弃。 */
    private var suppressedUntilNextLogin = false

    /** 进程级启动；幂等，仓库未就绪前重复调用无副作用。 */
    fun start() {
        synchronized(stateLock) {
            if (started) return
            started = true
        }
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // 同步建立状态订阅（UNDISPATCHED 执行到首个挂起点），确保 loggedInAt 先就位
            launch(start = CoroutineStart.UNDISPATCHED) { trackLoggedIn() }
            notifier.expired.collect { signal -> handleSignal(signal) }
        }
    }

    /** 先消费后处理：只有 CAS 成功的一方可以继续操作导航栈。 */
    fun consume(event: SessionNavEvent): Boolean = _pending.compareAndSet(event, null)

    private suspend fun trackLoggedIn() {
        authState.status.collect { status ->
            val previous = synchronized(stateLock) {
                val prev = lastStatus
                lastStatus = status
                prev
            }
            // 只有 LOGGED_OUT → LOGGED_IN 才算新登录；冷启动 UNKNOWN → LOGGED_IN 是恢复已有会话，
            // 不能把等待 UNKNOWN 期间收到的失效信号误判为上一会话残留。
            if (status == AuthStatus.LOGGED_IN && previous == AuthStatus.LOGGED_OUT) {
                synchronized(stateLock) {
                    loggedInAtNanos = nanoClock()
                    suppressedUntilNextLogin = false
                }
            }
        }
    }

    private suspend fun handleSignal(signal: SessionExpirySignal) {
        if (!shouldHandle(signal)) return
        // UNKNOWN 时等待登录态确定（冷启动读库短暂窗口），超时按未登录兜底
        val status = withTimeoutOrNull(UNKNOWN_WAIT_MILLIS.milliseconds) {
            authState.status.first { it != AuthStatus.UNKNOWN }
        } ?: AuthStatus.LOGGED_OUT
        if (!shouldHandle(signal)) return

        when (status) {
            AuthStatus.LOGGED_IN -> {
                // 先清本地会话再发布事件：登录页首帧不应再看到上一账号的 user 行
                _invalidating.value = true
                try {
                    authSessionCoordinator.invalidateSession()
                    synchronized(stateLock) {
                        suppressedUntilNextLogin = true
                        // Expired 优先，可以覆盖已有的 LoginRequired
                        _pending.value = SessionNavEvent.Expired
                    }
                } finally {
                    _invalidating.value = false
                }
            }
            else -> {
                synchronized(stateLock) {
                    if (!suppressedUntilNextLogin && _pending.value != SessionNavEvent.Expired) {
                        _pending.value = SessionNavEvent.LoginRequired
                    }
                }
            }
        }
    }

    private fun shouldHandle(signal: SessionExpirySignal): Boolean = synchronized(stateLock) {
        // 抑制期内（已经产生过一次 Expired，尚未重新登录）后续信号一律丢弃
        if (suppressedUntilNextLogin) return false
        // 事件时间早于最近一次 LOGGED_IN：上一会话残留，避免误清空新会话
        if (signal.emittedAtNanos < loggedInAtNanos) return false
        true
    }

    private companion object {
        const val UNKNOWN_WAIT_MILLIS = 5_000L
    }
}
