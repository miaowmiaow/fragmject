package com.example.fragmject.feature.authenticator.lock

import com.example.fragmject.feature.authenticator.utils.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁会话的失效规则：页面间跳转不能重复弹窗；退后台与离开验证器都有各自宽限期。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatorLockSessionTest {

    private val clock = FakeClock()

    @Test
    fun `初始为锁定`() = runTest {
        assertFalse(newSession().unlocked.value)
    }

    @Test
    fun `认证成功后解锁`() = runTest {
        val session = newSession()

        session.unlock()

        assertTrue(session.unlocked.value)
    }

    @Test
    fun `退到后台宽限期内回来不重新验证`() = runTest {
        val session = newSession()
        session.unlock()

        session.onAppBackground()
        advanceTimeBy(10_000)
        runCurrent()
        session.onAppForeground()

        assertTrue(session.unlocked.value)
    }

    @Test
    fun `退到后台超过宽限期自动锁定`() = runTest {
        val session = newSession()
        session.unlock()

        session.onAppBackground()
        advanceTimeBy(AuthenticatorLockSession.BACKGROUND_GRACE_MS + 1)
        runCurrent()

        assertFalse(session.unlocked.value)
    }

    @Test
    fun `定时任务被拖延时前台兜底锁定`() = runTest {
        val session = newSession()
        session.unlock()

        session.onAppBackground()
        // 不推进调度器，只推进业务时钟，模拟 Doze 让 delay 没有按时执行
        clock.now += AuthenticatorLockSession.BACKGROUND_GRACE_MS + 1_000
        session.onAppForeground()

        assertFalse(session.unlocked.value)
    }

    @Test
    fun `页面间跳转时计数不归零不失效`() = runTest {
        val session = newSession()
        session.onGateAttached()
        session.onGateAttached()
        session.unlock()

        // 新页面先挂载、旧页面后卸载：剩 1 个 gate
        session.onGateDetached()

        assertTrue(session.unlocked.value)
    }

    @Test
    fun `最后一个 gate 卸载后不立即锁定`() = runTest {
        val session = newSession()
        session.onGateAttached()
        session.unlock()

        session.onGateDetached()

        assertTrue(session.unlocked.value)
    }

    @Test
    fun `离开宽限期内再次进入不锁定`() = runTest {
        val session = newSession()
        session.onGateAttached()
        session.unlock()
        session.onGateDetached()

        clock.now += AuthenticatorLockSession.REENTRY_GRACE_MS - 100
        session.onGateEntered()

        assertTrue(session.unlocked.value)
    }

    @Test
    fun `离开超过宽限期后再次进入才锁定`() = runTest {
        val session = newSession()
        session.onGateAttached()
        session.unlock()
        session.onGateDetached()

        clock.now += AuthenticatorLockSession.REENTRY_GRACE_MS + 1
        session.onGateEntered()

        assertFalse(session.unlocked.value)
    }

    @Test
    fun `多余的卸载不会把计数压成负数`() = runTest {
        val session = newSession()
        session.onGateDetached()
        session.unlock()

        // 计数保持 0，再卸载一次也只是记录离开时间，不立即锁
        session.onGateDetached()

        assertTrue(session.unlocked.value)
    }

    private fun TestScope.newSession(): AuthenticatorLockSession =
        AuthenticatorLockSession(clock = clock, scope = backgroundScope)

    private class FakeClock(var now: Long = 1_000L) : Clock {
        override fun nowMillis(): Long = now
    }
}
