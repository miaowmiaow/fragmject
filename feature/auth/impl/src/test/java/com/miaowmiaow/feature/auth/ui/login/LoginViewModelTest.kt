package com.miaowmiaow.feature.auth.ui.login

import com.miaowmiaow.core.domain.auth.AuthGateway
import com.miaowmiaow.core.domain.result.AuthExchange
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.domain.usecase.LoginUseCase
import com.miaowmiaow.core.model.User
import com.miaowmiaow.core.navigation.contract.AuthEntryToken
import com.miaowmiaow.core.testing.FakeAuthGateway
import com.miaowmiaow.core.testing.FakeCookieStore
import com.miaowmiaow.core.testing.FakeUserRepository
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [LoginViewModel] 测试：表单校验前置、三态映射与一次性结果事件。
 *
 * 空用户名/密码必须在 UseCase 层拦下、不触达网关；成功与失败分别映射到
 * [LoginUiEffect.LoggedIn] / [LoginUiEffect.ShowError]，同时状态必须回到 [LoginUiState.Idle] 以便重试。
 */
class LoginViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `login with blank username - reports error without hitting gateway`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = LoginViewModel(loginUseCase(gateway))

        viewModel.login("", "pass")

        assertEquals(LoginUiEffect.ShowError("用户名不能为空"), viewModel.effects.first())
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)
        assertTrue(gateway.loginCalls.isEmpty())
    }

    @Test
    fun `login with blank password - reports error without hitting gateway`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = LoginViewModel(loginUseCase(gateway))

        viewModel.login("user", "")

        assertEquals(LoginUiEffect.ShowError("密码不能为空"), viewModel.effects.first())
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)
        assertTrue(gateway.loginCalls.isEmpty())
    }

    @Test
    fun `login success - emits success event`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = LoginViewModel(loginUseCase(gateway))

        viewModel.login("user", "pass")

        assertEquals(LoginUiEffect.LoggedIn("登录成功", null, 1L), viewModel.effects.first())
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)
        assertEquals(listOf("user" to "pass"), gateway.loginCalls)
    }

    @Test
    fun `login failure - emits error event`() = runTest {
        val gateway = FakeAuthGateway(loginResult = AuthExchange.Failure("密码错误"))
        val viewModel = LoginViewModel(loginUseCase(gateway))

        viewModel.login("user", "wrong")

        assertEquals(LoginUiEffect.ShowError("密码错误"), viewModel.effects.first())
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun `failed login returns to idle and allows retry`() = runTest {
        val gateway = FakeAuthGateway(loginResult = AuthExchange.Failure("密码错误"))
        val viewModel = LoginViewModel(loginUseCase(gateway))

        viewModel.login("user", "wrong")
        assertEquals(LoginUiEffect.ShowError("密码错误"), viewModel.effects.first())
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)

        viewModel.login("user", "pass")

        assertEquals(LoginUiEffect.ShowError("密码错误"), viewModel.effects.first())
        assertEquals(2, gateway.loginCallCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `duplicate login while loading - only one request`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeAuthGateway().apply {
            loginHandler = {
                gate.await()
                AuthExchange.Success(User(id = 1, username = "alice"), "登录成功")
            }
        }
        val viewModel = LoginViewModel(loginUseCase(gateway))

        val oldEntry = AuthEntryToken()
        val newEntry = AuthEntryToken()
        viewModel.login("user", "pass", oldEntry)
        assertEquals(LoginUiState.Loading, viewModel.uiState.value)

        // 第二次提交必须被 in-flight 守卫丢弃；队列中的成功仍归属于旧 entry。
        viewModel.login("user", "pass", newEntry)
        assertEquals(1, gateway.loginCallCount)

        gate.complete(Unit)
        advanceUntilIdle()
        val effect = viewModel.effects.first() as LoginUiEffect.LoggedIn
        assertTrue(oldEntry.owns(checkNotNull(effect.attempt)))
        assertTrue(!newEntry.owns(checkNotNull(effect.attempt)))
        assertEquals(1L, effect.commitId)
        assertEquals(LoginUiState.Idle, viewModel.uiState.value)
    }

    private fun loginUseCase(gateway: AuthGateway): LoginUseCase =
        LoginUseCase(gateway, AuthSessionCoordinator(FakeCookieStore(), FakeUserRepository()))
}
