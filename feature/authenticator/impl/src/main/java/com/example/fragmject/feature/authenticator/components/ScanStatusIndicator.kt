package com.example.fragmject.feature.authenticator.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import com.example.fragmject.core.designsystem.icons.LocalIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fragmject.feature.authenticator.model.ScanState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.authenticator.impl.R

/** 识别成功 / 失败的居中指示器（失败 1.5 秒后自动消失）。 */
@Composable
fun ScanStatusIndicator(
    state: ScanState,
    onErrorShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state is ScanState.Error) {
        LaunchedEffect(state) {
            delay(1500.milliseconds)
            onErrorShown()
        }
    }

    val bubbleStyle = when (state) {
        is ScanState.Error -> ScanBubbleStyle(
            background = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            icon = LocalIcons.Error,
            text = state.message,
        )
        is ScanState.Success -> ScanBubbleStyle(
            // 成功态不再用 secondary / onSecondary（暗色下 #999 on #FF8B80 约 1.3:1）；
            // primaryContainer 在明暗两套方案下都有足够对比度。
            background = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            icon = Icons.Default.CheckCircle,
            text = stringResource(R.string.authenticator_scan_success),
        )
        ScanState.Detected, ScanState.Scanning -> null
    }

    when {
        bubbleStyle != null -> StatusBubble(style = bubbleStyle, modifier = modifier)
        state is ScanState.Detected -> Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primaryContainer,
                trackColor = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.authenticator_scan_processing), color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
        }
    }
}

/** 成功 / 失败气泡的配色、图标与文案。 */
private data class ScanBubbleStyle(
    val background: Color,
    val contentColor: Color,
    val icon: ImageVector,
    val text: String,
)

@Composable
private fun StatusBubble(
    style: ScanBubbleStyle,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(style.background, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = style.contentColor,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = style.text,
            color = style.contentColor,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
    }
}
