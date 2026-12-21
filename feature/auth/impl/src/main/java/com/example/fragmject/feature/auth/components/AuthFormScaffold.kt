package com.example.fragmject.feature.auth.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** 登录/注册页共用的表单输入布局与文字样式。 */
internal val AuthFieldModifier: Modifier = Modifier
    .fillMaxWidth()
    .wrapContentHeight()
    .padding(horizontal = 20.dp)

internal val AuthFieldTextStyle: TextStyle = TextStyle.Default.copy(fontSize = 14.sp, lineHeight = 1.4.em)

/** 登录/注册页共用的 Scaffold + SnackbarHost 外壳。 */
@Composable
internal fun AuthFormScaffold(
    snackbarHostState: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
        content = content,
    )
}
