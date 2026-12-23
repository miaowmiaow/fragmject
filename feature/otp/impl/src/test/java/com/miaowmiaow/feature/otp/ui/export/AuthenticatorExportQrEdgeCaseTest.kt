package com.miaowmiaow.feature.otp.ui.export

import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import com.miaowmiaow.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AuthenticatorExportQrEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `batch export with many accounts produces multiple qr captions`() = runTest {
        val accounts = (1..12).map { index ->
            OtpAccount(
                id = index.toLong(),
                issuer = "Issuer$index",
                accountName = "user$index-" + "x".repeat(150),
                secret = "JBSWY3DPEHPK3PXP",
            )
        }
        val repository = object : OtpAccountRepository {
            private val state = MutableStateFlow(accounts)
            override fun observeAll(): Flow<List<OtpAccount>> = state
            override suspend fun getById(id: Long): OtpAccount? = state.value.firstOrNull { it.id == id }
            override suspend fun add(account: OtpAccount): Long = 0L
            override suspend fun addAll(accounts: List<OtpAccount>): List<Long> = emptyList()
            override suspend fun update(account: OtpAccount) = Unit
            override suspend fun delete(id: Long) = Unit
            override suspend fun swapSortOrder(
                firstId: Long,
                firstOrder: Int,
                secondId: Long,
                secondOrder: Int,
            ) = Unit
            override suspend fun advanceHotpCounter(id: Long, expected: Long): Boolean = false
        }
        val viewModel = AuthenticatorExportQrViewModel(repository)
        viewModel.setSelection(accounts.map { it.id }, batch = true)
        val job = launch(mainDispatcherRule.testDispatcher) { viewModel.uiState.collect { } }
        mainDispatcherRule.testDispatcher.scheduler.runCurrent()

        val state = viewModel.uiState.value
        assertTrue("expected multiple qr batches, got ${state.items.size}", state.items.size > 1)
        assertTrue(state.items.first().caption.contains("1/"))
        assertTrue(state.items.first().name.contains("张码"))

        job.cancel()
    }
}
