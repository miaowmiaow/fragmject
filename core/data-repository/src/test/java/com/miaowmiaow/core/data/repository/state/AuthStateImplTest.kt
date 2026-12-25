package com.miaowmiaow.core.data.repository.state

import com.miaowmiaow.core.android.platform.app.AppCoroutineScope
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.state.AuthObservation
import com.miaowmiaow.core.domain.state.AuthSessionChange
import com.miaowmiaow.core.model.User
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class AuthStateImplTest {

    private class FakeUserRepository(private val users: Flow<User?>) : UserRepository {
        override suspend fun saveUser(user: User) = error("unused")
        override suspend fun clearUser() = error("unused")
        override fun observeCurrentUser(): Flow<User?> = users
    }

    private fun <T> withState(
        users: Flow<User?>,
        changes: MutableStateFlow<AuthSessionChange> = MutableStateFlow(AuthSessionChange.Restored),
        block: suspend (AuthStateImpl) -> T,
    ): T {
        val scope = AppCoroutineScope()
        try {
            return runBlocking { block(AuthStateImpl(FakeUserRepository(users), scope, changes)) }
        } finally {
            scope.cancel()
        }
    }

    private suspend fun AuthStateImpl.resolved(): AuthStatus =
        withTimeout(5_000.milliseconds) { status.first { it != AuthStatus.UNKNOWN } }

    @Test
    fun `status stays unknown until the local user is read`() {
        val neverEmits = flow<User?> { awaitCancellation() }
        withState(neverEmits) { auth ->
            assertEquals(AuthStatus.UNKNOWN, auth.status.value)
        }
    }

    @Test
    fun `no user means logged out`() {
        withState(flowOf(null)) { auth -> assertEquals(AuthStatus.LOGGED_OUT, auth.resolved()) }
    }

    @Test
    fun `valid user means logged in`() {
        withState(flowOf(User(id = 1, username = "test"))) { auth ->
            assertEquals(AuthStatus.LOGGED_IN, auth.resolved())
        }
    }

    @Test
    fun `user without positive id means logged out`() {
        withState(flowOf(User(id = 0, username = "ghost"))) { auth ->
            assertEquals(AuthStatus.LOGGED_OUT, auth.resolved())
        }
    }

    @Test
    fun `read failure resolves to logged out instead of staying unknown`() {
        withState(flow { throw IOException("database unavailable") }) { auth ->
            assertEquals(AuthStatus.LOGGED_OUT, auth.resolved())
        }
    }

    @Test
    fun `only the committed account confirms a fresh observation`() {
        val users = MutableStateFlow<User?>(User(id = 1))
        val changes = MutableStateFlow<AuthSessionChange>(AuthSessionChange.Restored)
        withState(users, changes) { state ->
            assertEquals(AuthStatus.LOGGED_IN, state.resolved())
            val committed = AuthSessionChange.Committed(1, userId = 2, cleanupGeneration = 0)
            changes.value = committed
            assertEquals(AuthStatus.LOGGED_OUT, withTimeout(5_000.milliseconds) {
                state.observation.first { it.change == committed }.status
            })
            users.value = User(id = 2)
            withTimeout(5_000.milliseconds) { state.observation.first { it == AuthObservation(committed, AuthStatus.LOGGED_IN) } }
            // Even if clearing the user row failed, a committed process-local clear stays closed.
            val cleared = AuthSessionChange.Cleared(1)
            changes.value = cleared
            assertEquals(AuthStatus.LOGGED_OUT, withTimeout(5_000.milliseconds) {
                state.observation.first { it.change == cleared }.status
            })
        }
    }

    @Test
    fun `status follows later user changes`() {
        val users = MutableSharedFlow<User?>(replay = 1)
        withState(users) { auth ->
            users.emit(User(id = 7, username = "a"))
            assertEquals(AuthStatus.LOGGED_IN, auth.resolved())
            users.emit(null)
            assertEquals(AuthStatus.LOGGED_OUT, withTimeout(5_000.milliseconds) { auth.status.first { it == AuthStatus.LOGGED_OUT } })
        }
    }
}
