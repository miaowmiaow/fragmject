package com.example.fragmject.core.domain.session

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 服务端会话失效事件（业务码 `-1001` / LOGIN_REQUIRED）。
 *
 * 网络层在 OkHttp 拦截器里识别到 -1001 后调用 [notifyExpired]；导航层收集 [expired]
 * 后清理本地会话并回到登录页。事件只表达「会话已失效」，不携带业务数据。
 *
 * 不放在 data / network 层的原因：这是跨模块的应用级事件，`AuthSessionCoordinator`
 * 与 app 的导航层都要消费；放在 domain 避免 feature → network 的反向依赖。
 */
@Singleton
class SessionExpiryNotifier @Inject constructor() {

    /**
     * replay = 0、额外缓冲 1：调用发生在 OkHttp 工作线程，不能阻塞；
     * 同一时刻的多次 -1001 只需保留一个待消费事件。
     */
    private val _expired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** 会话失效事件流；只在进程内有效，不跨进程重建保留。 */
    val expired: SharedFlow<Unit> = _expired.asSharedFlow()

    /** 标记一次会话失效；线程安全，可在任意线程调用。 */
    fun notifyExpired() {
        _expired.tryEmit(Unit)
    }
}
