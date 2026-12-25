package com.miaowmiaow.feature.user.ui.websetting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.components.StandardDialog
import com.miaowmiaow.core.ui.components.TitleScaffold
import com.miaowmiaow.core.webview.settings.WebCacheSaveState
import com.miaowmiaow.feature.user.impl.R
import com.miaowmiaow.feature.user.ui.setting.SettingNote
import com.miaowmiaow.feature.user.ui.setting.SettingSwitchRow

/** WebView 相关配置页：入口在系统设置内，结构对齐漂浮宠物页。 */
@Composable
fun WebSettingScreen(
    viewModel: WebSettingViewModel = hiltViewModel(),
) {
    val webCacheEnabled by viewModel.webCacheEnabled.collectAsStateWithLifecycle()
    val credentialedCacheEnabled by viewModel.credentialedCacheEnabled.collectAsStateWithLifecycle()
    val privatePageCachingEnabled by viewModel.privatePageCachingEnabled.collectAsStateWithLifecycle()
    val openInNewPage by viewModel.openInNewPage.collectAsStateWithLifecycle()
    val cacheSaveState by viewModel.cacheSaveState.collectAsStateWithLifecycle()
    val onNavigateUp = LocalOnNavigateUp.current
    var showPrivateCacheRisk by remember { mutableStateOf(false) }

    StandardDialog(
        show = showPrivateCacheRisk,
        title = stringResource(R.string.user_private_page_cache_dialog_title),
        text = stringResource(R.string.user_private_page_cache_dialog_text),
        onConfirm = {
            viewModel.setPrivatePageCachingEnabled(true)
            showPrivateCacheRisk = false
        },
        onDismiss = { showPrivateCacheRisk = false },
    )

    TitleScaffold(
        title = stringResource(R.string.user_web_setting_title),
        onNavigateUp = onNavigateUp,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            SettingSwitchRow(
                label = stringResource(R.string.user_web_cache),
                checked = webCacheEnabled,
                onCheckedChange = viewModel::setWebCacheEnabled,
            )
            SettingNote(text = stringResource(R.string.user_web_cache_note))
            when (cacheSaveState) {
                WebCacheSaveState.SAVING -> SettingNote(text = stringResource(R.string.user_web_cache_saving))
                WebCacheSaveState.FAILED -> {
                    SettingNote(text = stringResource(R.string.user_web_cache_save_failed))
                    TextButton(onClick = viewModel::retryCacheSave) {
                        Text(stringResource(R.string.user_web_cache_retry_save))
                    }
                }
                WebCacheSaveState.SAVED -> Unit
            }
            HorizontalDivider()

            SettingSwitchRow(
                label = stringResource(R.string.user_credentialed_cache),
                checked = credentialedCacheEnabled,
                onCheckedChange = viewModel::setCredentialedCacheEnabled,
                enabled = webCacheEnabled,
            )
            HorizontalDivider()

            SettingSwitchRow(
                label = stringResource(R.string.user_open_links_new_page),
                checked = openInNewPage,
                onCheckedChange = viewModel::setOpenInNewPage,
            )
            HorizontalDivider()

            SettingSwitchRow(
                label = stringResource(R.string.user_private_page_cache),
                checked = privatePageCachingEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        showPrivateCacheRisk = true
                    } else {
                        viewModel.setPrivatePageCachingEnabled(false)
                    }
                },
                enabled = webCacheEnabled,
            )

            SettingNote(text = stringResource(R.string.user_private_page_cache_note))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun WebSettingScreenPreview() {
    AppTheme { WebSettingScreen() }
}
