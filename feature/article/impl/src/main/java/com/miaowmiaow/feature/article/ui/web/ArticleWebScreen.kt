package com.miaowmiaow.feature.article.ui.web

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miaowmiaow.core.designsystem.AppTheme
import com.miaowmiaow.core.ui.components.TitleBar
import com.miaowmiaow.core.navigation.contract.LocalNavigators
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.feature.article.impl.R
import com.miaowmiaow.core.webview.ui.WebViewControl
import com.miaowmiaow.core.webview.di.WebViewPoolEntryPoint
import com.miaowmiaow.core.webview.ui.rememberWebViewControl
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * 网页标题为空/空白时回退到 URL。
 *
 * WebView 的 `onReceivedTitle` 可能给 null；旧实现直接 `toString()`，会把 "null"
 * 显示在顶栏并写入浏览历史。
 */
internal fun webDisplayTitle(title: String?, url: String): String =
    title?.trim()?.takeIf { it.isNotEmpty() } ?: url

/** 原地跳转时优先消费 WebView 内部历史；新开页模式保持原有导航返回。 */
@Composable
private fun rememberWebBackAction(
    openInNewPage: Boolean,
    canGoBack: Boolean,
    control: WebViewControl,
    onNavigateUp: () -> Unit,
): () -> Unit {
    val action = remember(openInNewPage, canGoBack, control, onNavigateUp) {
        { if (!openInNewPage && canGoBack) control.goBack() else onNavigateUp() }
    }
    if (!openInNewPage) {
        BackHandler { action() }
    }
    return action
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleWebScreen(
    url: String,
) {
    val userNavigator = LocalNavigators.current.user
    val articleNavigator = LocalNavigators.current.article
    val onNavigateUp = LocalOnNavigateUp.current
    val scope = rememberCoroutineScope()
    val webViewModel: WebViewModel = hiltViewModel()
    var customView by remember { mutableStateOf<View?>(null) }
    // 退出全屏请求（WebChromeClient 的 CustomViewCallback）：由全屏层返回键与页面离开触发
    var exitFullScreen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var sheetValue by rememberSaveable { mutableStateOf(SheetValue.PartiallyExpanded) }
    // initialValue 只参与首次创建：跨重建的停靠位置由 rememberSaveable 的 sheetValue 回填，
    // confirmValueChange 负责把后续变化写回去。enabledValues 用默认值（Hidden/半展开/展开），
    // 与旧 rememberStandardBottomSheetState(skipHiddenState = false) 等价。
    val bottomSheetState = rememberBottomSheetState(
        initialValue = sheetValue,
        confirmValueChange = {
            sheetValue = it
            true
        },
    )
    val control = rememberWebViewControl()
    val mediaController = rememberWebMediaController()
    var injectState by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf<String?>("") }
    // 原地跳转时 URL 会变化；初始化按入参，后续由 WebView 回调更新
    var currentUrl by remember(url) { mutableStateOf(url) }
    // WebView 的 onReceivedTitle 可能给 null；直接 toString() 会把 "null" 写进标题与浏览历史
    val displayTitle = webDisplayTitle(title, currentUrl)
    val bookmark by webViewModel.bookmark.collectAsStateWithLifecycle()
    val openInNewPage by webViewModel.openInNewPage.collectAsStateWithLifecycle()
    LaunchedEffect(url) { webViewModel.init(url) }
    val onWebBack = rememberWebBackAction(openInNewPage, control.canGoBack, control, onNavigateUp)
    WebSystemBarsEffect(customView = customView)
    val snackbarHostState = rememberCredentialedCacheNotice()
    val currentExitFullScreen by rememberUpdatedState(exitFullScreen)
    // 全屏视频：返回键优先退出全屏（独立于 openInNewPage，且注册在页面返回之后以优先生效）
    BackHandler(enabled = customView != null) { currentExitFullScreen?.invoke() }
    // 页面离开时确保退出全屏，避免残留全屏状态
    DisposableEffect(Unit) {
        onDispose { currentExitFullScreen?.invoke() }
    }
    val onCustomView: (View?, () -> Unit) -> Unit = { view, exit ->
        customView = view
        exitFullScreen = if (view != null) exit else null
    }

    // 面板上每个动作执行后都收回半屏
    val collapseSheet: () -> Unit = { scope.launch { bottomSheetState.partialExpand() } }
    Box(modifier = Modifier.fillMaxSize()) {
        ArticleWebScaffold(
            topBar = { WebTopBar(displayTitle, sheetValue, bottomSheetState, scope, onWebBack) },
            snackbarHostState = snackbarHostState,
            sheetState = bottomSheetState,
            pageState = WebActionState(bookmark, injectState),
            actions = WebSheetActions(
                onReload = { control.reload(); collapseSheet() },
                onOpenHistory = { userNavigator.openBrowseHistory(); collapseSheet() },
                onToggleBookmark = { webViewModel.toggleBookmark(displayTitle, currentUrl); collapseSheet() },
                onToggleInject = { injectState = !injectState; control.reload(); collapseSheet() },
            ),
        ) { padding ->
            ArticleWebBody(
                page = WebPageResources(
                    url = url,
                    control = control,
                    mediaController = mediaController,
                ),
                injectState = injectState,
                padding = padding,
                onReceivedTitle = { received ->
                    title = received
                    webViewModel.recordBrowseVisit(webDisplayTitle(received, currentUrl), currentUrl)
                },
                onCustomView = onCustomView,
                shouldOverrideUrl = { articleNavigator.openArticle(it) },
                interceptUserNavigation = openInNewPage,
                onUrlChanged = { newUrl ->
                    currentUrl = newUrl
                    webViewModel.init(newUrl)
                },
                saveEffects = webViewModel.effects,
                onSaveImage = webViewModel::saveImage,
            )
        }
        // 全屏层与 Scaffold 同处一个 Box、后绘制叠在上面：WebView 不离开组合，
        // 避免被回收导致 webChromeClient 置空、无法退出全屏（WEB-1）
        WebFullScreenLayer(view = customView)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArticleWebScaffold(
    topBar: @Composable () -> Unit,
    snackbarHostState: SnackbarHostState,
    sheetState: SheetState,
    pageState: WebActionState,
    actions: WebSheetActions,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .navigationBarsPadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } },
        topBar = topBar,
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            WebActionSheetHost(
                bottomSheetState = sheetState,
                pageState = pageState,
                actions = actions,
                content = content,
            )
        }
    }
}

@Composable
private fun WebFullScreenLayer(view: View?) {
    if (view != null) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    }
}

/** 半屏面板的动作回调集合。 */
@Stable
private class WebSheetActions(
    val onReload: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onToggleInject: () -> Unit,
)

/** 网页运行时资源：地址、控制通道与媒体控制器。 */
@Stable
private class WebPageResources(
    val url: String,
    val control: WebViewControl,
    val mediaController: WebMediaController,
)

/** 半屏操作面板：只做参数展开，状态与编排留在屏幕层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebActionSheetHost(
    bottomSheetState: SheetState,
    pageState: WebActionState,
    actions: WebSheetActions,
    content: @Composable (PaddingValues) -> Unit,
) {
    WebActionSheet(
        bottomSheetState = bottomSheetState,
        pageState = pageState,
        onReload = actions.onReload,
        onOpenHistory = actions.onOpenHistory,
        onToggleBookmark = actions.onToggleBookmark,
        onToggleInject = actions.onToggleInject,
        content = content,
    )
}

/** 面板内容：进度条 + 网页容器 + 媒体对话框。 */
// 私有组合辅助：参数是页面各回调的直接展开，拆成对象反而增加追踪成本
@Suppress("LongParameterList")
@Composable
private fun ArticleWebBody(
    page: WebPageResources,
    injectState: Boolean,
    padding: PaddingValues,
    onReceivedTitle: (String?) -> Unit,
    onCustomView: (View?, () -> Unit) -> Unit,
    shouldOverrideUrl: (String) -> Unit,
    interceptUserNavigation: Boolean,
    onUrlChanged: (String) -> Unit,
    saveEffects: Flow<WebUiEffect>,
    onSaveImage: (String?) -> Unit,
) {
    WebProgressBar(progress = page.control.progress)
    ArticleWebViewContainer(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        url = page.url,
        control = page.control,
        injectState = injectState,
        onReceivedTitle = onReceivedTitle,
        onCustomView = onCustomView,
        shouldOverrideUrl = shouldOverrideUrl,
        interceptUserNavigation = interceptUserNavigation,
        onUrlChanged = onUrlChanged,
        onLongPressImage = page.mediaController::onLongPressImage,
    )
    WebMediaDialogs(
        controller = page.mediaController,
        effects = saveEffects,
        onSaveImage = onSaveImage,
    )
}

/**
 * 首次用登录态缓存第三方资源时的一次性轻提示，返回供 Scaffold 使用的 [SnackbarHostState]。
 *
 * 为什么不是「逐资源弹窗」：缓存填充是 `shouldInterceptRequest` 的异步旁路，一篇文章页
 * 有几十个资源，逐次询问会把阅读变成问卷，且弹窗时机与下载时序不可控。
 * 选择权保留在设置页（「用登录态缓存图片」开关），这里只做一次知情提示。
 */
@Composable
private fun rememberCredentialedCacheNotice(): SnackbarHostState {
    val context = LocalContext.current
    val cacheSettings = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            WebViewPoolEntryPoint::class.java,
        ).webCacheSettings()
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val notice by cacheSettings.credentialedNotice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        if (!notice) return@LaunchedEffect
        cacheSettings.consumeCredentialedNotice()
        snackbarHostState.showSnackbar("已用登录态缓存第三方图片，可在设置中关闭")
    }
    return snackbarHostState
}

/** 顶栏：标题 + 返回 + 「更多」面板开关（抽出以免 ArticleWebScreen 超过 LongMethod 上限）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebTopBar(
    title: String,
    sheetValue: SheetValue,
    bottomSheetState: SheetState,
    scope: CoroutineScope,
    onNavigateUp: () -> Unit,
) {
    TitleBar(
        title = title,
        onNavigateUp = onNavigateUp,
        actions = { WebSheetToggleAction(sheetValue, bottomSheetState, scope) },
    )
}

/** 全屏视频期间隐藏系统栏，退出全屏时恢复。 */
@Composable
private fun WebSystemBarsEffect(customView: View?) {
    val context = LocalContext.current
    DisposableEffect(customView) {
        val activity = context as? ComponentActivity
        val insetsController = activity?.window?.let {
            WindowCompat.getInsetsController(it, it.decorView)
        }
        if (customView != null && insetsController != null) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** 顶栏右侧「更多」：在部分展开与完全展开之间切换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebSheetToggleAction(
    sheetValue: SheetValue,
    bottomSheetState: SheetState,
    scope: CoroutineScope,
) {
    IconButton(
        onClick = {
            scope.launch {
                if (sheetValue == SheetValue.PartiallyExpanded) {
                    bottomSheetState.expand()
                } else {
                    bottomSheetState.partialExpand()
                }
            }
        }
    ) {
        Icon(
            painter = painterResource(R.mipmap.ic_more_v),
            contentDescription = null,
            modifier = Modifier.padding(8.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun ArticleWebScreenPreview() {
    AppTheme { ArticleWebScreen(url = "https://wanandroid.com/") }
}