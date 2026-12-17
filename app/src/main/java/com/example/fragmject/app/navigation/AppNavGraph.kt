package com.example.fragmject.app.navigation

import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.example.fragmject.app.R
import com.example.fragmject.core.designsystem.LocalWindowSizeClass
import com.example.fragmject.core.designsystem.NAV_TRANSITION_DURATION_MS
import com.example.fragmject.core.domain.AuthStatus
import com.example.fragmject.core.navigation.contract.AuthFlowNavKey
import com.example.fragmject.core.navigation.contract.DetailPaneNavKey
import com.example.fragmject.core.navigation.contract.FlowScopedNavKey
import com.example.fragmject.core.navigation.contract.LocalNavigators
import com.example.fragmject.core.navigation.contract.RequiresAuth
import com.example.fragmject.core.navigation.runtime.LocalDetailContent
import com.example.fragmject.core.navigation.runtime.LocalOnClearDetail
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.navigation.runtime.LocalSelectedDetailKey
import com.example.fragmject.core.navigation.runtime.NavContentContributor
import com.example.fragmject.core.navigation.runtime.NavContentRegistry
import com.example.fragmject.core.navigation.runtime.ProvideDetailPaneViewModelStore
import com.example.fragmject.feature.auth.LoginNavKey
import com.example.fragmject.feature.home.MainNavKey
import kotlinx.coroutines.flow.distinctUntilChanged

/** 导航动作集合；各动作均为 `remember` 稳定引用，可直接用于 `DisposableEffect` 绑定。 */
@Stable
private class AppNavActions(
    val placeKey: (NavKey) -> Unit,
    val navigate: (NavKey) -> Unit,
    val navigateUp: () -> Unit,
    val popBackStack: (NavKey) -> Unit,
)

/**
 * 导航图。
 *
 * 迁移到 Navigation 3：back stack 由 [rememberNavBackStack] 创建，导航动作通过直接操作
 * [NavBackStack]（MutableList）完成，不再依赖 NavController；路由通过 [entryProvider] DSL
 * 映射到 Composable，参数直接通过类型化 key 获取，无需 toRoute()。
 *
 * 副作用按职责拆成独立小函数：选图结果清理、登录态暂存放行、深链守卫、导航能力绑定。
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
    val authStatus by navViewModel.authStatus.collectAsStateWithLifecycle()
    val backStack = rememberInitialBackStack(initialBackStack)

    // ---- Expanded 列表-详情同屏状态 ----
    val windowSizeClass = LocalWindowSizeClass.current
    val isExpanded = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded
    // 详情面板选中态：复用 Navigation 3 的 NavKey 反射序列化（与 rememberNavBackStack 同源），
    // 使进程重建后与 backStack 一起恢复，避免「栈恢复了但面板空白」的不一致。
    val selectedDetailKeys = rememberSerializable(
        serializer = NavBackStackSerializer(NavKeySerializer()),
    ) { NavBackStack() }

    // ---- 服务端会话失效：清本地会话 → 回首页 + 登录页 ----
    // 业务失败仍是 HTTP 200，OkHttp 拦截器识别 -1001 后经 SessionExpiryNotifier 通知到这里。
    // 用 StateFlow 而不是一次性事件：Activity 在后台时发生的失效，回前台仍会消费。
    val sessionExpired by navViewModel.sessionExpired.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(sessionExpired) {
        if (!sessionExpired) return@LaunchedEffect
        val alreadyOnLogin = backStack.lastOrNull() == LoginNavKey
        navViewModel.clearPendingRedirect()
        navViewModel.deferredNavigationState.value = null
        selectedDetailKeys.clear()
        // 受保护页面已无法工作，回栈里保留它们只会让返回键再次触发 -1001。
        // 收敛到首页 + 登录页，登录成功后仍可从首页重新进入。
        while (backStack.size > 1) backStack.removeLastOrNull()
        if (backStack.firstOrNull() != MainNavKey) {
            backStack.clear()
            backStack.add(MainNavKey)
        }
        if (!alreadyOnLogin) {
            Toast.makeText(context, R.string.session_expired_relogin, Toast.LENGTH_SHORT).show()
        }
        backStack.add(LoginNavKey)
        navViewModel.consumeSessionExpired()
    }

    // ---- 未登录请求收到 -1001：直接引导登录页，不提示「登录已过期」 ----
    val loginRequired by navViewModel.loginRequired.collectAsStateWithLifecycle()
    LaunchedEffect(loginRequired) {
        if (!loginRequired) return@LaunchedEffect
        if (backStack.lastOrNull() != LoginNavKey) {
            backStack.add(LoginNavKey)
        }
        navViewModel.consumeLoginRequired()
    }

    // ---- 导航动作（直接操作 backStack） ----
    val actions = rememberNavActions(
        backStack = backStack,
        navViewModel = navViewModel,
        selectedDetailKeys = selectedDetailKeys,
        authStatus = authStatus,
        isExpanded = isExpanded,
        onExit = onExit,
    )

    // 路由变化 → 通知组合根（只观察 key 列表，不订阅页面内容）
    ObserveRouteChanges(backStack, selectedDetailKeys, onRouteChanged)

    // ---- 副作用：选图结果清理 / 登录态放行 / 深链守卫 ----
    val hasPictureFlow = backStack.any { it is FlowScopedNavKey }
    ClearPictureSelectionOnEnter(
        hasPictureFlow = hasPictureFlow,
        clearSelection = LocalNavigators.current.picture::clearSelection,
    )
    ConsumeDeferredNavigation(
        authStatus = authStatus,
        deferredNavigation = navViewModel.deferredNavigationState,
        navigate = actions.navigate,
    )
    GuardInitialDeepLinks(
        initialBackStack = initialBackStack,
        navigate = actions.navigate,
        placeKey = actions.placeKey,
    )
    HandlePendingDeepLink(
        pendingDeepLink = pendingDeepLink,
        backStack = backStack,
        navigate = actions.navigate,
        placeKey = actions.placeKey,
        onDeepLinkConsumed = onDeepLinkConsumed,
    )

    // ---- 绑定导航能力到语义 Navigator ----
    BindNavigationDispatcher(
        navigationDispatcher = navigationDispatcher,
        navViewModel = navViewModel,
        backStack = backStack,
        actions = actions,
    )

    // ---- 统一导航内容注册表 ----
    // 全屏 entry 与面板 detailContent 共用同一份「NavKey → 渲染器」映射，
    // 回调作为运行时参数注入：全屏走 navigateUp，面板走 clearDetail。
    val registry = remember(navContributors) {
        NavContentRegistry().apply {
            navContributors.forEach { it.contribute(this) }
        }
    }
    AppNavDisplay(
        backStack = backStack,
        registry = registry,
        detailContent = rememberDetailContent(registry, selectedDetailKeys),
        selectedDetailKeys = selectedDetailKeys,
        onBack = actions.navigateUp,
        modifier = modifier,
    )
}

/**
 * 初始栈的入栈目标：剔除「需登录」「详情面板」两类 key。
 *
 * 前者交深链守卫经 navigate 判定，后者需等首帧确定 isExpanded 后再经 placeKey 分流
 * （否则大屏会被当成全屏页渲染）。
 */
@Suppress("SpreadOperator") // rememberNavBackStack 只接受 vararg，无 List 重载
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

/**
 * 导航动作。
 *
 * 关键：NavDisplay 按 NavKey 缓存 entry 内容，MainNavKey 不变时 MainScreen 不会被重组，
 * 因此 navigate/placeKey 等 lambda 必须保持稳定引用，内部通过 rememberUpdatedState
 * 读取最新的登录态与宽屏状态，避免闭包捕获过期值。
 */
@Composable
private fun rememberNavActions(
    backStack: NavBackStack<NavKey>,
    navViewModel: AppNavViewModel,
    selectedDetailKeys: NavBackStack<NavKey>,
    authStatus: AuthStatus,
    isExpanded: Boolean,
    onExit: () -> Unit,
): AppNavActions {
    val currentAuthStatus by rememberUpdatedState(authStatus)
    val currentIsExpanded by rememberUpdatedState(isExpanded)
    // 把 key 落到最终位置（详情面板或全屏栈顶），不涉及登录守卫。
    // navigate 走守卫后调用；onAuthSuccess / 深链以「绕过守卫」的方式直接调用。
    val placeKey: (NavKey) -> Unit = remember {
        { key ->
            if (currentIsExpanded && isDetailPaneKey(key)) {
                selectedDetailKeys.clear()
                selectedDetailKeys.add(key)
            } else {
                backStack.add(key)
            }
        }
    }
    // 去重：与栈顶相同的 key 不再入栈，避免「返回一次仍停在同一页」
    val navigate: (NavKey) -> Unit = remember {
        { key ->
            if (key is RequiresAuth && currentAuthStatus == AuthStatus.UNKNOWN) {
                navViewModel.deferredNavigationState.value = key
            } else if (requiredLoginNavKey(key, currentAuthStatus)) {
                navViewModel.setPendingRedirect(key)
                backStack.add(LoginNavKey)
            } else if (backStack.lastOrNull() != key) {
                placeKey(key)
            }
        }
    }
    // onExit 来自 Activity，经 rememberUpdatedState 读取最新引用，避免 remember 捕获过期值
    val currentOnExit by rememberUpdatedState(onExit)
    val navigateUp: () -> Unit = remember {
        {
            if (backStack.size > 1) {
                val popped = backStack.removeLastOrNull()
                // 离开认证流程时放弃待回跳目标，避免下次登录成功后被迫跳转
                if (popped is AuthFlowNavKey) {
                    navViewModel.clearPendingRedirect()
                }
            } else {
                // 栈内仅剩首页：交由 Activity 退出，此前是空操作导致首页无法用返回键退出
                currentOnExit()
            }
        }
    }
    val popBackStack: (NavKey) -> Unit = remember {
        {
            val targetClass = it::class
            val index = backStack.indexOfLast { entry -> entry::class == targetClass }
            if (index >= 0) {
                repeat(backStack.size - index - 1) { backStack.removeLastOrNull() }
            }
        }
    }
    return remember(placeKey, navigate, navigateUp, popBackStack) {
        AppNavActions(
            placeKey = placeKey,
            navigate = navigate,
            navigateUp = navigateUp,
            popBackStack = popBackStack,
        )
    }
}

/** 把导航能力绑定到语义 Navigator；动作引用稳定，故只在 dispatcher 变化时重绑。 */
@Composable
private fun BindNavigationDispatcher(
    navigationDispatcher: NavigationDispatcher,
    navViewModel: AppNavViewModel,
    backStack: NavBackStack<NavKey>,
    actions: AppNavActions,
) {
    DisposableEffect(navigationDispatcher) {
        val releaseBinding = navigationDispatcher.bind(
            navigate = actions.navigate,
            navigateUp = actions.navigateUp,
            popBackStack = actions.popBackStack,
            onAuthSuccess = {
                val target = navViewModel.consumePendingRedirect()
                // 连续弹出栈顶的认证页（Login/Register），避免从登录页进注册页回跳后残留
                while (backStack.lastOrNull() is AuthFlowNavKey) {
                    backStack.removeLastOrNull()
                }
                if (target != null) {
                    // 登录成功时登录态尚未经 StateFlow→Compose 多跳异步更新，直接 placeKey
                    // 绕过 navigate 的守卫判断，避免被 requiredLoginNavKey 再次拦截形成死循环。
                    actions.placeKey(target)
                } else {
                    // 无回跳目标：清栈回首页
                    actions.popBackStack(MainNavKey)
                }
            },
        )
        onDispose { releaseBinding() }
    }
}

/** 详情面板内容：为面板 key 提供等价的 ViewModelStore 作用域，并接好「返回即清空面板」。 */
@Composable
private fun rememberDetailContent(
    registry: NavContentRegistry,
    selectedDetailKeys: NavBackStack<NavKey>,
): @Composable (NavKey) -> Unit = remember(registry) {
    { key ->
        // DetailPane 不在 NavDisplay 内，拿不到 entry 级 ViewModelStore；
        // 这里按 key 提供一个等价作用域，使两栏模式与单栏行为一致。
        ProvideDetailPaneViewModelStore(key = key) {
            CompositionLocalProvider(
                LocalOnNavigateUp provides { selectedDetailKeys.clear() },
            ) {
                registry.Render(key)
            }
        }
    }
}

/** NavDisplay 与详情面板 CompositionLocal 的装配。 */
@Composable
private fun AppNavDisplay(
    backStack: NavBackStack<NavKey>,
    registry: NavContentRegistry,
    detailContent: @Composable (NavKey) -> Unit,
    selectedDetailKeys: NavBackStack<NavKey>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(
        LocalSelectedDetailKey provides selectedDetailKeys.lastOrNull(),
        LocalOnClearDetail provides { selectedDetailKeys.clear() },
        LocalDetailContent provides detailContent,
    ) {
        NavDisplay(
            // entry 级作用域：ViewModel 随 NavEntry 出栈而清除（覆盖默认值时必须补回
            // rememberSaveableStateHolderNavEntryDecorator，否则 rememberSaveable 会退回 Activity 级）
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            backStack = backStack,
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
                        CompositionLocalProvider(
                            LocalOnNavigateUp provides onBack,
                        ) {
                            renderer(key)
                        }
                    }
                }
            }
        )
    }
}

/**
 * NavEntry 的 `contentKey`（SaveableStateHolder 的键，决定 entry 内的 `rememberSaveable`
 * 能否跨进程重建恢复）。
 *
 * 库默认值 `"$key:${key::class}"` 对 `data class` 是结构化字符串，跨进程稳定；
 * 但 **`object` NavKey 走的是 `Any.toString()` = `类名@identityHash`**，每次进程重建都变号，
 * 于是这类页面（如 `PictureSelectorNavKey`）里的 `rememberSaveable` 会整批静默丢失——
 * 图片流程的「是否新流程」标记失效，回到选择器时把刚恢复的选中态又清空，就是它导致的。
 *
 * 单例 key 直接用类名作 contentKey：本身即唯一，且跨进程稳定。其余 key 保持库的默认行为
 * （带参数的 key 必须按参数区分，不能退化成类名）。
 */
private fun stableEntryContentKey(key: NavKey): Any {
    val kClass = key::class
    val singletonName = kClass.qualifiedName?.takeIf { kClass.objectInstance != null }
    return singletonName ?: "$key:$kClass"
}

/**
 * 判定指定路由是否需要登录态。依赖 [RequiresAuth] 标记接口自动识别。
 */
private fun requiredLoginNavKey(key: NavKey, status: AuthStatus): Boolean {
    return key is RequiresAuth && status == AuthStatus.LOGGED_OUT
}

/**
 * 判定指定路由在 Expanded 模式下是否应由右侧 DetailPane 渲染（而非全屏 backStack 推入）。
 */
private fun isDetailPaneKey(key: NavKey): Boolean = key is DetailPaneNavKey
