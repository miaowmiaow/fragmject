package com.miaowmiaow.feature.diagnostics.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashKind
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsCrashSource
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLog
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsLogDetail
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsState
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.ui.components.ArrowRightItem
import com.miaowmiaow.core.ui.components.StandardDialog
import com.miaowmiaow.core.ui.components.TitleScaffold
import com.miaowmiaow.core.ui.text.resolve
import com.miaowmiaow.feature.diagnostics.impl.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.core.net.toUri

/**
 * 本地崩溃诊断页。
 *
 * - 开关只控制本地保存（默认开启，关闭即删除）；本页没有上传功能；
 * - 所有离开应用的出口都必须先经过预览弹窗；
 * - “分享到 GitHub issue”= 复制文本 + 打开现有 issues 页面，由用户自行粘贴提交，
 *   不调用 GitHub API、不把诊断内容拼进 URL。
 */
@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val onNavigateUp = LocalOnNavigateUp.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showDisableDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val shareUnavailableText = stringResource(R.string.user_diagnostics_share_unavailable)
    val copiedOpenText = stringResource(R.string.user_diagnostics_copied_open_github)
    val copiedManualText = stringResource(R.string.user_diagnostics_copied_manual_github)
    val clipboardLabel = stringResource(R.string.user_diagnostics_clip_label)
    val chooserTitle = stringResource(R.string.user_diagnostics_chooser_title)
    val crashExporter = rememberCrashExporter(context, scope, snackbarHostState)

    DiagnosticsMessageEffect(viewModel = viewModel, snackbarHostState = snackbarHostState, context = context)

    DiagnosticsOverlays(
        detail = detail,
        showDisableDialog = showDisableDialog,
        showClearDialog = showClearDialog,
        actions = DiagnosticsOverlayActions(
            onConfirmDisable = {
                showDisableDialog = false
                viewModel.setCaptureEnabled(false)
            },
            onDismissDisable = { showDisableDialog = false },
            onConfirmClear = {
                showClearDialog = false
                viewModel.clearAll()
            },
            onDismissClear = { showClearDialog = false },
            onDismissPreview = viewModel::dismissDetail,
            onCopyOpen = { text ->
                copyToClipboard(context, text, clipboardLabel)
                viewModel.dismissDetail()
                // 用系统浏览器打开公开 issue 页面：GitHub 登录态/代理由浏览器处理；
                // 应用内 WebView 在部分网络下会停在 ERR_CONNECTION_CLOSED 错误页。
                val opened = openInBrowser(context, GITHUB_ISSUES_URL)
                scope.launch {
                    snackbarHostState.showSnackbar(if (opened) copiedOpenText else copiedManualText)
                }
            },
            onShare = { text ->
                if (!shareText(context, text, chooserTitle)) {
                    scope.launch { snackbarHostState.showSnackbar(shareUnavailableText) }
                }
            },
            onSave = crashExporter::save,
        ),
    )

    DiagnosticsContent(
        state = state,
        onNavigateUp = onNavigateUp,
        snackbarHostState = snackbarHostState,
        onCaptureChange = { enabled ->
            if (enabled) {
                viewModel.setCaptureEnabled(true)
            } else {
                showDisableDialog = true
            }
        },
        onOpenDetail = viewModel::openDetail,
        onClearAll = { showClearDialog = true },
    )
}

@Composable
private fun DiagnosticsMessageEffect(
    viewModel: DiagnosticsViewModel,
    snackbarHostState: SnackbarHostState,
    context: Context,
) {
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DiagnosticsUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message.resolve(context))
            }
        }
    }
}

private class CrashExportLauncher(
    private val launch: (id: String, json: String) -> Unit,
) {
    fun save(detail: DiagnosticsLogDetail) {
        launch(detail.id, detail.jsonText)
    }
}

@Composable
private fun rememberCrashExporter(
    context: Context,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
): CrashExportLauncher {
    var pendingJson by remember { mutableStateOf<String?>(null) }
    val saveSuccessText = stringResource(R.string.user_diagnostics_save_success)
    val saveFailedText = stringResource(R.string.user_diagnostics_save_failed)
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val json = pendingJson
        pendingJson = null
        if (uri != null && json != null) {
            val saved = writeTextToUri(context, uri, json)
            scope.launch {
                snackbarHostState.showSnackbar(if (saved) saveSuccessText else saveFailedText)
            }
        }
    }
    return remember(createDocumentLauncher) {
        CrashExportLauncher { id, json ->
            pendingJson = json
            createDocumentLauncher.launch("fragmject-$id")
        }
    }
}

/** 预览/确认弹窗的回调集合：收敛成一个参数，避免私有 composable 参数列表超限。 */
@Suppress("LongParameterList")
private class DiagnosticsOverlayActions(
    val onConfirmDisable: () -> Unit,
    val onDismissDisable: () -> Unit,
    val onConfirmClear: () -> Unit,
    val onDismissClear: () -> Unit,
    val onDismissPreview: () -> Unit,
    val onCopyOpen: (String) -> Unit,
    val onShare: (String) -> Unit,
    val onSave: (DiagnosticsLogDetail) -> Unit,
)

@Composable
private fun DiagnosticsOverlays(
    detail: DiagnosticsLogDetail?,
    showDisableDialog: Boolean,
    showClearDialog: Boolean,
    actions: DiagnosticsOverlayActions,
) {
    StandardDialog(
        show = showDisableDialog,
        title = stringResource(R.string.user_diagnostics_disable_confirm_title),
        text = stringResource(R.string.user_diagnostics_disable_confirm_text),
        onConfirm = actions.onConfirmDisable,
        onDismiss = actions.onDismissDisable,
    )
    StandardDialog(
        show = showClearDialog,
        title = stringResource(R.string.user_diagnostics_clear_confirm_title),
        text = stringResource(R.string.user_diagnostics_clear_confirm_text),
        onConfirm = actions.onConfirmClear,
        onDismiss = actions.onDismissClear,
    )
    DiagnosticsPreviewDialog(
        detail = detail,
        onDismiss = actions.onDismissPreview,
        onCopyAndOpenGitHub = actions.onCopyOpen,
        onShare = actions.onShare,
        onSave = actions.onSave,
    )
}

@Composable
private fun DiagnosticsContent(
    state: DiagnosticsState,
    onNavigateUp: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onCaptureChange: (Boolean) -> Unit,
    onOpenDetail: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    TitleScaffold(
        title = stringResource(R.string.user_diagnostics_title),
        onNavigateUp = onNavigateUp,
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            DiagnosticsSwitchRow(
                label = stringResource(R.string.user_diagnostics_capture),
                checked = state.captureEnabled,
                onCheckedChange = onCaptureChange,
            )
            DiagnosticsNote(text = stringResource(R.string.user_diagnostics_capture_note))
            HorizontalDivider()
            DiagnosticsLogsSection(state = state, onOpenDetail = onOpenDetail, onClearAll = onClearAll)
            DiagnosticsNote(text = stringResource(R.string.user_diagnostics_share_note))
        }
    }
}

@Composable
private fun DiagnosticsLogsSection(
    state: DiagnosticsState,
    onOpenDetail: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    if (state.logs.isEmpty()) {
        DiagnosticsNote(text = stringResource(R.string.user_diagnostics_empty))
        return
    }
    DiagnosticsNote(
        text = stringResource(
            R.string.user_diagnostics_summary,
            state.logs.size,
            formatBytes(state.totalBytes),
        ),
    )
    state.logs.forEach { log -> DiagnosticsLogRow(log = log, onClick = { onOpenDetail(log.id) }) }
    OutlinedButton(
        onClick = onClearAll,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 25.dp, vertical = 12.dp),
    ) {
        Text(stringResource(R.string.user_diagnostics_clear))
    }
    HorizontalDivider()
}

@Composable
private fun DiagnosticsLogRow(
    log: DiagnosticsLog,
    onClick: () -> Unit,
) {
    val kindText = crashKindText(log.kind)
    val title = log.exceptionClass?.substringAfterLast('.')?.takeIf { it.isNotBlank() } ?: kindText
    val sourcePrefix = if (log.source == DiagnosticsCrashSource.EXIT_INFO) {
        stringResource(R.string.user_diagnostics_source_exit) + " · "
    } else {
        ""
    }
    ArrowRightItem(
        title = title,
        description = "$sourcePrefix${formatTimestamp(log.capturedAtMillis)} · $kindText · ${formatBytes(log.sizeBytes)}",
        onClick = onClick,
    )
    HorizontalDivider()
}

@Composable
private fun crashKindText(kind: DiagnosticsCrashKind): String = stringResource(
    when (kind) {
        DiagnosticsCrashKind.JAVA -> R.string.user_diagnostics_kind_java
        DiagnosticsCrashKind.NATIVE -> R.string.user_diagnostics_kind_native
        DiagnosticsCrashKind.ANR -> R.string.user_diagnostics_kind_anr
        DiagnosticsCrashKind.UNKNOWN -> R.string.user_diagnostics_kind_unknown
    },
)

private fun copyToClipboard(context: Context, text: String, label: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, text: String, chooserTitle: String): Boolean = try {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, chooserTitle))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: Exception) {
    false
}

private fun openInBrowser(context: Context, url: String): Boolean = try {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: Exception) {
    false
}

private fun writeTextToUri(context: Context, uri: Uri, text: String): Boolean = try {
    context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
        output.write(text.toByteArray(Charsets.UTF_8))
        output.flush()
    } != null
} catch (_: Exception) {
    false
}

private fun formatTimestamp(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(LOG_TIME_FORMATTER)

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private const val GITHUB_ISSUES_URL = "https://github.com/miaowmiaow/fragmject/issues"
private val LOG_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun DiagnosticsScreenPreview() {
    AppTheme { DiagnosticsScreen() }
}
