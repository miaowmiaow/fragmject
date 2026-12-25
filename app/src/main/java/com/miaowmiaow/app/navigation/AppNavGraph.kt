package com.miaowmiaow.app.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.runtime.serialization.NavKeySerializer
import androidx.navigation3.ui.NavDisplay
import com.miaowmiaow.app.session.SessionNavEvent
import com.miaowmiaow.core.designsystem.LocalWindowSizeClass
import com.miaowmiaow.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.navigation.contract.AuthFlowNavKey
import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.LocalAuthEntryToken
import com.miaowmiaow.core.navigation.contract.RequiresAuth
import com.miaowmiaow.core.navigation.runtime.LocalDetailContent
import com.miaowmiaow.core.navigation.runtime.LocalIsCurrentRoute
import com.miaowmiaow.core.navigation.runtime.LocalOnClearDetail
import com.miaowmiaow.core.navigation.runtime.LocalOnNavigateUp
import com.miaowmiaow.core.navigation.runtime.LocalSelectedDetailKey
import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.core.navigation.runtime.NavContentRegistry
import com.miaowmiaow.core.navigation.runtime.ProvideDetailPaneViewModelStore
import com.miaowmiaow.feature.home.MainNavKey
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 导航图。
 *
 * 迁移到 Navigation 3：back stack 由 [rememberNavBackStack] 创建，导航动作通过直接操作
 * [NavBackStack]（MutableList）完成，不再依赖 NavController；路由通过 [entryProvider] DSL
 * 映射到 Composable，参数直接通过类型化 key 获取，无需 toRoute()。
 *
 * 保存栈与渲染归宿主；认证、恢复和深链统一由 [AppNavHost] 仲裁。
 */
@Composable
fun AppNavGraph(
    navigationDispatcher: NavigationDispatcher,
    navContributors: Set<NavContentContributor>,
    modifier: Modifier = Modifier,
    initialBackStack: List<NavKey> = listOf(MainNavKey),
    pendingDeepLink: DeepLinkRequest? = null,
    onDeepLinkConsumed: () -> Unit = {},
    /** 栈内仅剩首页时的返回出口（交由 Activity 结束/退到后台）。 */
    onExit: () -> Unit = {},
    /**
     * 路由变化回调（只在 back stack 的 key 列表变化时触发一次）。
     *
     * 组合根用它通知全局装饰层（漂浮宠物）发起穿越：页面都换了，鱼不该再慢慢游过去横穿新页面。
     * 底部 tab 不走这里——它只换同页内容。
     */
    onRouteChanged: () -> Unit = {},
) {
    val navViewModel: AppNavViewModel = viewModel()
    val backStack = rememberInitialBackStack(initialBackStack)

    // ---- Expanded 列表-详情同屏状态 ----
    val windowSizeClass = LocalWindowSizeClass.current
    val isExpanded = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded
    // 详情面板选中态：复用 Navigation 3 的 NavKey 反射序列化（与 rememberNavBackStack 同源），
    // 使进程重建后与 backStack 一起恢复，避免「栈恢复了但面板空白」的不一致。
    val selectedDetailKeys = rememberSerializable(
        serializer = NavBackStackSerializer(NavKeySerializer()),
    ) { NavBackStack() }

    val currentExpanded by rememberUpdatedState(isExpanded)
    val currentOnExit by rememberUpdatedState(onExit)
    val host = remember(backStack, selectedDetailKeys, navViewModel) {
        AppNavHost(backStack, selectedDetailKeys, navViewModel, { currentExpanded }, { currentOnExit() })
    }
    ObserveRouteChanges(backStack, selectedDetailKeys, onRouteChanged)
    ReconcileNavigation(host, initialBackStack, pendingDeepLink, onDeepLinkConsumed)
    BindNavigationDispatcher(navigationDispatcher, host)

    // ---- 统一导航内容注册表 ----
    // 全屏 entry 与面板 detailContent 共用同一份「NavKey → 渲染器」映射，
    // 回调作为运行时参数注入：全屏走 navigateUp，面板走 clearDetail。
    val registry = remember(navContributors) {
        NavContentRegistry().apply {
            navContributors.forEach { it.contribute(this) }
        }
    }
    val gate = rememberRenderGate(navViewModel)
    AppNavDisplay(
        host = host,
        registry = registry,
        gate = gate,
        modifier = modifier,
    )
}

@Composable
private fun ObserveRouteChanges(
    backStack: List<NavKey>,
    selectedDetailKeys: List<NavKey>,
    onRouteChanged: () -> Unit,
) {
    // 同时观察两条栈：大屏点条目走 placeKey，只改 selectedDetailKeys 而 backStack 不变，
    // 只看 backStack 会让平板上的"页面切换"漏掉（装饰层就不会穿越）。
    // snapshotFlow 只在快照真正变化时 toList，避免每次重组都分配两份列表。
    val currentOnRouteChanged by rememberUpdatedState(onRouteChanged)
    LaunchedEffect(Unit) {
        snapshotFlow { backStack.toList() to selectedDetailKeys.toList() }
            .distinctUntilChanged()
            .collect { currentOnRouteChanged() }
    }
}

@Suppress("SpreadOperator") // rememberNavBackStack 只接受 vararg；初始栈很小，复制成本可忽略
@Composable
private fun rememberInitialBackStack(initialBackStack: List<NavKey>): NavBackStack<NavKey> {
    val initialKeys = initialBackStack
        .filterNot { it is RequiresAuth || it is DetailPaneNavKey }
        .ifEmpty { listOf(MainNavKey) }
        .toTypedArray()
    return rememberNavBackStack(*initialKeys)
}

@Composable
private fun BindNavigationDispatcher(navigationDispatcher: NavigationDispatcher, host: AppNavHost) {
    DisposableEffect(navigationDispatcher, host) {
        val releaseBinding = navigationDispatcher.bind(
            navigate = host::navigate,
            navigateUp = host::navigateUp,
            popBackStack = host::popBackStack,
            onAuthSuccess = host.viewModel::expectCompletion,
        )
        onDispose { releaseBinding() }
    }
}

@Composable
private fun rememberRenderGate(vm: AppNavViewModel): () -> AuthStatus {
    // These State reads take place inside the retained renderer, not only at graph composition.
    val status = vm.authStatus.collectAsStateWithLifecycle()
    val session = vm.sessionChange.collectAsStateWithLifecycle()
    val observation = vm.observation?.collectAsStateWithLifecycle()
    val event = vm.pendingSessionEvent.collectAsStateWithLifecycle()
    val invalidating = vm.invalidating.collectAsStateWithLifecycle()
    return remember(vm, status, session, observation, event, invalidating) {
        {
            val change = session.value
            val observed = navigationAuthStatus(
                change = change,
                observation = observation?.value,
                observedStatus = status.value,
                sessionBlocked = event.value == SessionNavEvent.Expired || invalidating.value ||
                    vm.handledCleanupGeneration != change.cleanupGeneration,
            )
            if (observed == AuthStatus.LOGGED_IN) vm.currentStatus() else observed
        }
    }
}

/** 详情面板内容：为面板 key 提供等价的 ViewModelStore 作用域，并接好「返回即清空面板」。 */
@Composable
private fun rememberDetailContent(
    registry: NavContentRegistry,
    host: AppNavHost,
    gate: () -> AuthStatus,
): @Composable (NavKey) -> Unit = remember(registry, host, gate) {
    { key ->
        // AnimatedVisibility can still call this with an old key after selection is cleared.
        if (canRenderRoute(key, gate()) && (key !is RequiresAuth || key in host.details)) {
            ProvideDetailPaneViewModelStore(key = key) {
                CompositionLocalProvider(
                    LocalOnNavigateUp provides { host.details.clear() },
                    LocalIsCurrentRoute provides { host.details.lastOrNull() == key },
                ) {
                    registry.Render(key)
                }
            }
        }
    }
}

/** NavDisplay 与详情面板 CompositionLocal 的装配。 */
@Composable
private fun AppNavDisplay(
    host: AppNavHost,
    registry: NavContentRegistry,
    gate: () -> AuthStatus,
    modifier: Modifier = Modifier,
) {
    val onBack: () -> Unit = remember(host) { { host.navigateUp() } }
    val selectedDetail = host.details.lastOrNull()?.takeIf { canRenderRoute(it, gate()) }
    CompositionLocalProvider(
        LocalSelectedDetailKey provides selectedDetail,
        LocalOnClearDetail provides { host.details.clear() },
        LocalDetailContent provides rememberDetailContent(registry, host, gate),
    ) {
        NavDisplay(
            // entry 级作用域：ViewModel 随 NavEntry 出栈而清除（覆盖默认值时必须补回
            // rememberSaveableStateHolderNavEntryDecorator，否则 rememberSaveable 会退回 Activity 级）
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            backStack = host.backStack,
            // 复用 navigateUp：系统返回键与顶部返回按钮走同一套清理（含登录回跳清理与根栈兜底）
            onBack = onBack,
            modifier = modifier,
            transitionSpec = {
                slideInHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { it } togetherWith
                        slideOutHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { -it }
            },
            popTransitionSpec = {
                slideInHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { -it } togetherWith
                        slideOutHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { it }
            },
            // 预测性返回（系统返回手势）与按钮返回保持同一转场，避免库默认的 fade+scale 与滑动不一致
            predictivePopTransitionSpec = { _ ->
                slideInHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { -it } togetherWith
                        slideOutHorizontally(tween(NAV_TRANSITION_DURATION_MS)) { it }
            },
            entryProvider = entryProvider {
                registry.forEach { clazz, renderer ->
                    addEntryProvider(clazz, clazzContentKey = ::stableEntryContentKey) { key ->
                        RenderFullScreenEntry(key, host, gate, onBack, renderer)
                    }
                }
            }
        )
    }
}

@Composable
private fun RenderFullScreenEntry(
    key: NavKey,
    host: AppNavHost,
    gate: () -> AuthStatus,
    onBack: () -> Unit,
    renderer: @Composable (NavKey) -> Unit,
) {
    if (!canRenderRoute(key, gate())) return
    if (key is RequiresAuth && key !in host.backStack) return
    val authEntry = if (key is AuthFlowNavKey && key == host.backStack.lastOrNull()) host.viewModel.authEntry else null
    CompositionLocalProvider(
        LocalOnNavigateUp provides onBack,
        LocalIsCurrentRoute provides { host.backStack.lastOrNull() == key },
        LocalAuthEntryToken provides authEntry,
    ) {
        renderer(key)
    }
}
