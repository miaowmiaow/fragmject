package com.miaowmiaow.feature.auth.ui.register

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.navigation.contract.LocalAuthEntryToken
import com.miaowmiaow.core.navigation.contract.LocalNavigators
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.components.WhiteSecureTextField
import com.miaowmiaow.core.ui.components.WhiteTextField
import com.miaowmiaow.feature.auth.components.AccountForm
import com.miaowmiaow.feature.auth.components.AccountFormTexts
import com.miaowmiaow.feature.auth.components.AuthFieldModifier
import com.miaowmiaow.feature.auth.components.AuthFieldTextStyle
import com.miaowmiaow.feature.auth.components.AuthFormScaffold
import com.miaowmiaow.feature.auth.impl.R

@Composable
fun RegisterScreen(
    viewModel: RegisterViewModel = hiltViewModel(),
) {
    val onNavigateUp = LocalOnNavigateUp.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val isLoading = uiState is RegisterUiState.Loading
    val authNavigator = LocalNavigators.current.auth
    val entry by rememberUpdatedState(LocalAuthEntryToken.current)
    // 结果由 effects 一次性消费：失败提示不再重放，成功只跳转一次。
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RegisterUiEffect.Registered -> effect.attempt?.let {
                    authNavigator.onAuthSuccess(it, effect.commitId)
                }
                is RegisterUiEffect.ShowError -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }
    // 表单文本刻意用 remember（不进 saved-state）：rememberSaveable 的值会写入
    // onSaveInstanceState 的 Bundle，进程被回收后由系统持久化到任务快照，
    // 明文密码会因此落到沙箱之外并延长生命周期。旋转等配置变更由 MainActivity 的
    // configChanges 自己处理，进程重建时重新输入是可接受的代价。
    //
    // 密码状态同样必须 `remember { TextFieldState() }`：`rememberTextFieldState()` 内部走
    // rememberSaveable，等于换一种方式把密码写回 saved-state。
    var usernameText by remember { mutableStateOf("") }
    val passwordState = remember { TextFieldState() }
    val againPasswordState = remember { TextFieldState() }
    val submit: () -> Unit = {
        viewModel.register(
            usernameText,
            passwordState.text.toString(),
            againPasswordState.text.toString(),
            entry,
        )
    }
    AuthFormScaffold(snackbarHostState) { innerPadding ->
        AccountForm(
            texts = AccountFormTexts(
                title = stringResource(R.string.auth_create),
                subtitle = stringResource(R.string.auth_account),
                buttonText = stringResource(R.string.auth_register),
                bottomLinkText = stringResource(R.string.auth_go_login),
                isLoading = isLoading,
            ),
            onBack = onNavigateUp,
            onSubmit = submit,
            // 注册页由登录页入栈，返回上一级即回到登录页
            onBottomLinkClick = onNavigateUp,
            contentPadding = innerPadding,
        ) {
            RegisterFields(
                username = usernameText,
                password = passwordState,
                againPassword = againPasswordState,
                onUsernameChange = { usernameText = it },
                onSubmit = {
                    submit()
                    keyboardController?.hide()
                },
            )
        }
    }
}

/** 用户名 / 密码 / 确认密码三项输入。 */
@Composable
private fun RegisterFields(
    username: String,
    password: TextFieldState,
    againPassword: TextFieldState,
    onUsernameChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    WhiteTextField(
        value = username,
        onValueChange = onUsernameChange,
        modifier = AuthFieldModifier,
        textStyle = AuthFieldTextStyle,
        placeholder = { Text(stringResource(R.string.auth_username_hint)) },
        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Next),
    )
    Spacer(Modifier.height(15.dp))
    WhiteSecureTextField(
        state = password,
        modifier = AuthFieldModifier,
        textStyle = AuthFieldTextStyle,
        placeholder = { Text(stringResource(R.string.auth_password_hint)) },
        keyboardOptions = KeyboardOptions.Default.copy(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Next
        ),
    )
    Spacer(Modifier.height(15.dp))
    WhiteSecureTextField(
        state = againPassword,
        modifier = AuthFieldModifier,
        textStyle = AuthFieldTextStyle,
        placeholder = { Text(stringResource(R.string.auth_password_confirm_hint)) },
        keyboardOptions = KeyboardOptions.Default.copy(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Go
        ),
        onKeyboardAction = { onSubmit() },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun RegisterScreenPreview() {
    AppTheme { RegisterScreen() }
}
