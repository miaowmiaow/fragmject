package com.miaowmiaow.feature.otp.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.domain.otp.OtpType
import com.miaowmiaow.feature.otp.impl.R
import com.miaowmiaow.feature.otp.model.OtpCodeItem
import com.miaowmiaow.feature.otp.model.OtpItemStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * 账户卡片（参考 HugeRivers/Authenticator）：
 * 左侧品牌色圆形头像 + 倒计时环，右侧三三分组的大号验证码。
 *
 * 交互：点按复制验证码；长按查看账户详情。
 */
@Composable
fun AccountCard(
    item: OtpCodeItem,
    nowMillis: StateFlow<Long>,
    modifier: Modifier = Modifier,
    onCopy: () -> Unit,
    onLongClick: () -> Unit,
    onNext: () -> Unit = {},
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = tween(150),
        label = "scale",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { if (item.hasValidCode) onCopy() },
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isPressed) 8.dp else 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(item = item, nowMillis = nowMillis)
            Spacer(Modifier.width(16.dp))
            AccountLabels(
                issuer = item.account.displayIssuer,
                accountName = item.account.accountName,
                modifier = Modifier.weight(1f),
            )
            AccountCode(item = item, onNext = onNext)
        }
    }
}

/** 右侧验证码区：正常显示码；无效 / 不可读显示状态文案，不显示「下一个」按钮。 */
@Composable
private fun AccountCode(item: OtpCodeItem, onNext: () -> Unit) {
    Column(horizontalAlignment = Alignment.End) {
        when (item.status) {
            OtpItemStatus.NORMAL -> AnimatedCode(code = item.displayCode)
            OtpItemStatus.INVALID_SECRET -> StatusText(stringResource(R.string.authenticator_secret_invalid_status))
            OtpItemStatus.UNREADABLE -> StatusText(stringResource(R.string.authenticator_unreadable_status))
        }
        if (item.status == OtpItemStatus.NORMAL && item.account.type == OtpType.HOTP) {
            TextButton(onClick = onNext) {
                Text(text = stringResource(R.string.authenticator_next_code))
            }
        }
    }
}

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/** 左侧品牌色头像 + TOTP 倒计时环。 */
@Composable
private fun AccountAvatar(item: OtpCodeItem, nowMillis: StateFlow<Long>) {
    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (item.isTimeBased && item.status == OtpItemStatus.NORMAL) {
            TOTPCountdown(periodMillis = item.periodMillis, nowMillis = nowMillis)
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    color = AuthenticatorColors.brandColor(item.account.displayIssuer),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = item.account.displayIssuer.firstOrNull()?.toString() ?: "?",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 倒计时环：只在这里订阅时间流。
 *
 * 时间变化只让本函数重组；账户列表、验证码文本与页面状态保持稳定，
 * 避免原先「每 500ms 重建整个 List，整页重组」。
 */
@Composable
private fun TOTPCountdown(periodMillis: Long, nowMillis: StateFlow<Long>) {
    val now by nowMillis.collectAsStateWithLifecycle()
    val remaining = (periodMillis - (now % periodMillis)).coerceIn(0L, periodMillis)
    val progress = (remaining.toFloat() / periodMillis).coerceIn(0f, 1f)
    CountdownRing(progress = progress, sizeDp = 48, strokeWidth = 4f)
}

/** 发行方 + 账户名。 */
@Composable
private fun AccountLabels(
    issuer: String,
    accountName: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = issuer,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
        if (accountName.isNotBlank()) {
            Text(
                text = accountName,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
    }
}

/** 大号验证码，换码时淡入淡出 + 轻微缩放。 */
@Composable
private fun AnimatedCode(code: String) {
    AnimatedContent(
        targetState = code,
        transitionSpec = {
            (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.9f)) togetherWith
                (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.9f))
        },
        label = "code",
    ) { value ->
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 1.4.em,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}
