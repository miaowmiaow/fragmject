package com.example.fragmject.feature.user.ui.websetting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.StandardDialog
import com.example.fragmject.core.ui.components.TitleBar
import com.example.fragmject.feature.user.impl.R

/** WebView 相关配置页：入口在系统设置内，结构对齐漂浮宠物页。 */
@Composable
fun WebSettingScreen(
    viewModel: WebSettingViewModel = hiltViewModel(),
) {
    val credentialedCacheEnabled by viewModel.credentialedCacheEnabled.collectAsStateWithLifecycle()
    val privatePageCachingEnabled by viewModel.privatePageCachingEnabled.collectAsStateWithLifecycle()
    val openInNewPage by viewModel.openInNewPage.collectAsStateWithLifecycle()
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

    Scaffold(
        topBar = {
            TitleBar(
                title = stringResource(R.string.user_web_setting_title),
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            WebSettingSwitchRow(
                label = stringResource(R.string.user_credentialed_cache),
                checked = credentialedCacheEnabled,
                onCheckedChange = viewModel::setCredentialedCacheEnabled,
            )
            HorizontalDivider()

            WebSettingSwitchRow(
                label = stringResource(R.string.user_open_links_new_page),
                checked = openInNewPage,
                onCheckedChange = viewModel::setOpenInNewPage,
            )
            HorizontalDivider()

            WebSettingSwitchRow(
                label = stringResource(R.string.user_private_page_cache),
                checked = privatePageCachingEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        showPrivateCacheRisk = true
                    } else {
                        viewModel.setPrivatePageCachingEnabled(false)
                    }
                },
            )

            Text(
                text = stringResource(R.string.user_private_page_cache_note),
                modifier = Modifier.padding(horizontal = 25.dp, vertical = 16.dp),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
private fun WebSettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
            .height(45.dp)
            .padding(horizontal = 25.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun WebSettingScreenPreview() {
    AppTheme { WebSettingScreen() }
}
