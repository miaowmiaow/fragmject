package com.miaowmiaow.app.navigation

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.miaowmiaow.app.session.SessionExpiryCoordinator
import com.miaowmiaow.app.session.SessionNavEvent
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.domain.session.SessionExpiryNotifier
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.model.User
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.home.MainNavKey
import com.miaowmiaow.feature.search.SearchNavKey
import com.miaowmiaow.feature.user.RankNavKey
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.core.net.toUri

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
            Intent(Intent.ACTION_VIEW, "fragmject://com.miaowmiaow.fragment.project/rank".toUri()),
        )
        assertEquals(listOf(MainNavKey, RankNavKey), rank)

        val search = resolveDeepLinkBackStack(
            Intent(Intent.ACTION_VIEW,
                "fragmject://com.miaowmiaow.fragment.project/search/kotlin".toUri()),
        )
        assertEquals(listOf(MainNavKey, SearchNavKey("kotlin")), search)

        val encoded = Uri.encode("https://example.com/a?b=1")
        val web = resolveDeepLinkBackStack(
            Intent(Intent.ACTION_VIEW,
                "fragmject://com.miaowmiaow.fragment.project/web/$encoded".toUri()),
        )
        assertEquals(2, web.size)
        assertEquals("https://example.com/a?b=1", (web[1] as ArticleWebNavKey).url)

        val unsafe = Uri.encode("javascript:alert(1)")
        assertEquals(
            listOf(MainNavKey),
            resolveDeepLinkBackStack(
                Intent(Intent.ACTION_VIEW,
                    "fragmject://com.miaowmiaow.fragment.project/web/$unsafe".toUri()),
            ),
        )
        assertNull(
            matchDeepLink(DeepLinkRequest(uri = "fragmject://com.miaowmiaow.fragment.project/unknown".toUri())),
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
        val authState = FakeAuthState(AuthStatus.LOGGED_IN)
        val coordinator = SessionExpiryCoordinator(
            authState = authState,
            notifier = SessionExpiryNotifier(),
            authSessionCoordinator = AuthSessionCoordinator(FakeCookieStore(), FakeUserRepository()),
            appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
            nanoClock = { System.nanoTime() },
        )
        val viewModel = AppNavViewModel(authState, coordinator)

        assertEquals(AuthStatus.LOGGED_IN, viewModel.authStatus.value)
        assertNull(viewModel.pendingSessionEvent.value)
        assertEquals(false, viewModel.consumeSessionEvent(SessionNavEvent.Expired))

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
