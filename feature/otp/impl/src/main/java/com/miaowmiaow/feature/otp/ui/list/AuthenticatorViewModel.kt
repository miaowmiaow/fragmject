package com.miaowmiaow.feature.otp.ui.list

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.otp.Base32
import com.miaowmiaow.core.domain.otp.Hotp
import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.domain.otp.Totp
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import com.miaowmiaow.feature.otp.model.OtpCodeItem
import com.miaowmiaow.feature.otp.model.OtpItemStatus
import com.miaowmiaow.feature.otp.utils.Clock
import com.miaowmiaow.feature.otp.utils.DRIFT_THRESHOLD_MS
import com.miaowmiaow.feature.otp.utils.TimeOffsetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/** 时间推进间隔：既要让倒计时环平滑，又不必每帧重算 HMAC。 */
private const val TICK_MILLIS = 500L

/** 密钥非法（手输时存进了非 Base32）时的占位码，避免 UI 崩溃或显示空串。 */
private const val INVALID_SECRET_CODE = "------"

/** 列表页一次性事件。 */
sealed interface AuthenticatorEffect {
    /** HOTP 推进 counter 失败。 */
    data object HotpAdvanceFailed : AuthenticatorEffect
    data object DeleteFailed : AuthenticatorEffect
    data object ReorderFailed : AuthenticatorEffect
}

sealed interface AuthenticatorUiState {
    data object Loading : AuthenticatorUiState

    /** 账户流读取失败：页面给出错误提示与重试，不再伪装成「没有账户」。 */
    data object Failure : AuthenticatorUiState

    data class Success(
        val items: List<OtpCodeItem> = emptyList(),
        /** 设备时间与标准时间的偏移毫秒；null = 未检测出明显漂移。 */
        val timeDriftMillis: Long? = null,
    ) : AuthenticatorUiState
}

/** Screen 用：避免每处都写 `as? Success`。 */
val AuthenticatorUiState.items: List<OtpCodeItem>
    get() = (this as? AuthenticatorUiState.Success)?.items ?: emptyList()

val AuthenticatorUiState.isLoading: Boolean
    get() = this is AuthenticatorUiState.Loading

val AuthenticatorUiState.timeDriftMillis: Long
    get() = (this as? AuthenticatorUiState.Success)?.timeDriftMillis ?: 0L

/**
 * 账户列表页。
 *
 * 验证码是「密钥 + 时间」的确定性结果，不需要后端，因此这里直接组合
 * 「账户流 × 时间流」即得：账户变化或时间跨过周期边界都会自动刷新。
 */
@HiltViewModel
class AuthenticatorViewModel @Inject constructor(
    private val repository: OtpAccountRepository,
    private val clock: Clock,
    private val timeOffsetProvider: TimeOffsetProvider,
) : ViewModel() {

    /** 持续推进的当前时间，驱动验证码刷新与倒计时。 */
    private val nowMillis: StateFlow<Long> = tickerFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.nowMillis())

    /** 时间漂移（毫秒）；只查一次，UDP 不通或漂移不大时为 null。 */
    private val timeDrift = MutableStateFlow<Long?>(null)

    /**
     * 倒计时专用时间（含漂移）。
     *
     * 不放进 UiState：验证码只在时间片边界变化，而倒计时每 500ms 变化；混在一起会让
     * 整页 List 每 500ms 重建。UI 只在倒计时环内订阅本流。
     */
    val displayNowMillis: StateFlow<Long> = combine(nowMillis, timeDrift) { now, drift ->
        now + (drift ?: 0L)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.nowMillis())

    /**
     * 验证码缓存：accountId -> (时间步, code)。
     *
     * TOTP 的验证码只随「时间步」`now / (period*1000)` 变化，而 tick 是 500ms——多数 tick 结果
     * 完全相同；HOTP 与当前时间无关（用固定 counter），只需算一次。缓存后 HMAC 次数从
     * 「账户数 × 2 次/秒」降为「账户数 / 周期」。
     *
     * 仅在 Main 线程访问（combine / stateIn 均跑在 viewModelScope 的 Main），无需额外同步。
     */
    private val codeCache = HashMap<Long, Pair<Long, String>>()

    private val retryTrigger = MutableStateFlow(0)

    private val _effects = Channel<AuthenticatorEffect>(Channel.BUFFERED)

    /** 一次性事件（HOTP 推进失败等）。 */
    val effects = _effects.receiveAsFlow()

    /** HOTP 推进互斥：同一账户的连点只放行一次。 */
    private val hotpAdvanceInFlight = HashSet<Long>()

    /**
     * 账户流 + 失败态。
     *
     * 直接 combine Repository Flow 时，一旦 Room 抛异常，stateIn 会停在 Loading 或旧值，
     * 页面无法区分「加载中」与「读失败」。这里把异常收束成 [AccountsState.Failure]，
     * 并允许 [retry] 重新订阅。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val accountsState: StateFlow<AccountsState> = retryTrigger
        .flatMapLatest {
            repository.observeAll()
                .map<List<OtpAccount>, AccountsState> { accounts -> AccountsState.Success(accounts) }
                .catch { e ->
                    if (e is CancellationException) throw e
                    emit(AccountsState.Failure)
                }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AccountsState.Loading)

    val uiState: StateFlow<AuthenticatorUiState> = combine(
        accountsState,
        nowMillis,
        timeDrift,
    ) { state, now, drift ->
        when (state) {
            AccountsState.Loading -> AuthenticatorUiState.Loading
            AccountsState.Failure -> AuthenticatorUiState.Failure
            is AccountsState.Success -> {
                val accounts = state.accounts
                val adjusted = now + (drift ?: 0L)
                // 账户被删除后清掉对应缓存，避免无界增长
                if (codeCache.size > accounts.size) {
                    val ids = accounts.mapTo(HashSet()) { it.id }
                    codeCache.keys.retainAll(ids)
                }
                AuthenticatorUiState.Success(
                    items = accounts.map { it.toItem(adjusted) },
                    timeDriftMillis = drift?.take { kotlin.math.abs(it) > DRIFT_THRESHOLD_MS },
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuthenticatorUiState.Loading)

    /** 账户流读取失败后重新订阅。 */
    fun retry() {
        retryTrigger.value++
    }

    init {
        checkTimeDrift()
    }

    fun delete(id: Long) {
        launchWrite(AuthenticatorEffect.DeleteFailed) { repository.delete(id) }
    }

    /** 上移一位：与相邻项交换 sort_order 后各自更新。 */
    fun moveUp(id: Long) = swapWithNeighbor(id, offset = -1)

    /** 下移一位。 */
    fun moveDown(id: Long) = swapWithNeighbor(id, offset = 1)

    private fun checkTimeDrift() {
        viewModelScope.launch {
            timeDrift.value = timeOffsetProvider.offsetMillis()
        }
    }

    private fun swapWithNeighbor(id: Long, offset: Int) {
        val items = uiState.value.items
        val index = items.indexOfFirst { it.account.id == id }
        val target = index + offset
        if (index < 0 || target !in items.indices) return
        val self = items[index].account
        val neighbor = items[target].account
        launchWrite(AuthenticatorEffect.ReorderFailed) {
            // 只交换 sort_order：整行 update 会覆盖 HOTP 的 counter
            repository.swapSortOrder(self.id, neighbor.sortOrder, neighbor.id, self.sortOrder)
        }
    }

    private fun launchWrite(failure: AuthenticatorEffect, write: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 写入异常可能含账户信息；只记操作类别，不记录异常正文或账户数据。
                Log.w("AuthenticatorViewModel", "OTP write failed: $failure (${e.javaClass.simpleName})")
                _effects.send(failure)
            }
        }
    }

    /**
     * 生成下一个 HOTP 验证码：条件递增库中 counter（counter + 1），
     * 码由账户流推送新 counter 后重新计算，不在 VM 内手动改码。
     */
    fun onNextHotpCode(id: Long) {
        val item = uiState.value.items.firstOrNull { it.account.id == id } ?: return
        if (item.account.type != OtpType.HOTP || !item.hasValidCode) return
        if (!hotpAdvanceInFlight.add(id)) return
        val expected = item.account.counter
        viewModelScope.launch {
            try {
                repository.advanceHotpCounter(id, expected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AuthenticatorViewModel", "advance HOTP counter failed", e)
                _effects.send(AuthenticatorEffect.HotpAdvanceFailed)
            } finally {
                hotpAdvanceInFlight.remove(id)
            }
        }
    }

    private fun OtpAccount.toItem(now: Long): OtpCodeItem {
        if (unreadable) {
            return OtpCodeItem(
                account = this,
                code = "",
                periodMillis = period * 1000L,
                status = OtpItemStatus.UNREADABLE,
            )
        }
        // TOTP 按时间步、HOTP 按 counter 作为缓存步；counter 推进后会自动重算
        val step = if (type == OtpType.TOTP) now / (period * 1000L) else counter
        val cached = codeCache[id]
        val code = if (cached != null && cached.first == step) {
            cached.second
        } else {
            generateCode(now).also { codeCache[id] = step to it }
        }
        return OtpCodeItem(
            account = this,
            code = code,
            periodMillis = period * 1000L,
            status = if (code == INVALID_SECRET_CODE) {
                OtpItemStatus.INVALID_SECRET
            } else {
                OtpItemStatus.NORMAL
            },
        )
    }

    /** 真正执行 HMAC：仅在缓存未命中（时间步跨过 / 首次 / 账户变更 / counter 推进）时调用。 */
    private fun OtpAccount.generateCode(now: Long): String {
        val secretBytes = Base32.decode(secret) ?: return INVALID_SECRET_CODE
        if (secretBytes.isEmpty()) return INVALID_SECRET_CODE
        return try {
            if (type == OtpType.TOTP) {
                Totp.generate(secretBytes, now, period, digits, algorithm)
            } else {
                Hotp.generate(secretBytes, counter, algorithm, digits)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 单账户的密钥/参数问题只降级该账户，不能拖垮整页 combine
            Log.w("AuthenticatorViewModel", "generate OTP code failed for account $id", e)
            INVALID_SECRET_CODE
        }
    }

    private fun tickerFlow(): Flow<Long> = flow {
        while (true) {
            emit(clock.nowMillis())
            delay(TICK_MILLIS.milliseconds)
        }
    }
}

/** 过滤辅助：给 `take` 语义化（漂移不超过阈值时丢弃）。 */
private fun <T> T?.take(predicate: (T) -> Boolean): T? = this?.takeIf(predicate)

/** 账户流的内部状态：与时间流 combine 前先区分加载 / 成功 / 失败。 */
private sealed interface AccountsState {
    data object Loading : AccountsState
    data class Success(val accounts: List<OtpAccount>) : AccountsState
    data object Failure : AccountsState
}
