package com.example.fragmject.feature.collection.ui.share

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.example.fragmject.core.ui.text.resolve
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.ClearTextField
import com.example.fragmject.core.ui.components.LoadingContent
import com.example.fragmject.core.ui.components.TitleBar
import com.example.fragmject.feature.collection.impl.R
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource

@Composable
fun ShareArticleScreen(
    viewModel: ShareArticleViewModel = hiltViewModel(key = "share_article"),
) {
    // 无需复位成功标记：ViewModel 已限定到 NavEntry，出栈即清除，再次进入必为全新实例
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val articleNavigator = LocalNavigators.current.article
    val onNavigateUp = LocalOnNavigateUp.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // 输入文本由 UI 的 TextFieldState 持有，ViewModel 只做单向接收（它没有任何别处会改标题 / 链接）。
    // 状态建在 LoadingContent 之外：提交中内容被替换为加载态时，已输入的文本不会丢。
    val titleState = remember { TextFieldState(uiState.title) }
    val linkState = remember { TextFieldState(uiState.link) }
    SyncTextFieldState(titleState, viewModel::updateTitle)
    SyncTextFieldState(linkState, viewModel::updateLink)
    LaunchedEffect(uiState.message) {
        val message = uiState.message ?: return@LaunchedEffect
        if (!uiState.success) {
            snackbarHostState.showSnackbar(message.resolve(context))
            viewModel.resetMessage()
        }
    }
    LaunchedEffect(uiState.success) {
        if (uiState.success) {
            // 分享成功：直接返回上一页（返回即成功反馈，避免 snackbar 随页面销毁丢失）
            onNavigateUp()
        }
    }
    val openLink: () -> Unit = {
        val link = linkState.text.toString()
        if (link.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar("文章链接不能为空") }
        } else {
            articleNavigator.openArticle(link)
        }
    }
    val submit: () -> Unit = {
        // 点击时同步刷一次：snapshotFlow 经协程派发，最后一个字符可能还没推到 ViewModel
        viewModel.updateTitle(titleState.text.toString())
        viewModel.updateLink(linkState.text.toString())
        viewModel.submit()
    }
    Scaffold(
        topBar = {
            TitleBar(
                title = stringResource(R.string.collection_share_title),
                onNavigateUp = onNavigateUp,
                actions = { ShareOpenLinkAction(onClick = openLink) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
    ) { innerPadding ->
        ShareArticleContent(
            innerPadding = innerPadding,
            isLoading = uiState.isLoading,
            titleState = titleState,
            linkState = linkState,
            onSubmit = submit,
        )
    }
}

/** 把 [state] 的文本变更单向推给 ViewModel。 */
@Composable
private fun SyncTextFieldState(state: TextFieldState, onTextChange: (String) -> Unit) {
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { onTextChange(it) }
    }
}

/** 表单正文：两个输入框、链接校验提示、提交按钮与投稿说明。 */
@Composable
private fun ShareArticleContent(
    innerPadding: PaddingValues,
    isLoading: Boolean,
    titleState: TextFieldState,
    linkState: TextFieldState,
    onSubmit: () -> Unit,
) {
    LoadingContent(isLoading = isLoading) {
        Box(modifier = Modifier.padding(innerPadding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 15.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                ShareInputField(
                    label = stringResource(R.string.collection_share_label_title),
                    placeholder = stringResource(R.string.collection_share_hint_title),
                    state = titleState,
                )
                Spacer(Modifier.height(15.dp))
                ShareInputField(
                    label = stringResource(R.string.collection_share_label_link),
                    placeholder = stringResource(R.string.collection_share_hint_link),
                    state = linkState,
                )
                Spacer(Modifier.height(15.dp))
                Text(
                    text = stringResource(R.string.collection_share_check_hint),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(20.dp))
                ShareSubmitButton(isLoading = isLoading, onClick = onSubmit)
                Spacer(Modifier.weight(1f))
                ShareArticleNotice()
            }
        }
    }
}

/** 标题/链接共用的输入行：标签 + 可清除输入框。 */
@Composable
private fun ShareInputField(
    label: String,
    placeholder: String,
    state: TextFieldState,
) {
    Text(
        text = label,
        fontSize = 14.sp,
    )
    Spacer(Modifier.height(15.dp))
    ClearTextField(
        state = state,
        onClear = { state.clearText() },
        modifier = Modifier.height(45.dp),
        textStyle = TextStyle.Default.copy(
            fontSize = 14.sp,
            background = Color.Transparent,
        ),
        placeholder = {
            Text(
                text = placeholder,
                fontSize = 14.sp,
            )
        },
        keyboardOptions = KeyboardOptions.Default.copy(
            imeAction = ImeAction.Next
        ),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unfocusedIndicatorColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

/** 右上角「预览链接」按钮。 */
@Composable
private fun ShareOpenLinkAction(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.mipmap.ic_browser),
            contentDescription = null,
            modifier = Modifier.padding(8.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

/** 底部提交按钮；`align` 需要 ColumnScope 接收者。 */
@Composable
private fun ColumnScope.ShareSubmitButton(isLoading: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !isLoading,
        modifier = Modifier
            .fillMaxWidth(0.8f)
            .align(Alignment.CenterHorizontally),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        contentPadding = PaddingValues(0.dp, 15.dp, 0.dp, 15.dp)
    ) {
        Text(
            text = if (isLoading) {
                stringResource(R.string.collection_share_submitting)
            } else {
                stringResource(R.string.collection_share_submit)
            },
            fontSize = 16.sp
        )
    }
}

/** 底部投稿说明。 */
@Composable
private fun ShareArticleNotice() {
    Text(
        text = stringResource(R.string.collection_share_rule_1),
        fontSize = 12.sp,
    )
    Text(
        text = stringResource(R.string.collection_share_rule_2),
        fontSize = 12.sp,
    )
    Text(
        text = stringResource(R.string.collection_share_rule_3),
        fontSize = 12.sp,
    )
    Text(
        text = stringResource(R.string.collection_share_rule_4),
        fontSize = 12.sp,
    )
    Text(
        text = stringResource(R.string.collection_share_rule_5),
        fontSize = 12.sp,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun ShareArticleScreenPreview() {
    AppTheme { ShareArticleScreen() }
}
