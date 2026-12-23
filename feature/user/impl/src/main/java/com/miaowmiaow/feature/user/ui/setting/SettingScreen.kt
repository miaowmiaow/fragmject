package com.miaowmiaow.feature.user.ui.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.designsystem.AppColors
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.domain.text.FontScale
import com.miaowmiaow.core.navigation.contract.LocalNavigators
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.R
import com.miaowmiaow.core.ui.components.ArrowRightItem
import com.miaowmiaow.core.ui.components.StandardDialog
import com.miaowmiaow.feature.user.ui.setting.components.NightSwitchButton
import com.miaowmiaow.core.ui.components.TitleScaffold
import com.miaowmiaow.core.ui.text.resolve
import com.miaowmiaow.feature.user.impl.R as UserR

/**
 * 设置行内开关的统一几何：两种开关（自绘的 [NightSwitchButton] 与系统 `Switch`）都按
 * 52×32 绘制、距行尾 25dp 收边，这样「深色模式」和「用登录态缓存图片」两行开关的
 * 轨道位置与宽度完全一致，不会出现左右错位。
 */
private val SettingSwitchWidth = 52.dp
private val SettingSwitchHeight = 32.dp
private val SettingSwitchEndPadding = 25.dp

@Composable
fun SettingScreen(
    viewModel: SettingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val articleNavigator = LocalNavigators.current.article
    val homeNavigator = LocalNavigators.current.home
    val userNavigator = LocalNavigators.current.user
    val diagnosticsNavigator = LocalNavigators.current.diagnostics
    val onNavigateUp = LocalOnNavigateUp.current
    val cacheSize by viewModel.cacheSizeText.collectAsStateWithLifecycle()
    val isClearing by viewModel.isClearing.collectAsStateWithLifecycle()
    val isLoggingOut by viewModel.isLoggingOut.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // 组合期解析，避免事件回调里通过 LocalContext 读资源（配置变化时可能拿到旧值）
    val logoutPartialText = stringResource(UserR.string.user_logout_partial)
    val logoutFailedText = stringResource(UserR.string.user_logout_failed)
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // 登出成功：经首页语义动作清栈回首页（HomeNavigator.openMain 的实际使用点）
                SettingUiEffect.LogoutSucceeded -> homeNavigator.openMain()
                // 远端已退出但本地没清干净：不按成功导航，提示用户重试或重启
                SettingUiEffect.LogoutPartiallySucceeded ->
                    snackbarHostState.showSnackbar(logoutPartialText)
                SettingUiEffect.LogoutFailed ->
                    snackbarHostState.showSnackbar(logoutFailedText)
                is SettingUiEffect.CacheClearFailed ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
                is SettingUiEffect.SettingSaveFailed ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
            }
        }
    }
    var showDialog by remember { mutableStateOf(false) }
    StandardDialog(
        show = showDialog,
        title = stringResource(UserR.string.user_setting_dialog_title),
        text = stringResource(UserR.string.user_setting_clear_cache_confirm),
        onConfirm = {
            viewModel.clearCache()
            showDialog = false
        },
        onDismiss = { showDialog = false },
    )
    TitleScaffold(
        title = stringResource(UserR.string.user_setting_title),
        onNavigateUp = onNavigateUp,
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
    ) { innerPadding ->
        SettingItems(
            innerPadding = innerPadding,
            uiState = uiState,
            cacheSize = cacheSize,
            isClearing = isClearing,
            isLoggingOut = isLoggingOut,
            actions = SettingActions(
                onDarkThemeChange = viewModel::updateDarkTheme,
                onBodyFontSpChange = viewModel::updateBodyFontSp,
                onWebSettingClick = userNavigator::openWebSetting,
                onPetSettingClick = userNavigator::openPetSetting,
                onDiagnosticsClick = diagnosticsNavigator::openDiagnostics,
                onClearCacheClick = { showDialog = true },
                onArticleClick = articleNavigator::openArticle,
                onLogoutClick = viewModel::logout,
            ),
        )
    }
}

/** 设置项的行内动作集合：收敛成 1 个参数，避免私有 composable 的参数列表超限。 */
@Suppress("LongParameterList")
private class SettingActions(
    val onDarkThemeChange: (Boolean) -> Unit,
    val onBodyFontSpChange: (Float) -> Unit,
    val onWebSettingClick: () -> Unit,
    val onPetSettingClick: () -> Unit,
    val onDiagnosticsClick: () -> Unit,
    val onClearCacheClick: () -> Unit,
    val onArticleClick: (String) -> Unit,
    val onLogoutClick: () -> Unit,
)

/** 设置项列表：拆出来后 [SettingScreen] 只负责 Scaffold / 事件收集 / 弹窗。 */
@Composable
private fun SettingItems(
    innerPadding: PaddingValues,
    uiState: SettingUiState,
    cacheSize: String,
    isClearing: Boolean,
    isLoggingOut: Boolean,
    actions: SettingActions,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SettingSwitchRow(
            label = stringResource(UserR.string.user_dark_mode),
            checked = uiState.darkTheme,
            onCheckedChange = actions.onDarkThemeChange,
        )
        HorizontalDivider()
        // 字体大小：与深色模式同属「显示」类设置，放在一起；滑杆松手才提交（见 SettingFontScaleRow）
        SettingFontScaleRow(
            bodyFontSp = uiState.bodyFontSp,
            onCommit = actions.onBodyFontSpChange,
        )
        HorizontalDivider()
        // WebView 相关配置收敛到独立页，避免主设置页继续膨胀
        ArrowRightItem(
            title = stringResource(UserR.string.user_web_setting_entry),
            onClick = actions.onWebSettingClick,
        )
        HorizontalDivider()
        // 宠物配置单独一页：三个滑杆 + 实时预览，塞进设置页会让这一屏过长
        ArrowRightItem(title = stringResource(UserR.string.user_pet_entry), onClick = actions.onPetSettingClick)
        HorizontalDivider()
        ArrowRightItem(
            title = stringResource(UserR.string.user_diagnostics_entry),
            onClick = actions.onDiagnosticsClick,
        )
        HorizontalDivider()
        ArrowRightItem(stringResource(UserR.string.user_privacy_policy)) {
            actions.onArticleClick("file:///android_asset/html/privacy_policy.html")
        }
        HorizontalDivider()
        ArrowRightItem(stringResource(UserR.string.user_feedback)) {
            actions.onArticleClick("https://github.com/miaowmiaow/fragmject/issues")
        }
        HorizontalDivider()
        SettingCacheRow(
            cacheSize = cacheSize,
            isClearing = isClearing,
            onClick = actions.onClearCacheClick,
        )
        HorizontalDivider()
        ArrowRightItem(stringResource(UserR.string.user_about)) {
            actions.onArticleClick("https://wanandroid.com")
        }
        Spacer(Modifier.height(20.dp))
        if (uiState.user != null) {
            SettingLogoutButton(onClick = actions.onLogoutClick, enabled = !isLoggingOut)
        }
    }
}

/** 设置项：左标题 + 右侧开关。 */
@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
            .height(45.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingRowLabel(label)
        NightSwitchButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .padding(end = SettingSwitchEndPadding)
                .size(width = SettingSwitchWidth, height = SettingSwitchHeight),
        )
    }
}

/**
 * 设置项：字体大小滑块（13~18sp，1sp 步进）。
 *
 * 拖动中只改本地值，松手才提交 —— 避免每移动一像素就往 Room 写一次；
 * 全局生效点是 `MainActivity` 的 `AppTheme(fontScale = …)`，它改的是
 * `LocalDensity.fontScale`（只放大文字，dp 尺寸不变）。
 *
 * 不写死行高：滑块本身约 48dp，字号调大后也不该被裁（对照规则 28 的最小高度约定）。
 */
@Composable
private fun SettingFontScaleRow(
    bodyFontSp: Float,
    onCommit: (Float) -> Unit,
) {
    // Material3 1.5.0 起 Slider 走 stateful 重载：steps 与 valueRange（现名 trackRange）
    // 都收进 SliderState。remember 以 bodyFontSp 为 key，外部落库值回流时重建本地 state；
    // 拖动中 bodyFontSp 不变，不会与手指打架。
    val state = remember(bodyFontSp) {
        SliderState(
            value = bodyFontSp,
            steps = (FontScale.MAX_BODY_SP - FontScale.MIN_BODY_SP).toInt() - 1,
            trackRange = FontScale.MIN_BODY_SP..FontScale.MAX_BODY_SP,
        )
    }
    Column(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingRowLabel(stringResource(UserR.string.user_font_size))
            Text(
                text = stringResource(UserR.string.user_font_preview, state.value.toInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 25.dp),
            )
        }
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = { onCommit(state.value) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 25.dp),
        )
        // 日历是密集表格（方形单元格 + 圆形裁剪），叠加应用内倍率会被裁；
        // 它只跟随系统字体。写在界面上，避免用户以为设置失灵。
        Text(
            text = stringResource(UserR.string.user_font_note),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = 25.dp)
                .padding(bottom = 8.dp),
        )
    }
}

/** 设置项：左标题 + 右侧缓存大小，点击弹确认框。 */
@Composable
private fun SettingCacheRow(
    cacheSize: String,
    isClearing: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clickable(enabled = !isClearing, onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
            .height(45.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingRowLabel(stringResource(UserR.string.user_clear_cache))
        Text(
            text = if (isClearing) stringResource(UserR.string.user_clearing) else cacheSize,
            fontSize = 13.sp,
        )
        Image(
            painter = painterResource(id = R.mipmap.ic_right),
            contentDescription = "",
            modifier = Modifier.padding(start = 25.dp, end = 25.dp)
        )
    }
}

/** 设置项左侧标题，占满剩余宽度。 */
@Composable
private fun RowScope.SettingRowLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .weight(1f)
            .padding(start = 25.dp, end = 25.dp),
        fontSize = 13.sp,
    )
}

/** 退出登录按钮。 */
@Composable
private fun SettingLogoutButton(onClick: () -> Unit, enabled: Boolean) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(0.8f),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, AppColors.theme),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        contentPadding = PaddingValues(0.dp, 15.dp, 0.dp, 15.dp)
    ) {
        Text(
            text = stringResource(UserR.string.user_logout),
            fontSize = 12.sp
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun SettingScreenPreview() {
    AppTheme { SettingScreen() }
}
