package com.miaowmiaow.feature.otp.ui.add

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.otp.Base32
import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpAlgorithm
import com.miaowmiaow.core.domain.otp.OtpAuthUri
import com.miaowmiaow.core.domain.otp.OtpMigrationUri
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import com.miaowmiaow.core.ui.text.UiText
import com.miaowmiaow.feature.otp.impl.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 新增账户表单状态。字段即 UI 输入，错误为 null 表示通过校验。 */
data class AuthenticatorAddUiState(
    val issuer: String = "",
    val accountName: String = "",
    val secret: String = "",
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    /** 周期输入框的原始文本，保存时才解析为 [period]；允许中间态为空。 */
    val periodText: String = "30",
    val type: OtpType = OtpType.TOTP,
    /** HOTP counter 输入框的原始文本；与周期输入互不复用。 */
    val counterText: String = "0",
    val nameError: UiText? = null,
    val secretError: UiText? = null,
    val counterError: UiText? = null,
    val saving: Boolean = false,
)

sealed interface AuthenticatorAddUiEffect {
    /** 保存成功，UI 应返回列表页。 */
    data object Saved : AuthenticatorAddUiEffect

    /** 批量导入成功，UI 提示后返回列表页。 */
    data class Imported(val count: Int) : AuthenticatorAddUiEffect

    /**
     * 落盘失败（如磁盘满、数据库异常）。
     *
     * 不并入 [Saved]/[Imported] 的返回码：失败时页面必须**停留**并允许重试，
     * 与成功路径的「提示后返回」是不同的导航行为。
     */
    data class Failed(val message: UiText) : AuthenticatorAddUiEffect
}

/**
 * 扫码结果：交给 UI 决定「显示成功 / 显示失败 / 切到表单」。
 *
 * 拆成三种而不是一个 Boolean：批量导入与单账户填表后续动作完全不同
 * （前者直接落库返回，后者要切到表单让用户确认），用一个布尔值表达不了。
 */
sealed interface ScanOutcome {
    /** 已填入表单，等用户确认后保存。 */
    data object Filled : ScanOutcome

    /** 已直接批量导入。 */
    data class Imported(val count: Int) : ScanOutcome

    /**
     * 迁移码中存在无法识别的账户（未知枚举、缺密钥/账户名等）：
     * 整批拒绝，一条都不导入，由 UI 提示数量。
     */
    data class Rejected(val count: Int) : ScanOutcome

    /** 内容不是可识别的账户二维码。 */
    data object Unrecognized : ScanOutcome
}

/**
 * 新增账户页：扫码导入与手输密钥共用同一份表单状态。
 *
 * 扫码只负责**填表**，不直接落库——让用户确认后再保存，避免扫到别人的
 * 二维码就静默写入一个账户。
 */
@HiltViewModel
class AuthenticatorAddViewModel @Inject constructor(
    private val repository: OtpAccountRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthenticatorAddUiState())
    val uiState: StateFlow<AuthenticatorAddUiState> = _uiState.asStateFlow()

    private val _effects = Channel<AuthenticatorAddUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun updateIssuer(value: String) = _uiState.update { it.copy(issuer = value) }

    fun updateAccountName(value: String) =
        _uiState.update { it.copy(accountName = value, nameError = null) }

    fun updateSecret(value: String) = _uiState.update { it.copy(secret = value, secretError = null) }

    fun updateAlgorithm(value: OtpAlgorithm) = _uiState.update { it.copy(algorithm = value) }

    fun updateDigits(value: Int) = _uiState.update { it.copy(digits = value) }

    /** 周期输入保持原始文本，只过滤非数字（限 4 位），避免删字时被强制回填 30。 */
    fun updatePeriod(value: String) {
        _uiState.update { it.copy(periodText = value.filter { c -> c.isDigit() }.take(4)) }
    }

    /** HOTP counter 输入保持原始文本，只过滤非数字，避免删字时被强制回填 0。 */
    fun updateCounter(value: String) {
        _uiState.update {
            it.copy(
                counterText = value.filter { c -> c.isDigit() }.take(20),
                counterError = null,
            )
        }
    }

    /**
     * 用扫码结果填充表单或直接批量导入。
     *
     * - `otpauth://`（单账户）：只填表，用户确认后再保存；
     * - `otpauth-migration://`（Google Authenticator 批量导出）：
     *   单账户仍走填表确认；多账户按用户明确的「导出/导入」意图直接全部落库。
     *
     * @return 见 [ScanOutcome]。
     */
    fun applyScan(raw: String): ScanOutcome {
        if (raw.startsWith("otpauth-migration://", ignoreCase = true)) {
            val parsed = OtpMigrationUri.parse(raw) ?: return ScanOutcome.Unrecognized
            // 只要出现无法识别的账户就整批拒绝，与「单事务、不导入一半」的原则一致
            if (parsed.rejectedCount > 0) return ScanOutcome.Rejected(parsed.rejectedCount)
            val accounts = parsed.accounts
            if (accounts.isEmpty()) return ScanOutcome.Unrecognized
            if (accounts.size == 1) {
                fillForm(accounts.first())
                return ScanOutcome.Filled
            }
            viewModelScope.launch {
                try {
                    // 单事务批量写入：失败则一条都不落库，避免「导入了一半」
                    repository.addAll(accounts)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "applyScan import failed, count=${accounts.size}", e)
                    _effects.send(
                        AuthenticatorAddUiEffect.Failed(UiText.Res(R.string.authenticator_import_failed)),
                    )
                    return@launch
                }
                _effects.send(AuthenticatorAddUiEffect.Imported(accounts.size))
            }
            return ScanOutcome.Imported(accounts.size)
        }
        val uri = OtpAuthUri.parse(raw) ?: return ScanOutcome.Unrecognized
        fillForm(
            OtpAccount(
                issuer = uri.issuer.orEmpty(),
                accountName = uri.accountName,
                secret = uri.secret,
                algorithm = uri.algorithm,
                digits = uri.digits,
                period = uri.period,
                type = uri.type,
                counter = uri.counter,
            ),
        )
        return ScanOutcome.Filled
    }

    private fun fillForm(account: OtpAccount) {
        _uiState.update {
            it.copy(
                issuer = account.issuer,
                accountName = account.accountName,
                secret = account.secret,
                algorithm = account.algorithm,
                digits = account.digits,
                periodText = if (account.type == OtpType.TOTP) account.period.toString() else "30",
                type = account.type,
                counterText = if (account.type == OtpType.HOTP) account.counter.toString() else "0",
                nameError = null,
                secretError = null,
                counterError = null,
            )
        }
    }

    /** 校验并保存；失败时把错误写回状态，成功时发出 [AuthenticatorAddUiEffect.Saved]。 */
    fun save() {
        val state = _uiState.value
        if (state.saving) return

        val accountName = state.accountName.trim()
        val secret = normalizeSecret(state.secret)
        val period = state.periodText.toIntOrNull()?.takeIf { it > 0 } ?: 30
        val nameError = validateName(accountName)
        val secretError = validateSecret(secret)
        val (counter, counterError) = parseCounter(state)
        if (nameError != null || secretError != null || counterError != null) {
            _uiState.update {
                it.copy(nameError = nameError, secretError = secretError, counterError = counterError)
            }
            return
        }

        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            persistAccount(state, accountName, secret, period, counter ?: 0L)
        }
    }

    private fun validateName(accountName: String): UiText? =
        if (accountName.isBlank()) UiText.Res(R.string.authenticator_name_required) else null

    private fun validateSecret(secret: String): UiText? = when {
        secret.isEmpty() -> UiText.Res(R.string.authenticator_secret_required)
        !Base32.isValid(secret) -> UiText.Res(R.string.authenticator_secret_invalid)
        else -> null
    }

    private fun parseCounter(state: AuthenticatorAddUiState): Pair<Long?, UiText?> {
        if (state.type != OtpType.HOTP) return 0L to null
        val counter = state.counterText.toLongOrNull()
        return if (counter == null || counter < 0) {
            null to UiText.Res(R.string.authenticator_counter_invalid)
        } else {
            counter to null
        }
    }

    private suspend fun persistAccount(
        state: AuthenticatorAddUiState,
        accountName: String,
        secret: String,
        period: Int,
        counter: Long,
    ) {
        try {
            repository.add(
                OtpAccount(
                    issuer = state.issuer.trim(),
                    accountName = accountName,
                    secret = secret,
                    algorithm = state.algorithm,
                    digits = state.digits,
                    period = period,
                    type = state.type,
                    counter = counter,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 落盘失败必须复位 saving 并明确告知：否则按钮永久禁用、数据看起来已保存
            Log.e(TAG, "save failed", e)
            _uiState.update { it.copy(saving = false) }
            _effects.send(
                AuthenticatorAddUiEffect.Failed(UiText.Res(R.string.authenticator_save_failed)),
            )
            return
        }
        _uiState.update { it.copy(saving = false) }
        _effects.send(AuthenticatorAddUiEffect.Saved)
    }

    /**
     * 归一化手输密钥：去空格与连字符、转大写、去尾部填充。
     *
     * 用户从网页复制的密钥常带空格分组，不归一化会直接判定为非法，
     * 或者更糟——存进去一个解不出来的密钥。
     */
    private fun normalizeSecret(value: String): String =
        value.replace(" ", "").replace("-", "").uppercase().trimEnd('=')

    private companion object {
        const val TAG = "AuthenticatorAddViewModel"
    }
}
