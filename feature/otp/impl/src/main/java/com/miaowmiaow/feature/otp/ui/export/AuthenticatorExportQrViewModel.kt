package com.miaowmiaow.feature.otp.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.miaowmiaow.core.domain.otp.OtpAccount
import com.miaowmiaow.core.domain.otp.OtpAuthUri
import com.miaowmiaow.core.domain.otp.OtpMigrationUri
import com.miaowmiaow.core.domain.repository.OtpAccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 二维码展示页状态；[selection] 标识生成这一批二维码的完整入参。 */
data class ExportQrUiState(
    /** 待展示的二维码（可能多张）。 */
    val items: List<QrCodeItem> = emptyList(),
    /** 涉及的账户数量，用于页面副标题。 */
    val accountCount: Int = 0,
    /** 选中账户里无效或不可读的数量；大于 0 时拒绝导出。 */
    val rejectedCount: Int = 0,
    val selection: ExportQrSelection? = null,
) {
    val initialized: Boolean get() = selection != null

    internal fun forSelection(expected: ExportQrSelection): ExportQrUiState =
        if (selection == expected) this else ExportQrUiState()
}

data class ExportQrSelection(val ids: List<Long>, val batch: Boolean)

/**
 * 二维码展示页（导出流程第二步）：全屏展示二维码，不做任何选择交互。
 *
 * 入参由 NavKey 传入（[setSelection]），不依赖跨页面的隐式共享状态。
 */
@HiltViewModel
class AuthenticatorExportQrViewModel @Inject constructor(
    repository: OtpAccountRepository,
) : ViewModel() {

    private val selection = MutableStateFlow<ExportQrSelection?>(null)

    val uiState: StateFlow<ExportQrUiState> = combine(
        repository.observeAll(),
        selection,
    ) { accounts, selection ->
        if (selection == null) return@combine ExportQrUiState()
        val selected = accounts.filter { it.id in selection.ids }
        val rejected = selected.count { !it.isExportable }
        ExportQrUiState(
            // 存在无效或不可读账户时拒绝导出，不再静默跳过
            items = if (rejected > 0) {
                emptyList()
            } else if (selection.batch) {
                selected.toBatchQrItems()
            } else {
                selected.map { it.toQrItem() }
            },
            accountCount = selected.size,
            rejectedCount = rejected,
            selection = selection,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), ExportQrUiState())

    fun setSelection(ids: List<Long>, batch: Boolean) {
        selection.value = ExportQrSelection(ids.toList(), batch)
    }

    private fun OtpAccount.toQrItem(): QrCodeItem = QrCodeItem(
        caption = displayIssuer,
        name = accountName,
        content = OtpAuthUri.generate(
            OtpAuthUri(
                type = type,
                secret = secret,
                accountName = accountName,
                issuer = issuer.takeIf { it.isNotBlank() },
                algorithm = algorithm,
                digits = digits,
                period = period,
                counter = counter,
            ),
        ),
    )

    /**
     * 批量编码：**可能返回多张码**（受二维码容量限制自动分批）。
     *
     * 分批数量对本页面就是「几张码」，caption 必须写明第几张，
     * 否则接收方会以为扫一张就导完了。
     */
    private fun List<OtpAccount>.toBatchQrItems(): List<QrCodeItem> {
        val uris = OtpMigrationUri.generate(this)
        return uris.mapIndexed { index, uri ->
            QrCodeItem(
                caption = if (uris.size == 1) {
                    "批量导出：${size} 个账户"
                } else {
                    "批量导出 ${index + 1}/${uris.size}（共 $size 个账户）"
                },
                name = if (uris.size == 1) {
                    "含 $size 个账户，可一次性导入"
                } else {
                    "请让对方把 ${uris.size} 张码依次扫完"
                },
                content = uri,
                size = QrCodeItem.BATCH_QR_SIZE,
            )
        }
    }
}
