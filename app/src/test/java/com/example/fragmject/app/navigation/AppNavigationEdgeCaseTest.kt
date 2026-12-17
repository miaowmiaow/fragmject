package com.example.fragmject.app.navigation

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.example.fragmject.core.domain.AuthState
import com.example.fragmject.core.domain.AuthStatus
import com.example.fragmject.core.domain.repository.UserRepository
import com.example.fragmject.core.domain.session.CookieStore
import com.example.fragmject.core.domain.session.SessionExpiryNotifier
import com.example.fragmject.core.domain.usecase.AuthSessionCoordinator
import com.example.fragmject.core.model.User
import com.example.fragmject.feature.article.WebNavKey
import com.example.fragmject.feature.home.MainNavKey
import com.example.fragmject.feature.search.SearchNavKey
import com.example.fragmject.feature.user.RankNavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AppNavigationEdgeCaseTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `deep link back stack resolves supported links and rejects unsafe targets`() {
        assertEquals(listOf(MainNavKey), resolveDeepLinkBackStack(null))
        assertEquals(listOf(MainNavKey), resolveDeepLinkBackStack(Intent()))

        val rank = resolveDeepLinkBackStack(
            Intent(Intent.ACTION_VIEW, Uri.parse("fragmject://com.example.fragment.project/rank")),
        )
        assertEquals(listOf(MainNavKey, RankNavKey), rank)

        val search = resolveDeepLinkBackStack(
            Intent(Intent.ACTION_VIEW, Uri.parse("fragmject://com.example.fragment.project/search/kotlin")),
        )
        assertEquals(listOf(MainNavKey, SearchNavKey("kotlin")), search)

        val encoded = Uri.encode("https://example.com/a?b=1")
        val web = resolveDeepLinkBackStack(
            Intent(Intent.ACTION_VIEW, Uri.parse("fragmject://com.example.fragment.project/web/$encoded")),
        )
        assertEquals(2, web.size)
        assertEquals("https://example.com/a?b=1", (web[1] as WebNavKey).url)

        val unsafe = Uri.encode("javascript:alert(1)")
        assertEquals(
            listOf(MainNavKey),
            resolveDeepLinkBackStack(
                Intent(Intent.ACTION_VIEW, Uri.parse("fragmject://com.example.fragment.project/web/$unsafe")),
            ),
        )
        assertNull(
            matchDeepLink(DeepLinkRequest(uri = Uri.parse("fragmject://com.example.fragment.project/unknown"))),
        )
    }

    @Test
    fun `dispatcher queue drops oldest command beyond capacity`() {
        val dispatcher = NavigationDispatcher()
        repeat(33) { index -> dispatcher.navigate(TestKey(index + 1)) }
        val events = mutableListOf<NavKey>()

        dispatcher.bind(
            navigate = { events += it },
            navigateUp = {},
            popBackStack = {},
            onAuthSuccess = {},
        )

        assertEquals(32, events.size)
        assertEquals(TestKey(2), events.first())
        assertEquals(TestKey(33), events.last())
    }

    @Test
    fun `session expiry clears local session and consumes flags`() = runTest {
        val notifier = SessionExpiryNotifier()
        val cookies = FakeCookieStore()
        val users = FakeUserRepository()
        val coordinator = AuthSessionCoordinator(cookies, users)
        val authState = FakeAuthState(AuthStatus.LOGGED_IN)

        val viewModel = AppNavViewModel(authState, notifier, coordinator)

        assertEquals(AuthStatus.LOGGED_IN, viewModel.authStatus.value)
        assertFalse(viewModel.sessionExpired.value)
        assertFalse(viewModel.loginRequired.value)

        notifier.notifyExpired()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, cookies.clearCalls)
        assertEquals(1, users.clearCalls)
        assertTrue(viewModel.sessionExpired.value)
        assertFalse(viewModel.loginRequired.value)

        viewModel.consumeSessionExpired()
        assertFalse(viewModel.sessionExpired.value)

        // 未登录时收到 -1001 只引导登录，不应清空会话或提示「登录已过期」
        (authState.status as MutableStateFlow<AuthStatus>).value = AuthStatus.LOGGED_OUT
        assertEquals(AuthStatus.LOGGED_OUT, viewModel.authStatus.value)

        notifier.notifyExpired()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, cookies.clearCalls)
        assertEquals(1, users.clearCalls)
        assertFalse(viewModel.sessionExpired.value)
        assertTrue(viewModel.loginRequired.value)

        viewModel.consumeLoginRequired()
        assertFalse(viewModel.loginRequired.value)

        viewModel.setPendingRedirect(MainNavKey)
        assertEquals(MainNavKey, viewModel.consumePendingRedirect())
        assertNull(viewModel.consumePendingRedirect())

        viewModel.setPendingRedirect(MainNavKey)
        viewModel.clearPendingRedirect()
        assertNull(viewModel.consumePendingRedirect())

        assertNull(viewModel.deferredNavigationState.value)
        viewModel.deferredNavigationState.value = MainNavKey
        assertEquals(MainNavKey, viewModel.deferredNavigationState.value)
    }

    private data class TestKey(val id: Int) : NavKey

    private class FakeAuthState(initial: AuthStatus) : AuthState {
        override val status: StateFlow<AuthStatus> = MutableStateFlow(initial)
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
}
