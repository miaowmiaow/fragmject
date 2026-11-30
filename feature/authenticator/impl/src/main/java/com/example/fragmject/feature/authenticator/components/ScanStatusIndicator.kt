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
import androidx.compose.material.icons.filled.Error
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
            icon = Icons.Default.Error,
            text = state.message,
        )
        is ScanState.Success -> ScanBubbleStyle(
            background = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            icon = Icons.Default.CheckCircle,
            text = "识别成功",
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
            Text("正在处理…", color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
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
