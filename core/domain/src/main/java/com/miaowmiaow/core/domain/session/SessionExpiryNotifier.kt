package com.miaowmiaow.core.domain.session

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 服务端会话失效信号：携带产生时刻（[System.nanoTime]），供消费方识别
 * 「上一会话残留」的事件，避免误清空新登录的会话。
 */
data class SessionExpirySignal(val emittedAtNanos: Long)

/**
 * 服务端会话失效事件（业务码 `-1001` / LOGIN_REQUIRED）。
 *
 * 网络层在 OkHttp 拦截器里识别到 -1001 后调用 [notifyExpired]；进程级会话协调器收集
 * [expired] 后清理本地会话并驱动导航层回到登录页。事件只表达「会话已失效」，不携带业务数据。
 *
 * 不放在 data / network 层的原因：这是跨模块的应用级事件，`AuthSessionCoordinator`
 * 与 app 层都要消费；放在 domain 避免 feature → network 的反向依赖。
 */
@Singleton
class SessionExpiryNotifier(
    /** 时钟函数可注入：测试中固定 nanoTime，便于断言会话代际抑制。 */
    private val nanoClock: () -> Long,
) {

    @Inject
    constructor() : this({ System.nanoTime() })

    /**
     * replay = 0、额外缓冲 1：调用发生在 OkHttp 工作线程，不能阻塞；
     * 消费方由进程级 collector 在首个网络请求前启动（Application.onCreate 同步订阅），
     * 挂起期间的积压事件由会话代际抑制规则吸收。
     */
    private val _expired = MutableSharedFlow<SessionExpirySignal>(extraBufferCapacity = 1)

    /** 会话失效事件流；只在进程内有效，不跨进程重建保留。 */
    val expired: SharedFlow<SessionExpirySignal> = _expired.asSharedFlow()

    /** 标记一次会话失效；线程安全，可在任意线程调用。 */
    fun notifyExpired() {
        _expired.tryEmit(SessionExpirySignal(nanoClock()))
    }
}
