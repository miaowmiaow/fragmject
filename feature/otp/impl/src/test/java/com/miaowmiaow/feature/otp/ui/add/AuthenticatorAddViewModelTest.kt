package com.miaowmiaow.feature.otp.ui.add

import com.miaowmiaow.feature.otp.FakeOtpAccountRepository

import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpAlgorithm
import com.miaowmiaow.core.domain.otp.OtpAuthUri
import com.miaowmiaow.core.domain.otp.OtpMigrationUri
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.testing.MainDispatcherRule
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.otp.impl.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 新增账户页：校验先于落库、密钥归一化、扫码填表与批量导入的边界。
 */
class AuthenticatorAddViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `blank name and secret are rejected without hitting the repository`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)

        viewModel.save()

        assertEquals(
            UiText.Res(R.string.authenticator_name_required),
            viewModel.uiState.value.nameError,
        )
        assertEquals(
            UiText.Res(R.string.authenticator_secret_required),
            viewModel.uiState.value.secretError,
        )
        assertEquals(0, repo.added.size)
    }

    @Test
    fun `non base32 secret is rejected`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        viewModel.updateAccountName("alice")
        viewModel.updateSecret("ABC1")

        viewModel.save()

        assertNotNull(viewModel.uiState.value.secretError)
        assertEquals(0, repo.added.size)
    }

    @Test
    fun `valid secret is normalized before persistence`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        viewModel.updateIssuer("  ACME  ")
        viewModel.updateAccountName("  alice  ")
        viewModel.updateSecret("jbsw y3dp-ehpk 3pxp====")
        viewModel.updatePeriod("45")
        viewModel.updateAlgorithm(OtpAlgorithm.SHA256)

        val effects = viewModel.effects
        viewModel.save()

        val saved = repo.added.single()
        assertEquals("JBSWY3DPEHPK3PXP", saved.secret)
        assertEquals("alice", saved.accountName)
        assertEquals("ACME", saved.issuer)
        assertEquals(45, saved.period)
        assertEquals(OtpAlgorithm.SHA256, saved.algorithm)
        assertEquals(AuthenticatorAddUiEffect.Saved, effects.first())
    }

    @Test
    fun `blank or zero period falls back to thirty seconds`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        viewModel.updateAccountName("alice")
        viewModel.updateSecret("JBSWY3DPEHPK3PXP")

        viewModel.updatePeriod("abc")
        viewModel.save()
        assertEquals(30, repo.added.single().period)

        viewModel.updatePeriod("0")
        viewModel.save()
        assertEquals(30, repo.added.last().period)
    }

    @Test
    fun `period input keeps only four digits`() = runTest {
        val viewModel = AuthenticatorAddViewModel(FakeOtpAccountRepository())

        viewModel.updatePeriod("12ab3456")

        assertEquals("1234", viewModel.uiState.value.periodText)
    }

    @Test
    fun `overflowing HOTP counter blocks save until corrected`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        val raw = OtpAuthUri.generate(
            OtpAuthUri(type = OtpType.HOTP, secret = "JBSWY3DPEHPK3PXP", accountName = "test", counter = 7),
        )
        assertEquals(ScanOutcome.Filled, viewModel.applyScan(raw))
        assertEquals("7", viewModel.uiState.value.counterText)

        viewModel.updateCounter("9223372036854775808")
        viewModel.save()
        assertEquals(UiText.Res(R.string.authenticator_counter_invalid), viewModel.uiState.value.counterError)
        assertTrue(repo.added.isEmpty())

        viewModel.updateCounter("4a2")
        assertEquals("42", viewModel.uiState.value.counterText)
        assertNull(viewModel.uiState.value.counterError)
        viewModel.updateDigits(8)
        viewModel.save()

        val saved = repo.added.single()
        assertEquals(OtpType.HOTP, saved.type)
        assertEquals(42L, saved.counter)
        assertEquals(8, saved.digits)
        assertEquals(AuthenticatorAddUiEffect.Saved, viewModel.effects.first())
    }

    @Test
    fun `duplicate save is ignored while the first write is in flight`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeOtpAccountRepository(addGate = gate)
        val viewModel = AuthenticatorAddViewModel(repo)
        viewModel.updateAccountName("alice")
        viewModel.updateSecret("JBSWY3DPEHPK3PXP")

        viewModel.save()
        assertTrue(viewModel.uiState.value.saving)
        viewModel.save()
        assertEquals(1, repo.added.size)

        gate.complete(Unit)
        assertEquals(false, viewModel.uiState.value.saving)
    }

    @Test
    fun `scanning an otpauth uri fills the form without saving`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        val raw = OtpAuthUri.generate(
            OtpAuthUri(
                type = OtpType.TOTP,
                secret = "JBSWY3DPEHPK3PXP",
                accountName = "alice@example.com",
                issuer = "ACME",
                digits = 8,
                period = 60,
            ),
        )

        val outcome = viewModel.applyScan(raw)

        assertEquals(ScanOutcome.Filled, outcome)
        assertEquals("alice@example.com", viewModel.uiState.value.accountName)
        assertEquals("ACME", viewModel.uiState.value.issuer)
        assertEquals("60", viewModel.uiState.value.periodText)
        assertEquals(8, viewModel.uiState.value.digits)
        assertTrue("扫码只填表，不应落库", repo.added.isEmpty())
    }

    @Test
    fun `single account migration uri still requires confirmation`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        val raw = OtpMigrationUri.generate(listOf(account("a@example.com"))).first()

        val outcome = viewModel.applyScan(raw)

        assertEquals(ScanOutcome.Filled, outcome)
        assertEquals("a@example.com", viewModel.uiState.value.accountName)
        assertTrue(repo.added.isEmpty())
    }

    @Test
    fun `multi account migration uri is imported in one go`() = runTest {
        val repo = FakeOtpAccountRepository()
        val viewModel = AuthenticatorAddViewModel(repo)
        val raw = OtpMigrationUri.generate(
            listOf(account("a@example.com"), account("b@example.com")),
        ).first()

        val outcome = viewModel.applyScan(raw)

        assertTrue(outcome is ScanOutcome.Imported)
        assertEquals(2, repo.added.size)
        assertEquals(AuthenticatorAddUiEffect.Imported(2), viewModel.effects.first())
    }

    @Test
    fun `save failure resets saving and reports the failure`() = runTest {
        val repo = FakeOtpAccountRepository(failOnAdd = true)
        val viewModel = AuthenticatorAddViewModel(repo)
        viewModel.updateAccountName("alice")
        viewModel.updateSecret("JBSWY3DPEHPK3PXP")

        viewModel.save()

        // saving 必须复位：否则提交按钮永久禁用（enabled = !saving）
        assertEquals(false, viewModel.uiState.value.saving)
        assertTrue(viewModel.effects.first() is AuthenticatorAddUiEffect.Failed)
        assertTrue(repo.added.isEmpty())
    }

    @Test
    fun `failed batch import writes nothing and reports the failure`() = runTest {
        val repo = FakeOtpAccountRepository(failOnAddAll = true)
        val viewModel = AuthenticatorAddViewModel(repo)
        val raw = OtpMigrationUri.generate(
            listOf(account("a@example.com"), account("b@example.com")),
        ).first()

        assertTrue(viewModel.applyScan(raw) is ScanOutcome.Imported)

        assertTrue("批量导入失败不应留下半份结果", repo.added.isEmpty())
        assertTrue(viewModel.effects.first() is AuthenticatorAddUiEffect.Failed)
    }

    @Test
    fun `unrecognized content is reported instead of filling the form`() = runTest {
        val viewModel = AuthenticatorAddViewModel(FakeOtpAccountRepository())

        assertEquals(ScanOutcome.Unrecognized, viewModel.applyScan("https://example.com/qr"))
        assertEquals("", viewModel.uiState.value.accountName)
        assertNull(viewModel.uiState.value.nameError)
    }

    private fun account(name: String) = OtpAccount(
        id = 0,
        issuer = "ACME",
        accountName = name,
        secret = "JBSWY3DPEHPK3PXP",
    )
}
