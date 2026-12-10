package com.example.fragmject.feature.authenticator.lock

import com.example.fragmject.core.domain.authenticator.AuthenticatorLockSettings
import com.example.fragmject.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 开关弹窗的领域行为：认证在弹窗里完成，ViewModel 只负责落盘。
 */
class AuthenticatorLockSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `开启只落盘`() = runTest {
        val settings = FakeSettings(enabled = false)
        val viewModel = createViewModel(settings)

        viewModel.enable()

        assertTrue(settings.state.value)
        assertTrue(settings.writes == listOf(true))
    }

    @Test
    fun `关闭直接落盘`() = runTest {
        val settings = FakeSettings(enabled = true)
        val viewModel = createViewModel(settings)

        viewModel.disable()

        assertFalse(settings.state.value)
        assertTrue(settings.writes == listOf(false))
    }

    @Test
    fun `能力判定透传给 UI`() = runTest {
        val viewModel = createViewModel(
            settings = FakeSettings(enabled = false),
            available = false,
        )

        assertFalse(viewModel.canAuthenticate())
    }

    private fun createViewModel(
        settings: FakeSettings,
        available: Boolean = true,
    ): AuthenticatorLockSettingsViewModel = AuthenticatorLockSettingsViewModel(
        settings = settings,
        capability = { available },
    )

    private class FakeSettings(enabled: Boolean) : AuthenticatorLockSettings {
        val state = MutableStateFlow(enabled)
        val writes = mutableListOf<Boolean>()

        override fun observeEnabled(): Flow<Boolean> = state

        override suspend fun setEnabled(enabled: Boolean) {
            writes += enabled
            state.value = enabled
        }
    }
}
