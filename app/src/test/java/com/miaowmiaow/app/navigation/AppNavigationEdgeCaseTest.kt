package com.miaowmiaow.app.navigation

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.miaowmiaow.app.R
import com.miaowmiaow.app.session.SessionExpiryCoordinator
import com.miaowmiaow.app.session.SessionNavEvent
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.result.AuthExchange
import com.miaowmiaow.core.domain.result.AuthResult
import com.miaowmiaow.core.domain.session.CookieStore
import com.miaowmiaow.core.domain.session.SessionExpiryNotifier
import com.miaowmiaow.core.domain.state.AuthObservation
import com.miaowmiaow.core.domain.state.AuthSessionChange
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.model.User
import com.miaowmiaow.feature.article.ArticleWebNavKey
import com.miaowmiaow.feature.auth.LoginNavKey
import com.miaowmiaow.feature.auth.RegisterNavKey
import com.miaowmiaow.feature.collection.MyCollectNavKey
import com.miaowmiaow.feature.collection.ShareArticleNavKey
import com.miaowmiaow.feature.home.MainNavKey
import com.miaowmiaow.feature.search.SearchNavKey
import com.miaowmiaow.feature.user.MyCoinNavKey
import com.miaowmiaow.feature.user.RankNavKey
import com.miaowmiaow.feature.user.SettingNavKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import kotlin.time.Duration.Companion.milliseconds

private fun String.toUri(): Uri = Uri.parse(this)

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
            onAuthSuccess = { _, _ -> },
        )

        assertEquals(32, events.size)
        assertEquals(TestKey(2), events.first())
        assertEquals(TestKey(33), events.last())
    }

    @Test
    fun `restored protected full screen and detail are hidden until authorized and never become redirects`() = runTest {
        listOf(false, true).forEach { expanded ->
            val fixture = Fixture(backgroundScope, AuthStatus.UNKNOWN, expanded)
            val host = fixture.host
            val key = if (expanded) MyCollectNavKey else ShareArticleNavKey
            val stack = if (expanded) host.details else host.backStack
            stack.add(key)
            assertFalse(canRenderRoute(key, fixture.vm.currentStatus()))
            host.reconcile(null, null)
            assertTrue(key in stack)

            fixture.auth.observe(AuthSessionChange.Restored, AuthStatus.LOGGED_OUT)
            host.reconcile(null, null)
            assertEquals(listOf(MainNavKey, LoginNavKey), host.backStack)
            assertFalse(key in stack)
            val attempt = checkNotNull(fixture.vm.authEntry).beginAttempt()
            fixture.vm.expectCompletion(attempt, fixture.commit())
            fixture.observeCommit()
            host.reconcile(null, null)
            assertEquals(listOf(MainNavKey), host.backStack)
            assertTrue(host.details.isEmpty())
        }
    }

    @Test
    fun `restoration keeps a confirmed session and cleans hidden old keys without login prompting`() = runTest {
        val fixture = Fixture(backgroundScope, AuthStatus.LOGGED_IN, expanded = true)
        val host = fixture.host
        host.backStack.add(ShareArticleNavKey)
        host.backStack.add(RankNavKey)
        host.details.add(MyCollectNavKey)
        host.reconcile(null, null)
        assertTrue(canRenderRoute(MyCollectNavKey, fixture.vm.currentStatus()))
        assertEquals(listOf(MyCollectNavKey), host.details)

        fixture.auth.observe(AuthSessionChange.Restored, AuthStatus.LOGGED_OUT)
        host.reconcile(null, null)
        assertEquals(listOf(MainNavKey, RankNavKey), host.backStack)
        assertTrue(host.details.isEmpty())
        // AnimatedVisibility may still request the previous detail during its exit.
        assertFalse(canRenderRoute(MyCollectNavKey, fixture.vm.currentStatus()))
    }

    @Test
    fun `fresh observed commit resumes deferred navigation once and ignores queued old success`() = runTest {
        val fixture = Fixture(backgroundScope, AuthStatus.UNKNOWN, expanded = true)
        val host = fixture.host
        val vm = fixture.vm
        host.navigate(MyCollectNavKey)
        assertEquals(MyCollectNavKey, vm.deferredNavigation)
        fixture.auth.observe(AuthSessionChange.Restored, AuthStatus.LOGGED_OUT)
        host.reconcile(null, null)
        assertEquals(listOf(MainNavKey, LoginNavKey), host.backStack)
        val oldAttempt = checkNotNull(vm.authEntry).beginAttempt()
        val oldCommit = fixture.commit()

        host.reconcile(listOf(MainNavKey, RankNavKey), null)
        assertEquals(listOf(RankNavKey), host.details)
        host.navigate(MyCoinNavKey)
        // A logged-out observation of the new commit is needed before starting the next auth entry.
        fixture.auth.observe(fixture.coordinator.sessionChange.value, AuthStatus.LOGGED_OUT)
        host.reconcile(null, null)
        val attempt = checkNotNull(vm.authEntry).beginAttempt()
        vm.expectCompletion(oldAttempt, oldCommit)
        assertNull(vm.completion)

        val commit = fixture.commit()
        vm.expectCompletion(attempt, commit)
        host.reconcile(null, null)
        assertEquals(LoginNavKey, host.backStack.last())
        assertEquals(listOf(RankNavKey), host.details)
        fixture.observeCommit()
        host.reconcile(null, null)
        host.reconcile(null, null)
        assertEquals(listOf(MainNavKey), host.backStack)
        assertEquals(listOf(MyCoinNavKey), host.details)
    }

    @Test
    fun `registration back discards redirect and confirmation timeout requires explicit resubmission`() = runTest {
        val fixture = Fixture(backgroundScope)
        val host = fixture.host
        val vm = fixture.vm
        host.navigate(ShareArticleNavKey)
        host.navigate(RegisterNavKey)
        val registration = checkNotNull(vm.authEntry).beginAttempt()
        host.navigateUp()
        vm.expectCompletion(registration, fixture.commit())
        assertNull(vm.completion)
        val first = checkNotNull(vm.authEntry).beginAttempt()
        vm.expectCompletion(first, fixture.commit())
        advanceTimeBy((AUTH_CONFIRMATION_TIMEOUT_MS + 1).milliseconds)
        assertEquals(R.string.session_confirmation_retry, host.reconcile(null, null))
        fixture.observeCommit()
        vm.expectCompletion(first, 2L)
        host.reconcile(null, null)
        assertEquals(LoginNavKey, host.backStack.last())

        val retry = checkNotNull(vm.authEntry).beginAttempt()
        vm.expectCompletion(retry, fixture.commit())
        fixture.observeCommit()
        host.reconcile(null, null)
        assertEquals(listOf(MainNavKey), host.backStack)
    }

    @Test
    fun `Expired wins over valid hot link while invalid link leaves the pending flow intact`() = runTest {
        val fixture = Fixture(backgroundScope)
        val host = fixture.host
        host.navigate(ShareArticleNavKey)
        val entry = checkNotNull(fixture.vm.authEntry)
        val invalid = DeepLinkRequest(uri = "fragmject://com.miaowmiaow.fragment.project/unknown".toUri())
        host.reconcile(matchDeepLink(invalid), null)
        assertEquals(entry, fixture.vm.authEntry)

        fixture.observeCommit()
        runCurrent()
        fixture.notifier.notifyExpired()
        runCurrent()
        assertEquals(SessionNavEvent.Expired, fixture.vm.pendingSessionEvent.value)
        assertFalse(canRenderRoute(ShareArticleNavKey, fixture.vm.currentStatus()))
        host.reconcile(listOf(MainNavKey, RankNavKey), null)
        assertEquals(listOf(MainNavKey, LoginNavKey), host.backStack)
        assertNull(fixture.vm.pendingSessionEvent.value)
        assertFalse(entry === fixture.vm.authEntry)
    }

    @Test
    fun `return to main also closes the expanded settings pane`() = runTest {
        val fixture = Fixture(backgroundScope, expanded = true)
        fixture.host.navigate(SettingNavKey)
        assertEquals(listOf(SettingNavKey), fixture.host.details)
        fixture.host.popBackStack(MainNavKey)
        assertTrue(fixture.host.details.isEmpty())
    }

    private data class TestKey(val id: Int) : NavKey

    private class Fixture(scope: CoroutineScope, initial: AuthStatus = AuthStatus.LOGGED_OUT, expanded: Boolean = false) {
        val auth = FakeAuthState(initial)
        val notifier = SessionExpiryNotifier()
        val coordinator = AuthSessionCoordinator(FakeCookieStore(), FakeUserRepository())
        val expiry = SessionExpiryCoordinator(auth, notifier, coordinator, scope, System::nanoTime).also { it.start() }
        val vm = AppNavViewModel(auth, expiry, coordinator)
        val host = AppNavHost(mutableListOf(MainNavKey), mutableListOf(), vm, { expanded }, {})

        suspend fun commit(): Long = (coordinator.authenticate {
            AuthExchange.Success(User(id = 1), "ok")
        } as AuthResult.Success).commitId

        fun observeCommit() = auth.observe(coordinator.sessionChange.value, AuthStatus.LOGGED_IN)
    }

    private class FakeAuthState(initial: AuthStatus) : AuthState {
        override val status = MutableStateFlow(initial)
        override val observation = MutableStateFlow(AuthObservation(AuthSessionChange.Restored, initial))

        fun observe(change: AuthSessionChange, newStatus: AuthStatus) {
            observation.value = AuthObservation(change, newStatus)
            status.value = newStatus
        }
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
