package com.example.fragmject.core.ui.components

import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexBoxConfig
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PillChipWrapConfig = FlexBoxConfig { wrap(FlexWrap.Wrap) }

/** 流式换行的胶囊标签容器（左/上对齐、无间距），供搜索热词与导航/体系标签复用。 */
@Composable
fun PillChipFlow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    FlexBox(modifier = modifier, config = PillChipWrapConfig) {
        content()
    }
}

/** 胶囊按钮：统一圆角、容器色、零阴影与内边距；文案与字号由调用方传入。 */
@Composable
fun PillChipButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.sp,
    maxLines: Int = Int.MAX_VALUE,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(10.dp, 0.dp, 10.dp, 0.dp),
    ) {
        Text(text = text, fontSize = fontSize, maxLines = maxLines)
    }
}
