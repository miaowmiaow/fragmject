package com.example.fragmject.feature.authenticator.ui.list

import com.example.fragmject.core.domain.otp.OtpAccount
import com.example.fragmject.core.domain.otp.OtpType
import com.example.fragmject.core.domain.repository.OtpAccountRepository
import com.example.fragmject.core.testing.MainDispatcherRule
import com.example.fragmject.feature.authenticator.model.OtpCodeItem
import com.example.fragmject.feature.authenticator.utils.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatorViewModelEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `ui state accessors handle every state`() {
        assertEquals(emptyList<OtpCodeItem>(), AuthenticatorUiState.Loading.items)
        assertTrue(AuthenticatorUiState.Loading.isLoading)
        assertFalse(AuthenticatorUiState.Success().isLoading)
        assertEquals(0L, AuthenticatorUiState.Failure.timeDriftMillis)
        assertEquals(123L, AuthenticatorUiState.Success(timeDriftMillis = 123L).timeDriftMillis)
        assertEquals(emptyList<OtpCodeItem>(), AuthenticatorUiState.Failure.items)
    }

    @Test
    fun `retry resubscribes after repository failure`() = runTest {
        val repo = MutableOtpRepository(mutableListOf(TOTP), failing = true)
        val viewModel = createViewModel(repo)
        val scheduler = mainDispatcherRule.testDispatcher.scheduler
        val job = launch(mainDispatcherRule.testDispatcher) { viewModel.uiState.collect { } }
        scheduler.runCurrent()
        assertEquals(AuthenticatorUiState.Failure, viewModel.uiState.value)

        repo.failing = false
        viewModel.retry()
        scheduler.runCurrent()

        assertTrue(viewModel.uiState.value is AuthenticatorUiState.Success)
        job.cancel()
    }

    @Test
    fun `ui state generates totp hotp invalid codes and trims cache`() = runTest {
        val repo = MutableOtpRepository(mutableListOf(TOTP, HOTP, INVALID))
        val viewModel = createViewModel(repo)
        val scheduler = mainDispatcherRule.testDispatcher.scheduler
        val stateJob = launch(mainDispatcherRule.testDispatcher) { viewModel.uiState.collect { } }
        val nowJob = launch(mainDispatcherRule.testDispatcher) { viewModel.displayNowMillis.collect { } }
        scheduler.runCurrent()

        val state = viewModel.uiState.value as AuthenticatorUiState.Success
        assertEquals(3, state.items.size)
        val totp = state.items.first { it.account.id == 1L }
        assertEquals(6, totp.code.length)
        assertEquals("${totp.code.take(3)} ${totp.code.takeLast(3)}", totp.displayCode)
        assertTrue(totp.isTimeBased)
        val hotp = state.items.first { it.account.id == 2L }
        assertFalse(hotp.isTimeBased)
        assertEquals(6, hotp.code.length)
        assertEquals("------", state.items.first { it.account.id == 3L }.code)

        scheduler.advanceTimeBy(600)
        scheduler.runCurrent()
        val afterTick = viewModel.uiState.value as AuthenticatorUiState.Success
        assertEquals(totp.code, afterTick.items.first { it.account.id == 1L }.code)

        repo.accounts.value = listOf(HOTP)
        scheduler.runCurrent()
        val shrunk = viewModel.uiState.value as AuthenticatorUiState.Success
        assertEquals(1, shrunk.items.size)

        stateJob.cancel()
        nowJob.cancel()
    }

    @Test
    fun `delete and move update repository with boundary guards`() = runTest {
        val first = OtpAccount(id = 1, accountName = "a", secret = SECRET, sortOrder = 0)
        val second = OtpAccount(id = 2, accountName = "b", secret = SECRET, sortOrder = 1)
        val repo = MutableOtpRepository(mutableListOf(first, second))
        val viewModel = createViewModel(repo)
        val scheduler = mainDispatcherRule.testDispatcher.scheduler
        val job = launch(mainDispatcherRule.testDispatcher) { viewModel.uiState.collect { } }
        scheduler.runCurrent()

        viewModel.moveDown(1)
        scheduler.runCurrent()
        assertEquals(2, repo.updated.size)
        assertEquals(1, repo.updated[0].sortOrder)
        assertEquals(0, repo.updated[1].sortOrder)

        viewModel.moveUp(2)
        scheduler.runCurrent()
        assertEquals(4, repo.updated.size)

        viewModel.moveUp(1)
        viewModel.moveDown(2)
        scheduler.runCurrent()
        assertEquals(4, repo.updated.size)

        viewModel.moveUp(999)
        viewModel.moveDown(999)
        scheduler.runCurrent()
        assertEquals(4, repo.updated.size)

        viewModel.delete(2)
        scheduler.runCurrent()
        assertEquals(listOf(2L), repo.deleted)

        job.cancel()
    }

    private fun createViewModel(
        repository: OtpAccountRepository = MutableOtpRepository(mutableListOf(TOTP)),
    ): AuthenticatorViewModel = AuthenticatorViewModel(
        repository = repository,
        clock = EdgeClock(NOW),
        timeOffsetProvider = { null },
    )

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val SECRET = "JBSWY3DPEHPK3PXP"

        val TOTP = OtpAccount(id = 1, accountName = "totp", secret = SECRET)
        val HOTP = OtpAccount(id = 2, accountName = "hotp", secret = SECRET, type = OtpType.HOTP, counter = 1)
        val INVALID = OtpAccount(id = 3, accountName = "bad", secret = "!")
    }
}

private class EdgeClock(private val now: Long) : Clock {
    override fun nowMillis(): Long = now
}

private class MutableOtpRepository(
    initial: MutableList<OtpAccount>,
    var failing: Boolean = false,
) : OtpAccountRepository {
    val accounts = MutableStateFlow(initial.toList())
    val updated = mutableListOf<OtpAccount>()
    val deleted = mutableListOf<Long>()

    override fun observeAll(): Flow<List<OtpAccount>> = flow {
        if (failing) throw IllegalStateException("db read failed")
        emitAll(accounts)
    }

    override suspend fun getById(id: Long): OtpAccount? = accounts.value.firstOrNull { it.id == id }
    override suspend fun add(account: OtpAccount): Long = 0L
    override suspend fun addAll(accounts: List<OtpAccount>): List<Long> = accounts.map { 0L }
    override suspend fun update(account: OtpAccount) {
        updated += account
    }
    override suspend fun delete(id: Long) {
        deleted += id
    }
}
