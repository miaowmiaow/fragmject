package com.miaowmiaow.core.navigation.runtime

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

/**
 * 为大屏两栏（Expanded）的 DetailPane 提供按 key 隔离的 [ViewModelStoreOwner]。
 *
 * 背景：DetailPane 的内容渲染在 `NavDisplay` 之外，拿不到 Navigation 3 的 entry 级
 * ViewModelStore（`rememberViewModelStoreNavEntryDecorator` 只作用于返回栈上的 `NavEntry`）。
 * 若不做处理，详情面板的 ViewModel 会退化成 Activity 作用域，带来两个问题：
 * - 与单栏模式（entry 级）行为不一致；
 * - 切换不同详情 key 时复用同一个 ViewModel，可能读到上一篇文章的残留状态。
 *
 * 本实现让 DetailPane 与单栏保持同一语义：ViewModel 随 [key] 变化重建，
 * 旧 key 的 [ViewModelStore] 被 clear 释放，等价于 entry 出栈。
 *
 * 同时实现 [HasDefaultViewModelProviderFactory] 并复用父 owner 的默认工厂与
 * CreationExtras（SavedStateRegistryOwner / Application），保证 Hilt 注入链路
 * （`hiltViewModel()`）在 DetailPane 内同样可用。
 */
@Composable
fun ProvideDetailPaneViewModelStore(
    key: Any?,
    content: @Composable () -> Unit,
) {
    // 父 owner 通常是 Activity：复用其默认工厂（Hilt 的 ViewModelFactory 由此而来）
    val parentOwner = LocalViewModelStoreOwner.current
    val owner = remember(key, parentOwner) {
        if (key == null) null else DetailPaneViewModelStoreOwner(parentOwner)
    }
    // key 或父 owner 变化、或离开组合时清理旧 store，避免 ViewModel 泄漏
    DisposableEffect(owner) {
        onDispose { owner?.viewModelStore?.clear() }
    }
    if (owner == null) {
        content()
        return
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        content()
    }
}

/** DetailPane 专用的 [ViewModelStoreOwner]：持有随 key 生命周期的独立 [ViewModelStore]。 */
internal class DetailPaneViewModelStoreOwner(
    // 父 owner 可能为 null（LocalViewModelStoreOwner 是 nullable 的 CompositionLocal）
    parent: ViewModelStoreOwner?,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {

    override val viewModelStore: ViewModelStore = ViewModelStore()

    private val parentExtras: CreationExtras =
        (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
            ?: CreationExtras.Empty

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelProviderFactory
            ?: ViewModelProvider.NewInstanceFactory()

    /**
     * Hilt 的工厂对每个 `@HiltViewModel` 都会调用 `createSavedStateHandle(extras)`，
     * 缺 `SAVED_STATE_REGISTRY_OWNER_KEY` / `VIEW_MODEL_STORE_OWNER_KEY` 必然抛异常。
     *
     * 以父 owner 的 extras 为基础，只转发安全键：
     * - 转发 `SAVED_STATE_REGISTRY_OWNER_KEY`、`APPLICATION_KEY`；
     * - `VIEW_MODEL_STORE_OWNER_KEY` 覆盖为自身（SavedStateHandle 借用父的 SavedStateRegistry，
     *   进程重建后不保证恢复，见项目评审 NAV-7）；
     * - 剔除 `DEFAULT_ARGS_KEY`：Activity 的 intent extras 不应成为详情 VM 的初值。
     */
    override val defaultViewModelCreationExtras: CreationExtras = MutableCreationExtras().apply {
        parentExtras[SAVED_STATE_REGISTRY_OWNER_KEY]?.let { set(SAVED_STATE_REGISTRY_OWNER_KEY, it) }
        parentExtras[APPLICATION_KEY]?.let { set(APPLICATION_KEY, it) }
        set(VIEW_MODEL_STORE_OWNER_KEY, this@DetailPaneViewModelStoreOwner)
    }
}
