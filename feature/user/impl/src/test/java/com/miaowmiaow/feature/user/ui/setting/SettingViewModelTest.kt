package com.miaowmiaow.feature.user.ui.setting

import com.miaowmiaow.core.domain.repository.FontScaleRepository
import com.miaowmiaow.core.domain.repository.ThemeRepository
import com.miaowmiaow.core.domain.result.SimpleResult
import com.miaowmiaow.core.domain.system.SystemStorage
import com.miaowmiaow.core.domain.text.FontScale
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.domain.usecase.LogoutUseCase
import com.miaowmiaow.core.testing.FakeAuthGateway
import com.miaowmiaow.core.testing.FakeCookieStore
import com.miaowmiaow.core.testing.FakeUserRepository
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.core.ui.text.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * [SettingViewModel] 测试：登出与清缓存的事件出口。
 *
 * 登出编排上移到 domain 后，ViewModel 需区分三种结果：
 * - `COMPLETE`（含「远端失败但本地已清理」）→ [SettingUiEffect.LogoutSucceeded]；
 * - `REMOTE_ONLY`（远端成功、本地清理失败）→ [SettingUiEffect.LogoutPartiallySucceeded]，不导航；
 * - 用例抛异常（远端与本地清理都失败）→ [SettingUiEffect.LogoutFailed]。
 * 三条都**必须退出 Loading 态**，否则设置页会永久转圈。
 */
class SettingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `logout success - emits LogoutSucceeded and leaves loading`() = runTest {
        val viewModel = createViewModel()

        viewModel.logout()

        assertEquals(SettingUiEffect.LogoutSucceeded, viewModel.effects.first())
        assertFalse(viewModel.isLoggingOut.value)
    }

    @Test
    fun `logout remote failure with local cleanup - still reports success`() = runTest {
        val gateway = FakeAuthGateway().apply { logoutFailure = IOException("offline") }
        val viewModel = createViewModel(gateway = gateway)

        viewModel.logout()

        assertEquals(SettingUiEffect.LogoutSucceeded, viewModel.effects.first())
        assertFalse(viewModel.isLoggingOut.value)
    }

    @Test
    fun `logout exception - emits LogoutFailed and restores state`() = runTest {
        val gateway = FakeAuthGateway().apply { logoutFailure = IOException("offline") }
        val cookies = FakeCookieStore().apply { clearFailure = IOException("local cleanup failed") }
        val viewModel = createViewModel(gateway = gateway, cookies = cookies)

        viewModel.logout()

        assertEquals(SettingUiEffect.LogoutFailed, viewModel.effects.first())
        assertFalse("异常后必须复位 isLoggingOut，否则按钮永久禁用", viewModel.isLoggingOut.value)
    }

    @Test
    fun `logout local cleanup failure - emits partial success and leaves loading`() = runTest {
        val cookies = FakeCookieStore().apply { clearFailure = IOException("local cleanup failed") }
        val viewModel = createViewModel(cookies = cookies)

        viewModel.logout()

        assertEquals(SettingUiEffect.LogoutPartiallySucceeded, viewModel.effects.first())
        assertFalse("部分成功也必须复位 isLoggingOut", viewModel.isLoggingOut.value)
    }

    @Test
    fun `logout non-IO exception - emits LogoutFailed and leaves loading`() = runTest {
        // 本地清理可能抛 SQLiteException / IllegalStateException；只 catch IOException
        // 会让页面永久停在 Loading，甚至把异常冒泡到 viewModelScope。
        val gateway = FakeAuthGateway().apply { logoutFailure = IllegalStateException("remote failed") }
        val cookies = FakeCookieStore().apply { clearFailure = IllegalStateException("local failed") }
        val viewModel = createViewModel(gateway = gateway, cookies = cookies)

        viewModel.logout()

        assertEquals(SettingUiEffect.LogoutFailed, viewModel.effects.first())
        assertFalse(viewModel.isLoggingOut.value)
    }

    @Test
    fun `clear cache failure - emits CacheClearFailed with storage message`() = runTest {
        val storage = FakeSystemStorage(clearResult = SimpleResult(success = false, message = "缓存目录不可写"))
        val viewModel = createViewModel(storage = storage)

        viewModel.clearCache()

        assertEquals(
            SettingUiEffect.CacheClearFailed(UiText.Raw("缓存目录不可写")),
            viewModel.effects.first(),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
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
    override suspend fun setDarkTheme(dark: Boolean): Boolean {
        darkTheme.value = dark
        return true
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

    override suspend fun setBodyFontSp(sp: Float): Boolean {
        this.sp.value = sp
        return true
    }
}
