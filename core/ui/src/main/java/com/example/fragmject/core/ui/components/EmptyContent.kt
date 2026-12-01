package com.example.fragmject.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fragmject.core.ui.R

/** 空态的测试标记：文案默认「暂无内容」，页面可传 text 覆盖。 */
const val EMPTY_CONTENT_TAG = "content_state_empty"

/**
 * 空态：默认展示空态图 + 「暂无内容」，不含重试（错误态见 [ErrorContent]）。
 *
 * @param text 覆盖默认文案；传空字符串可只保留图标。
 */
@Composable
fun EmptyContent(
    modifier: Modifier = Modifier,
    text: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(EMPTY_CONTENT_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.mipmap.empty),
                contentDescription = null,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = text ?: stringResource(R.string.common_empty),
                modifier = Modifier.padding(horizontal = 32.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
