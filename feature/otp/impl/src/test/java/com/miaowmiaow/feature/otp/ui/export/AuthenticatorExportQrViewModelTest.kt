package com.miaowmiaow.feature.otp.ui.export

import com.miaowmiaow.feature.otp.FakeOtpAccountRepository

import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 二维码展示页：入参决定选中账户，单张 / 批量两种编码路径不能混淆。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatorExportQrViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `init - selection is not applied yet`() = runTest {
        val viewModel = AuthenticatorExportQrViewModel(FakeOtpAccountRepository(listOf(account(1))))
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        assertFalse(viewModel.uiState.value.initialized)
        assertTrue(viewModel.uiState.value.items.isEmpty())

        job.cancel()
    }

    @Test
    fun `single account selection produces one otpauth qr`() = runTest {
        val viewModel = AuthenticatorExportQrViewModel(FakeOtpAccountRepository(listOf(account(1), account(2))))
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.setSelection(listOf(1), batch = false)

        val state = viewModel.uiState.value
        assertTrue(state.initialized)
        assertEquals(1, state.accountCount)
        assertEquals(1, state.items.size)
        assertTrue(state.items.single().content.startsWith("otpauth://"))

        job.cancel()
    }

    @Test
    fun `unknown ids are ignored`() = runTest {
        val viewModel = AuthenticatorExportQrViewModel(FakeOtpAccountRepository(listOf(account(1))))
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.setSelection(listOf(99), batch = false)

        assertEquals(0, viewModel.uiState.value.accountCount)
        assertTrue(viewModel.uiState.value.items.isEmpty())

        job.cancel()
    }

    @Test
    fun `batch selection produces migration qr with batch caption`() = runTest {
        val viewModel = AuthenticatorExportQrViewModel(
            FakeOtpAccountRepository(listOf(account(1), account(2), account(3))),
        )
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.setSelection(listOf(1, 2, 3), batch = true)

        val state = viewModel.uiState.value
        assertEquals(3, state.accountCount)
        assertTrue(state.items.isNotEmpty())
        assertTrue(state.items.first().caption.startsWith("批量导出"))
        assertTrue(state.items.first().content.startsWith("otpauth-migration://"))

        job.cancel()
    }

    @Test
    fun `selection switches identifiers and mode together without exposing previous batch`() = runTest {
        val viewModel = AuthenticatorExportQrViewModel(FakeOtpAccountRepository(listOf(account(1), account(2))))
        val states = mutableListOf<ExportQrUiState>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect { states += it } }
        val single = ExportQrSelection(listOf(1L), batch = false)
        val batch = ExportQrSelection(listOf(2L), batch = true)

        viewModel.setSelection(single.ids, single.batch)
        val previous = viewModel.uiState.value
        assertTrue(previous.forSelection(single).initialized)
        assertFalse(previous.forSelection(batch).initialized)
        assertTrue(previous.forSelection(batch).items.isEmpty())
        assertTrue(previous.forSelection(single.copy(batch = true)).items.isEmpty())

        viewModel.setSelection(batch.ids, batch.batch)
        val published = states.filter { it.initialized }
        assertEquals(listOf(single, batch), published.map { it.selection })
        assertTrue(published[0].items.single().content.startsWith("otpauth://"))
        assertTrue(published[1].items.single().content.startsWith("otpauth-migration://"))
        assertEquals(1, published[1].accountCount)
        job.cancel()
    }

    private fun account(id: Long) = OtpAccount(
        id = id,
        issuer = "ACME",
        accountName = "user$id",
        secret = "JBSWY3DPEHPK3PXP",
    )
}
