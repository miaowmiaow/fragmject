package com.miaowmiaow.app.session

import android.app.Application
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.domain.session.SessionExpiryNotifier
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.milliseconds

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SessionExpiryCoordinatorTest {

    private class FakeAuthState(initial: AuthStatus) : AuthState {
        val flow = MutableStateFlow(initial)
        override val status: StateFlow<AuthStatus> = flow
    }

    private class FakeCookieStore : CookieStore {
        var clearCalls = 0
        override fun getCookie(url: String): String? = null
        override fun setCookie(url: String, value: String) = Unit
        override fun flush() = Unit
        override suspend fun clearSession() {
            clearCalls++
        }
    }

    private class FakeUserRepository : UserRepository {
        var clearCalls = 0
        override fun observeCurrentUser(): Flow<User?> = flowOf(null)
        override suspend fun saveUser(user: User) = Unit
        override suspend fun clearUser() {
            clearCalls++
        }
    }

    private class Fixture(initial: AuthStatus) {
        var nano = 0L
        val authState = FakeAuthState(initial)
        val cookies = FakeCookieStore()
        val users = FakeUserRepository()
        val notifier = SessionExpiryNotifier { nano }
        val coordinator = SessionExpiryCoordinator(
            authState = authState,
            notifier = notifier,
            authSessionCoordinator = AuthSessionCoordinator(cookies, users),
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            nanoClock = { nano },
        ).also { it.start() }

        fun waitForEvent(event: SessionNavEvent) = runBlocking {
            val deadline = System.currentTimeMillis() + 5_000
            while (coordinator.pending.value != event) {
                if (System.currentTimeMillis() > deadline) {
                    error("timeout waiting for $event, got ${coordinator.pending.value}")
                }
                delay(5.milliseconds)
            }
        }
    }

    @Test
    fun `logged in expiry invalidates session and publishes Expired`() {
        val f = Fixture(AuthStatus.LOGGED_IN)
        f.nano = 100
        f.notifier.notifyExpired()
        f.waitForEvent(SessionNavEvent.Expired)

        assertEquals(1, f.cookies.clearCalls)
        assertEquals(1, f.users.clearCalls)
        assertFalse(f.coordinator.consume(SessionNavEvent.LoginRequired))
        assertTrue(f.coordinator.consume(SessionNavEvent.Expired))
        assertFalse(f.coordinator.consume(SessionNavEvent.Expired))
    }

    @Test
    fun `unknown status waits until logged in then treats as expired`() {
        val f = Fixture(AuthStatus.UNKNOWN)
        f.nano = 100
        f.notifier.notifyExpired()
        Thread.sleep(100)
        assertEquals(null, f.coordinator.pending.value)

        f.nano = 200
        f.authState.flow.value = AuthStatus.LOGGED_IN
        f.waitForEvent(SessionNavEvent.Expired)
        assertEquals(1, f.cookies.clearCalls)
    }

    @Test
    fun `logged out -1001 publishes LoginRequired without clearing session`() {
        val f = Fixture(AuthStatus.LOGGED_OUT)
        f.nano = 100
        f.notifier.notifyExpired()
        f.waitForEvent(SessionNavEvent.LoginRequired)
        assertEquals(0, f.cookies.clearCalls)
    }

    @Test
    fun `second signal after Expired is suppressed until next login`() {
        val f = Fixture(AuthStatus.LOGGED_IN)
        f.nano = 100
        f.notifier.notifyExpired()
        f.waitForEvent(SessionNavEvent.Expired)
        assertTrue(f.coordinator.consume(SessionNavEvent.Expired))

        // 登录已失效后（LOGGED_OUT）再来 -1001：抑制，不再产生 LoginRequired
        f.authState.flow.value = AuthStatus.LOGGED_OUT
        f.nano = 500
        f.notifier.notifyExpired()
        Thread.sleep(200)
        assertEquals(null, f.coordinator.pending.value)

        // 再次登录后解除抑制
        f.nano = 1_000
        f.authState.flow.value = AuthStatus.LOGGED_IN
        Thread.sleep(100)
        f.nano = 1_100
        f.notifier.notifyExpired()
        f.waitForEvent(SessionNavEvent.Expired)
    }

    @Test
    fun `signal emitted before latest login is discarded`() {
        val f = Fixture(AuthStatus.LOGGED_IN)
        // 模拟上一会话残留信号：emittedAt 早于最近一次 LOGGED_IN 时刻
        val stale = f.nano
        f.nano = 10_000
        f.authState.flow.value = AuthStatus.LOGGED_OUT
        Thread.sleep(50)
        f.authState.flow.value = AuthStatus.LOGGED_IN
        Thread.sleep(100)
        f.nano = stale
        f.notifier.notifyExpired()
        Thread.sleep(200)
        assertEquals(null, f.coordinator.pending.value)
        assertEquals(0, f.cookies.clearCalls)
    }
}
