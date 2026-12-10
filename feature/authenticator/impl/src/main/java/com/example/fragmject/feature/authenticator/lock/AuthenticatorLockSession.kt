package com.example.fragmject.feature.authenticator.lock

import com.example.fragmject.feature.authenticator.utils.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * 导出流程（转移 / 导出二维码）的生物识别锁会话。
 *
 * **边界**：只覆盖导出流程，不是全应用锁，也不是密码学保护；数据库中的 OTP 密钥仍由
 * Keystore 持有且不绑定用户认证（见 `KeystoreSecretCipher`）。开关默认关闭，开启与关闭都
 * 必须先认证成功；设备已无可用认证方式时允许直接关闭，避免锁死。
 *
 * 两条失效规则，都不依赖「页面卸载的先后顺序」：
 * 1. **退到后台**：[BACKGROUND_GRACE_MS] 内回来不重新验证（导出时短暂切出去查收件人、
 *    转存二维码）；超过宽限期在后台定时锁定，避免回到前台时先闪出上一次的二维码画面。
 * 2. **离开导出流程**：最后一个 gate 卸载只记录离开时间，不立刻锁；下次进入时（新 entry
 *    的 ViewModel `init` 调 [onGateEntered]）超过 [REENTRY_GRACE_MS] 才判定失效。
 *    这样「转移 → 导出」这类同流程内跳转即便出现瞬时计数归零也不会误锁。
 *
 * 进程重启恒为锁定（内存状态不落库）。仅在主线程访问。
 */
@Singleton
class AuthenticatorLockSession @Inject constructor(
    private val clock: Clock,
    @AuthenticatorLockScope private val scope: CoroutineScope,
) {

    private val _unlocked = MutableStateFlow(false)

    /** 当前会话是否已通过认证。 */
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    /** 当前处于组合中的 gate 数量；归零即视为离开导出流程。 */
    private var activeGates = 0

    /** 离开导出流程的时间点；只用于下次进入时的宽限判定。 */
    private var leftAt: Long? = null

    /** 退到后台的时间点；前台回来时兜底判定（Doze 可能让定时任务延后）。 */
    private var backgroundedAt: Long? = null

    private var lockJob: Job? = null

    /** 新 entry 的 ViewModel 创建时结算：离开导出流程超过宽限期才锁定。 */
    fun onGateEntered() {
        val left = leftAt ?: return
        leftAt = null
        if (clock.nowMillis() - left >= REENTRY_GRACE_MS) lock()
    }

    fun onGateAttached() {
        activeGates++
    }

    fun onGateDetached() {
        activeGates = (activeGates - 1).coerceAtLeast(0)
        if (activeGates == 0) leftAt = clock.nowMillis()
    }

    fun onAppBackground() {
        backgroundedAt = clock.nowMillis()
        lockJob?.cancel()
        lockJob = scope.launch {
            delay(BACKGROUND_GRACE_MS.milliseconds)
            lock()
        }
    }

    /** 回到前台：宽限期内取消待锁定，超期则立即锁定（兜底处理被 Doze 拖延的任务）。 */
    fun onAppForeground() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        lockJob?.cancel()
        lockJob = null
        if (clock.nowMillis() - since >= BACKGROUND_GRACE_MS) lock()
    }

    fun unlock() {
        leftAt = null
        backgroundedAt = null
        lockJob?.cancel()
        lockJob = null
        _unlocked.value = true
    }

    fun lock() {
        leftAt = null
        backgroundedAt = null
        lockJob?.cancel()
        lockJob = null
        _unlocked.value = false
    }

    companion object {
        /** 退到后台后重新要求认证的宽限期（毫秒）。 */
        const val BACKGROUND_GRACE_MS = 30_000L

        /** 离开验证器后再次进入时的宽限期（毫秒），用于吸收页面切换。 */
        const val REENTRY_GRACE_MS = 2_000L
    }
}
