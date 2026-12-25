package com.miaowmiaow.feature.otp.ui.list

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.res.stringResource
import com.miaowmiaow.feature.otp.impl.R
import com.miaowmiaow.feature.otp.model.OtpCodeItem

/** 列表交互回调集合：避免列表区块参数超过 detekt 阈值。 */
@Stable
internal class AuthenticatorListCallbacks(
    val onCopyCode: (String) -> Unit,
    val onLongClick: (OtpCodeItem) -> Unit,
    val onDeleteRequest: (Long) -> Unit,
    val onRetry: () -> Unit,
    val onNextHotp: (Long) -> Unit,
)

/** 写入失败提示：组合期解析文案，事件回调只负责展示。 */
@Composable
internal fun AuthenticatorWriteErrorEffect(
    viewModel: AuthenticatorViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val hotpAdvanceFailed = stringResource(R.string.authenticator_hotp_advance_failed)
    val deleteFailed = stringResource(R.string.authenticator_delete_failed)
    val reorderFailed = stringResource(R.string.authenticator_reorder_failed)
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.effects.collect { effect ->
            val message = when (effect) {
                AuthenticatorEffect.HotpAdvanceFailed -> hotpAdvanceFailed
                AuthenticatorEffect.DeleteFailed -> deleteFailed
                AuthenticatorEffect.ReorderFailed -> reorderFailed
            }
            snackbarHostState.showSnackbar(message)
        }
    }
}
