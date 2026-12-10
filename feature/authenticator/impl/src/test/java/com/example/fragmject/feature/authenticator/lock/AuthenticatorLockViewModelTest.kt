package com.example.fragmject.feature.authenticator.lock

import com.example.fragmject.core.domain.authenticator.AuthenticatorLockSettings
import com.example.fragmject.core.testing.MainDispatcherRule
import com.example.fragmject.feature.authenticator.utils.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 闸门合成规则：开关未读出时不能当成已关闭，宽限期与设备能力要正确反映到状态。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatorLockViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = FakeClock()

    @Test
    fun `开关关闭时直接放行`() = runTest {
        val viewModel = createViewModel(enabled = false)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }

        assertEquals(AuthenticatorLockGateState.Unlocked, viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `开关开启且会话锁定时进入锁定`() = runTest {
        val viewModel = createViewModel(enabled = true)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = true), viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `认证成功解锁`() = runTest {
        val viewModel = createViewModel(enabled = true)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }
        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = true), viewModel.state.value)

        viewModel.onAuthSucceeded()

        assertEquals(AuthenticatorLockGateState.Unlocked, viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `退到后台超过宽限期后重新锁定`() = runTest {
        val viewModel = createViewModel(enabled = true)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }
        viewModel.onAuthSucceeded()

        viewModel.onAppBackground()
        advanceTimeBy(AuthenticatorLockSession.BACKGROUND_GRACE_MS + 1)
        runCurrent()

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = true), viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `退到后台宽限期内回来保持解锁`() = runTest {
        val viewModel = createViewModel(enabled = true)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }
        viewModel.onAuthSucceeded()

        viewModel.onAppBackground()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.onAppForeground()

        assertEquals(AuthenticatorLockGateState.Unlocked, viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `离开验证器后重新进入才锁定`() = runTest {
        val session = newSession()
        val first = createViewModel(enabled = true, session = session)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { first.state.collect() }
        first.onGateAttached()
        first.onAuthSucceeded()
        assertEquals(AuthenticatorLockGateState.Unlocked, first.state.value)

        first.onGateDetached()
        // 不立即锁，只是记下离开时间
        assertEquals(AuthenticatorLockGateState.Unlocked, first.state.value)

        clock.now += AuthenticatorLockSession.REENTRY_GRACE_MS + 1
        // 新 entry 的 ViewModel 创建时结算宽限期
        val second = createViewModel(enabled = true, session = session)
        val secondJob = launch(UnconfinedTestDispatcher(testScheduler)) { second.state.collect() }

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = true), second.state.value)
        job.cancel()
        secondJob.cancel()
    }

    @Test
    fun `设备无可用认证方式时给出关闭锁的出口`() = runTest {
        val viewModel = createViewModel(enabled = true, available = false)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = false), viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `弹窗报不可用后切换为不可认证`() = runTest {
        val viewModel = createViewModel(enabled = true)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }

        viewModel.onAuthenticatorUnavailable()

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = false), viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `重新探测能力后恢复可认证`() = runTest {
        val capability = FakeCapability(available = false)
        val viewModel = createViewModel(enabled = true, capability = capability)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }
        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = false), viewModel.state.value)

        capability.available = true
        viewModel.refreshCapability()

        assertEquals(AuthenticatorLockGateState.Locked(canAuthenticate = true), viewModel.state.value)
        job.cancel()
    }

    @Test
    fun `关闭锁会落盘`() = runTest {
        val settings = FakeSettings(enabled = true)
        val viewModel = createViewModel(enabled = true, settings = settings)

        viewModel.disableLock()

        assertFalse(settings.state.value)
        assertTrue(settings.writes.contains(false))
    }

    private fun TestScope.newSession(): AuthenticatorLockSession =
        AuthenticatorLockSession(clock = clock, scope = backgroundScope)

    private fun TestScope.createViewModel(
        enabled: Boolean,
        session: AuthenticatorLockSession = newSession(),
        available: Boolean = true,
        capability: FakeCapability = FakeCapability(available),
        settings: FakeSettings = FakeSettings(enabled),
    ): AuthenticatorLockViewModel = AuthenticatorLockViewModel(
        settings = settings,
        session = session,
        capability = capability,
    )

    private class FakeClock(var now: Long = 1_000L) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeSettings(enabled: Boolean) : AuthenticatorLockSettings {
        val state = MutableStateFlow(enabled)
        val writes = mutableListOf<Boolean>()

        override fun observeEnabled(): Flow<Boolean> = state

        override suspend fun setEnabled(enabled: Boolean) {
            writes += enabled
            state.value = enabled
        }
    }

    private class FakeCapability(var available: Boolean) : BiometricCapability {
        override fun canAuthenticate(): Boolean = available
    }
}
