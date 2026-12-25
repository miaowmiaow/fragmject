package com.miaowmiaow.feature.otp.ui.list

import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.feature.otp.model.OtpCodeItem
import com.miaowmiaow.feature.otp.utils.Clock
import kotlinx.coroutines.CancellationException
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
        assertEquals(1, repo.swaps.size)
        assertEquals(Swap(1, 1, 2, 0), repo.swaps[0])

        viewModel.moveUp(2)
        scheduler.runCurrent()
        assertEquals(2, repo.swaps.size)

        viewModel.moveUp(1)
        viewModel.moveDown(2)
        scheduler.runCurrent()
        assertEquals(2, repo.swaps.size)

        viewModel.moveUp(999)
        viewModel.moveDown(999)
        scheduler.runCurrent()
        assertEquals(2, repo.swaps.size)

        viewModel.delete(2)
        scheduler.runCurrent()
        assertEquals(listOf(2L), repo.deleted)

        job.cancel()
    }

    @Test
    fun `failed writes emit once without changing accounts and can be retried`() = runTest {
        val repo = MutableOtpRepository(mutableListOf(TOTP, HOTP)).apply {
            deleteError = IllegalStateException("test write failure")
            reorderError = IllegalStateException("test transaction failure")
        }
        val viewModel = createViewModel(repo)
        val effects = mutableListOf<AuthenticatorEffect>()
        val stateJob = launch { viewModel.uiState.collect { } }
        val effectJob = launch { viewModel.effects.collect { effects += it } }
        testScheduler.runCurrent()

        viewModel.delete(2)
        viewModel.moveDown(1)
        testScheduler.runCurrent()
        val expectedEffects = listOf(AuthenticatorEffect.DeleteFailed, AuthenticatorEffect.ReorderFailed)
        assertEquals(expectedEffects, effects)
        assertEquals(listOf(TOTP, HOTP), viewModel.uiState.value.items.map { it.account })
        assertTrue(repo.deleted.isEmpty())
        assertTrue(repo.swaps.isEmpty())

        repo.deleteError = null
        repo.reorderError = null
        viewModel.delete(2)
        viewModel.moveDown(1)
        testScheduler.runCurrent()
        assertEquals(expectedEffects, effects)
        assertEquals(listOf(2L), repo.deleted)
        assertEquals(1, repo.swaps.size)
        stateJob.cancel()
        effectJob.cancel()
    }

    @Test
    fun `cancelled writes do not emit failures`() = runTest {
        val repo = MutableOtpRepository(mutableListOf(TOTP, HOTP)).apply {
            deleteError = CancellationException("cancel delete")
            reorderError = CancellationException("cancel reorder")
        }
        val viewModel = createViewModel(repo)
        val effects = mutableListOf<AuthenticatorEffect>()
        val stateJob = launch { viewModel.uiState.collect { } }
        val effectJob = launch { viewModel.effects.collect { effects += it } }
        testScheduler.runCurrent()

        viewModel.delete(2)
        viewModel.moveDown(1)
        testScheduler.runCurrent()
        assertTrue(effects.isEmpty())
        assertEquals(listOf(TOTP, HOTP), viewModel.uiState.value.items.map { it.account })
        stateJob.cancel()
        effectJob.cancel()
    }

    @Test
    fun `HOTP write failure leaves the counter unchanged and permits retry`() = runTest {
        val repo = MutableOtpRepository(mutableListOf(TOTP, HOTP, INVALID.copy(type = OtpType.HOTP)))
        val viewModel = createViewModel(repo)
        val effects = mutableListOf<AuthenticatorEffect>()
        backgroundScope.launch { viewModel.uiState.collect { } }
        backgroundScope.launch { viewModel.effects.collect { effects += it } }
        testScheduler.runCurrent()

        viewModel.onNextHotpCode(999)
        viewModel.onNextHotpCode(TOTP.id)
        viewModel.onNextHotpCode(INVALID.id)
        assertTrue(repo.hotpWrites.isEmpty())

        repo.hotpError = IllegalStateException("test write failure")
        viewModel.onNextHotpCode(HOTP.id)
        testScheduler.runCurrent()
        assertEquals(listOf(AuthenticatorEffect.HotpAdvanceFailed), effects)
        assertEquals(HOTP.counter, viewModel.uiState.value.items.single { it.account.id == HOTP.id }.account.counter)

        repo.hotpError = null
        viewModel.onNextHotpCode(HOTP.id)
        testScheduler.runCurrent()
        val retriedWrite = HOTP.id to HOTP.counter
        assertEquals(listOf(retriedWrite, retriedWrite), repo.hotpWrites)
        assertEquals(HOTP.counter + 1, viewModel.uiState.value.items.single { it.account.id == HOTP.id }.account.counter)
        assertEquals(listOf(AuthenticatorEffect.HotpAdvanceFailed), effects)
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

private data class Swap(val firstId: Long, val firstOrder: Int, val secondId: Long, val secondOrder: Int)

private class MutableOtpRepository(
    initial: MutableList<OtpAccount>,
    var failing: Boolean = false,
) : OtpAccountRepository {
    val accounts = MutableStateFlow(initial.toList())
    val updated = mutableListOf<OtpAccount>()
    val deleted = mutableListOf<Long>()
    val swaps = mutableListOf<Swap>()
    val hotpWrites = mutableListOf<Pair<Long, Long>>()
    var deleteError: Exception? = null
    var reorderError: Exception? = null
    var hotpError: Exception? = null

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
        deleteError?.let { throw it }
        deleted += id
    }

    override suspend fun swapSortOrder(
        firstId: Long,
        firstOrder: Int,
        secondId: Long,
        secondOrder: Int,
    ) {
        reorderError?.let { throw it }
        swaps += Swap(firstId, firstOrder, secondId, secondOrder)
    }

    override suspend fun advanceHotpCounter(id: Long, expected: Long): Boolean {
        hotpWrites += id to expected
        hotpError?.let { throw it }
        val current = accounts.value
        val target = current.firstOrNull { it.id == id } ?: return false
        if (target.counter != expected) return false
        accounts.value = current.map { if (it.id == id) it.copy(counter = it.counter + 1) else it }
        return true
    }
}
