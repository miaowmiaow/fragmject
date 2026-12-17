package com.example.fragmject.feature.user.ui.setting

import com.example.fragmject.core.domain.repository.FontScaleRepository
import com.example.fragmject.core.domain.repository.ThemeRepository
import com.example.fragmject.core.domain.repository.UserRepository
import com.example.fragmject.core.domain.result.SimpleResult
import com.example.fragmject.core.domain.system.SystemStorage
import com.example.fragmject.core.domain.text.FontScale
import com.example.fragmject.core.domain.usecase.AuthSessionCoordinator
import com.example.fragmject.core.domain.usecase.LogoutUseCase
import com.example.fragmject.core.testing.FakeAuthGateway
import com.example.fragmject.core.testing.FakeCookieStore
import com.example.fragmject.core.testing.FakeUserRepository
import com.example.fragmject.core.testing.MainDispatcherRule
import com.example.fragmject.core.ui.text.UiText
import com.example.fragmject.feature.user.impl.R
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingViewModelEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `state accessors and collectors populate screen state`() = runTest {
        val user = com.example.fragmject.core.model.User(id = 1, username = "alice")
        val users = FakeUserRepository()
        val themes = FakeThemeRepository(true)
        val fonts = FakeFontScaleRepository(16f)
        val storage = FakeStorage()

        val viewModel = createViewModel(users = users, themes = themes, fonts = fonts, storage = storage)
        users.seed(user)
        advanceUntilIdle()

        assertEquals(user, viewModel.uiState.value.user)
        assertTrue(viewModel.uiState.value.darkTheme)
        assertEquals(16f, viewModel.uiState.value.bodyFontSp, 0.001f)
        assertEquals("12B", viewModel.cacheSizeText.value)
        assertFalse(viewModel.isClearing.value)
        assertEquals(1, storage.refreshCalls)
        assertEquals(SettingUiState.Loading.user, null)
        assertFalse(SettingUiState.Loading.darkTheme)
        assertEquals(FontScale.DEFAULT_BODY_SP, SettingUiState.Loading.bodyFontSp, 0.001f)

        viewModel.updateDarkTheme(false)
        viewModel.refreshCacheSize()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.darkTheme)
        assertEquals(2, storage.refreshCalls)
    }

    @Test
    fun `clear cache without message emits resource failure event`() = runTest {
        val storage = FakeStorage(clearResult = SimpleResult(false, ""))
        val viewModel = createViewModel(storage = storage)

        viewModel.clearCache()
        advanceUntilIdle()

        val event = viewModel.events.first() as SettingEvent.CacheClearFailed
        assertEquals(R.string.user_cache_clear_failed, (event.message as UiText.Res).id)
    }

    @Test
    fun `logout cancellation is rethrown and leaves loading state untouched`() = runTest {
        val gateway = FakeAuthGateway().apply {
            logoutBehavior = { throw CancellationException("cancelled") }
        }
        val viewModel = createViewModel(gateway = gateway)

        viewModel.logout()
        advanceUntilIdle()

        assertEquals(1, gateway.logoutCalls)
        assertTrue(viewModel.uiState.value.isLoading)
    }

    private fun createViewModel(
        gateway: FakeAuthGateway = FakeAuthGateway(),
        users: FakeUserRepository = FakeUserRepository(),
        themes: FakeThemeRepository = FakeThemeRepository(),
        fonts: FakeFontScaleRepository = FakeFontScaleRepository(),
        storage: FakeStorage = FakeStorage(),
    ): SettingViewModel = SettingViewModel(
        userRepo = users,
        logoutUseCase = LogoutUseCase(gateway, AuthSessionCoordinator(FakeCookieStore(), FakeUserRepository())),
        themeRepo = themes,
        fontScaleRepo = fonts,
        systemStorage = storage,
    )

    private class FakeThemeRepository(initial: Boolean = false) : ThemeRepository {
        private val dark = MutableStateFlow(initial)
        override fun observeDarkTheme(): Flow<Boolean> = dark
        override suspend fun setDarkTheme(dark: Boolean) {
            this.dark.value = dark
        }
    }

    private class FakeFontScaleRepository(initial: Float = FontScale.DEFAULT_BODY_SP) : FontScaleRepository {
        private val sp = MutableStateFlow(initial)
        override fun observeBodyFontSp(): Flow<Float> = sp
        override suspend fun setBodyFontSp(sp: Float) {
            this.sp.value = sp
        }
    }

    private class FakeStorage(
        private val clearResult: SimpleResult = SimpleResult(true),
    ) : SystemStorage {
        override val cacheSizeText = MutableStateFlow("12B")
        override val isClearing = MutableStateFlow(false)
        var refreshCalls = 0

        override fun cacheDirectory(): File = File("build/tmp/setting-extra-test")
        override suspend fun refreshCacheSize() {
            refreshCalls++
        }
        override suspend fun clearCache(): SimpleResult = clearResult
    }
}
