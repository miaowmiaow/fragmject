package com.miaowmiaow.feature.auth.ui.register

import com.miaowmiaow.core.domain.auth.AuthGateway
import com.miaowmiaow.core.domain.result.AuthExchange
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.domain.usecase.RegisterUseCase
import com.miaowmiaow.core.model.User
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
 * [RegisterViewModel] 测试：本地校验不触达网关、结果事件映射与状态复位。
 */
class RegisterViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `register with blank username - reports error without hitting gateway`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("", "pass", "pass")

        assertEquals(RegisterUiEffect.ShowError("用户名不能为空"), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)
        assertTrue(gateway.registerCalls.isEmpty())
    }

    @Test
    fun `register with mismatched passwords - reports error without hitting gateway`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("user", "pass", "other")

        assertEquals(RegisterUiEffect.ShowError("两次密码不一样"), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)
        assertTrue(gateway.registerCalls.isEmpty())
    }

    @Test
    fun `register success - emits success event`() = runTest {
        val gateway = FakeAuthGateway()
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("user", "pass", "pass")

        assertEquals(RegisterUiEffect.Registered("注册成功", null, 1L), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)
        assertEquals(listOf(Triple("user", "pass", "pass")), gateway.registerCalls)
    }

    @Test
    fun `register failure - emits error event`() = runTest {
        val gateway = FakeAuthGateway(registerResult = AuthExchange.Failure("用户名已存在"))
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("user", "pass", "pass")

        assertEquals(RegisterUiEffect.ShowError("用户名已存在"), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun `failed register returns to idle and allows retry`() = runTest {
        val gateway = FakeAuthGateway(registerResult = AuthExchange.Failure("用户名已存在"))
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("user", "pass", "pass")
        assertEquals(RegisterUiEffect.ShowError("用户名已存在"), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)

        viewModel.register("user", "pass", "pass")

        assertEquals(RegisterUiEffect.ShowError("用户名已存在"), viewModel.effects.first())
        assertEquals(2, gateway.registerCallCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `duplicate register while loading - only one request`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeAuthGateway().apply {
            registerHandler = {
                gate.await()
                AuthExchange.Success(User(id = 2, username = "bob"), "注册成功")
            }
        }
        val viewModel = RegisterViewModel(registerUseCase(gateway))

        viewModel.register("user", "pass", "pass")
        assertEquals(RegisterUiState.Loading, viewModel.uiState.value)

        viewModel.register("user", "pass", "pass")
        assertEquals(1, gateway.registerCallCount)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(RegisterUiEffect.Registered("注册成功", null, 1L), viewModel.effects.first())
        assertEquals(RegisterUiState.Idle, viewModel.uiState.value)
    }

    private fun registerUseCase(gateway: AuthGateway): RegisterUseCase =
        RegisterUseCase(gateway, AuthSessionCoordinator(FakeCookieStore(), FakeUserRepository()))
}
