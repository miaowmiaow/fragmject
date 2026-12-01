package com.example.fragmject.feature.user.ui.setting

import com.example.fragmject.core.domain.repository.FontScaleRepository
import com.example.fragmject.core.domain.repository.ThemeRepository
import com.example.fragmject.core.domain.result.SimpleResult
import com.example.fragmject.core.domain.system.SystemStorage
import com.example.fragmject.core.domain.usecase.AuthSessionCoordinator
import com.example.fragmject.core.domain.text.FontScale
import com.example.fragmject.core.domain.usecase.LogoutUseCase
import com.example.fragmject.core.testing.FakeAuthGateway
import com.example.fragmject.core.testing.FakeCookieStore
import com.example.fragmject.core.testing.FakeUserRepository
import com.example.fragmject.core.testing.MainDispatcherRule
import com.example.fragmject.core.ui.text.UiText
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [SettingViewModel] 测试：登出与清缓存的事件出口。
 *
 * 登出编排上移到 domain 后，ViewModel 需区分三种结果：
 * - `COMPLETE`（含「远端失败但本地已清理」）→ [SettingEvent.LogoutSucceeded]；
 * - `REMOTE_ONLY`（远端成功、本地清理失败）→ [SettingEvent.LogoutPartiallySucceeded]，不导航；
 * - 用例抛异常（远端与本地清理都失败）→ [SettingEvent.LogoutFailed]。
 * 三条都**必须退出 Loading 态**，否则设置页会永久转圈。
 */
class SettingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `logout success - emits LogoutSucceeded and leaves loading`() = runTest {
        val viewModel = createViewModel()

        viewModel.logout()

        assertEquals(SettingEvent.LogoutSucceeded, viewModel.events.first())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `logout remote failure with local cleanup - still reports success`() = runTest {
        val gateway = FakeAuthGateway().apply { logoutFailure = IOException("offline") }
        val viewModel = createViewModel(gateway = gateway)

        viewModel.logout()

        assertEquals(SettingEvent.LogoutSucceeded, viewModel.events.first())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `logout exception - emits LogoutFailed and restores state`() = runTest {
        val gateway = FakeAuthGateway().apply { logoutFailure = IOException("offline") }
        val cookies = FakeCookieStore().apply { clearFailure = IOException("local cleanup failed") }
        val viewModel = createViewModel(gateway = gateway, cookies = cookies)

        viewModel.logout()

        assertEquals(SettingEvent.LogoutFailed, viewModel.events.first())
        assertFalse("异常后必须退出 Loading，否则设置页永久转圈", viewModel.uiState.value.isLoading)
    }

    @Test
    fun `logout local cleanup failure - emits partial success and leaves loading`() = runTest {
        val cookies = FakeCookieStore().apply { clearFailure = IOException("local cleanup failed") }
        val viewModel = createViewModel(cookies = cookies)

        viewModel.logout()

        assertEquals(SettingEvent.LogoutPartiallySucceeded, viewModel.events.first())
        assertFalse("部分成功也必须退出 Loading", viewModel.uiState.value.isLoading)
    }

    @Test
    fun `logout non-IO exception - emits LogoutFailed and leaves loading`() = runTest {
        // 本地清理可能抛 SQLiteException / IllegalStateException；只 catch IOException
        // 会让页面永久停在 Loading，甚至把异常冒泡到 viewModelScope。
        val gateway = FakeAuthGateway().apply { logoutFailure = IllegalStateException("remote failed") }
        val cookies = FakeCookieStore().apply { clearFailure = IllegalStateException("local failed") }
        val viewModel = createViewModel(gateway = gateway, cookies = cookies)

        viewModel.logout()

        assertEquals(SettingEvent.LogoutFailed, viewModel.events.first())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `clear cache failure - emits CacheClearFailed with storage message`() = runTest {
        val storage = FakeSystemStorage(clearResult = SimpleResult(success = false, message = "缓存目录不可写"))
        val viewModel = createViewModel(storage = storage)

        viewModel.clearCache()

        assertEquals(
            SettingEvent.CacheClearFailed(UiText.Raw("缓存目录不可写")),
            viewModel.events.first(),
        )
    }

    @Test
    fun `body font size follows repository and forwards writes`() = runTest {
        val repo = FakeFontScaleRepository(initial = 16f)
        val viewModel = createViewModel(fontScale = repo)
        advanceUntilIdle()

        assertEquals("初始值应来自仓库", 16f, viewModel.uiState.value.bodyFontSp, 0.001f)

        viewModel.updateBodyFontSp(18f)
        advanceUntilIdle()

        assertEquals("写入后应回流到 UI 状态", 18f, viewModel.uiState.value.bodyFontSp, 0.001f)
    }

    private fun createViewModel(
        gateway: FakeAuthGateway = FakeAuthGateway(),
        cookies: FakeCookieStore = FakeCookieStore(),
        storage: SystemStorage = FakeSystemStorage(),
        fontScale: FontScaleRepository = FakeFontScaleRepository(),
    ): SettingViewModel = SettingViewModel(
        userRepo = FakeUserRepository(),
        logoutUseCase = LogoutUseCase(gateway, AuthSessionCoordinator(cookies, FakeUserRepository())),
        themeRepo = FakeThemeRepository(),
        fontScaleRepo = fontScale,
        systemStorage = storage,
    )
}

private class FakeThemeRepository : ThemeRepository {
    private val darkTheme = MutableStateFlow(false)
    override fun observeDarkTheme(): Flow<Boolean> = darkTheme
    override suspend fun setDarkTheme(dark: Boolean) {
        darkTheme.value = dark
    }
}

private class FakeSystemStorage(
    private val clearResult: SimpleResult = SimpleResult(success = true),
) : SystemStorage {

    override val cacheSizeText = MutableStateFlow("0B")
    override val isClearing = MutableStateFlow(false)

    override fun cacheDirectory(): File = File("build/tmp/setting-test-cache")

    override suspend fun refreshCacheSize() = Unit

    override suspend fun clearCache(): SimpleResult = clearResult
}

/** 字号仓库替身：设置页只负责透传读写，不需要真实 KV。 */
private class FakeFontScaleRepository(
    initial: Float = FontScale.DEFAULT_BODY_SP,
) : FontScaleRepository {
    private val sp = MutableStateFlow(initial)

    override fun observeBodyFontSp(): Flow<Float> = sp

    override suspend fun setBodyFontSp(sp: Float) {
        this.sp.value = sp
    }
}
