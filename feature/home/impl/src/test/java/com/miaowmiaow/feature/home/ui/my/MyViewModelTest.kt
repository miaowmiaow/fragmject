package com.miaowmiaow.feature.home.ui.my

import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.model.User
import com.miaowmiaow.core.testing.FakeUserRepository
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 我的页用户态：未登录或未读到本地用户时保持空用户，避免 UI 展示上一账号残留。 */
class MyViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeAuthState(initial: AuthStatus = AuthStatus.LOGGED_OUT) : AuthState {
        override val status: StateFlow<AuthStatus> = MutableStateFlow(initial)
    }

    @Test
    fun `init - keeps the empty user until room emits`() = runTest {
        val repo = FakeUserRepository(flow { awaitCancellation() })

        val viewModel = MyViewModel(repo, FakeAuthState())

        assertEquals(0L, viewModel.uiState.value.user.id)
        assertEquals("", viewModel.uiState.value.user.username)
        assertEquals("", viewModel.uiState.value.user.nickname)
    }

    @Test
    fun `emitted user replaces the empty user`() = runTest {
        val users = MutableStateFlow<User?>(User(id = 7, username = "alice", nickname = "Alice"))
        val viewModel = MyViewModel(FakeUserRepository(users), FakeAuthState(AuthStatus.LOGGED_IN))

        assertEquals(7L, viewModel.uiState.value.user.id)
        assertEquals("alice", viewModel.uiState.value.user.username)
        assertEquals("Alice", viewModel.uiState.value.user.nickname)
        assertEquals(AuthStatus.LOGGED_IN, viewModel.uiState.value.authStatus)
    }

    @Test
    fun `logout emission falls back to the empty user`() = runTest {
        val users = MutableStateFlow<User?>(User(id = 7, username = "alice"))
        val viewModel = MyViewModel(FakeUserRepository(users), FakeAuthState(AuthStatus.LOGGED_IN))

        users.value = null

        assertEquals(0L, viewModel.uiState.value.user.id)
        assertEquals("", viewModel.uiState.value.user.username)
    }
}
