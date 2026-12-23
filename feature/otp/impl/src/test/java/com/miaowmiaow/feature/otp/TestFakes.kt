package com.miaowmiaow.feature.otp

import com.miaowmiaow.core.domain.authenticator.AuthenticatorLockSettings
import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import com.miaowmiaow.feature.otp.lock.BiometricCapability
import com.miaowmiaow.feature.otp.utils.Clock
import com.miaowmiaow.feature.otp.utils.TimeOffsetProvider
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow

/** Authenticator 测试共用的 OTP 仓库替身，覆盖读取失败、写入失败与写入闸门。 */
internal class FakeOtpAccountRepository(
    initial: List<OtpAccount> = emptyList(),
    private val failing: Boolean = false,
    private val addGate: CompletableDeferred<Unit>? = null,
    private val failOnAdd: Boolean = false,
    private val failOnAddAll: Boolean = false,
    private val failOnAdvance: Boolean = false,
) : OtpAccountRepository {
    private val accounts = MutableStateFlow(initial)
    val added = mutableListOf<OtpAccount>()

    override fun observeAll(): Flow<List<OtpAccount>> =
        if (failing) flow { throw IllegalStateException("db read failed") } else accounts

    override suspend fun getById(id: Long): OtpAccount? = accounts.value.firstOrNull { it.id == id }

    override suspend fun add(account: OtpAccount): Long {
        if (failOnAdd) throw IOException("disk full")
        added += account
        addGate?.await()
        return added.size.toLong()
    }

    /** 模拟单事务批量写入：失败时一条都不写入。 */
    override suspend fun addAll(accounts: List<OtpAccount>): List<Long> {
        if (failOnAddAll) throw IOException("disk full")
        return accounts.map { add(it) }
    }

    override suspend fun update(account: OtpAccount) = Unit
    override suspend fun delete(id: Long) = Unit

    override suspend fun swapSortOrder(
        firstId: Long,
        firstOrder: Int,
        secondId: Long,
        secondOrder: Int,
    ) {
        accounts.value = accounts.value.map { account ->
            when (account.id) {
                firstId -> account.copy(sortOrder = firstOrder)
                secondId -> account.copy(sortOrder = secondOrder)
                else -> account
            }
        }
    }

    override suspend fun advanceHotpCounter(id: Long, expected: Long): Boolean {
        if (failOnAdvance) throw IOException("disk full")
        val current = accounts.value
        val target = current.firstOrNull { it.id == id } ?: return false
        if (target.counter != expected) return false
        accounts.value = current.map {
            if (it.id == id) it.copy(counter = it.counter + 1) else it
        }
        return true
    }

    /** 测试观察账户流的当前值。 */
    fun current(id: Long): OtpAccount? = accounts.value.firstOrNull { it.id == id }
}

internal class FakeClock(var now: Long = 1_000L) : Clock {
    var calls = 0
        private set

    override fun nowMillis(): Long {
        calls++
        return now
    }
}

internal class FakeSettings(enabled: Boolean) : AuthenticatorLockSettings {
    val state = MutableStateFlow(enabled)
    val writes = mutableListOf<Boolean>()

    override fun observeEnabled(): Flow<Boolean> = state

    override suspend fun setEnabled(enabled: Boolean): Boolean {
        writes += enabled
        state.value = enabled
        return true
    }
}

internal class FakeCapability(var available: Boolean) : BiometricCapability {
    override fun canAuthenticate(): Boolean = available
}

internal class FakeOffset(private val offset: Long?) : TimeOffsetProvider {
    override suspend fun offsetMillis(): Long? = offset
}
