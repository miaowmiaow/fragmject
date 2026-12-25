package com.miaowmiaow.app.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.miaowmiaow.app.R
import com.miaowmiaow.app.session.SessionNavEvent
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.navigation.contract.AuthFlowNavKey
import com.miaowmiaow.core.navigation.contract.DetailPaneNavKey
import com.miaowmiaow.core.navigation.contract.RequiresAuth
import com.miaowmiaow.feature.auth.LoginNavKey
import com.miaowmiaow.feature.home.MainNavKey

/** The only entry point for competing session, link, completion and recovery effects. */
@Composable
internal fun ReconcileNavigation(
    host: AppNavHost,
    initialBackStack: List<NavKey>,
    pendingDeepLink: DeepLinkRequest?,
    onDeepLinkConsumed: () -> Unit,
) {
    val vm = host.viewModel
    val sessionEvent by vm.pendingSessionEvent.collectAsStateWithLifecycle()
    val invalidating by vm.invalidating.collectAsStateWithLifecycle()
    val sessionChange by vm.sessionChange.collectAsStateWithLifecycle()
    val authStatus by vm.authStatus.collectAsStateWithLifecycle()
    val observation = vm.observation?.collectAsStateWithLifecycle()?.value
    val context = LocalContext.current
    val currentOnConsumed by rememberUpdatedState(onDeepLinkConsumed)
    var initialHandled by rememberSaveable { mutableStateOf(false) }
    var consumedLink by remember { mutableStateOf<DeepLinkRequest?>(null) }
    LaunchedEffect(
        host, sessionEvent, invalidating, sessionChange, authStatus, observation, pendingDeepLink,
        vm.completion, vm.deferredNavigation, host.backStack.lastOrNull(), host.details.lastOrNull(), host.isExpanded,
    ) {
        val request = pendingDeepLink?.takeUnless { it === consumedLink }
        val hotLink = request?.let(::matchDeepLink)
        // During invalidation keep a valid hot link pending until Expired can arbitrate against it.
        if (vm.invalidating.value && vm.pendingSessionEvent.value != SessionNavEvent.Expired) return@LaunchedEffect
        val notices = host.reconcile(hotLink, initialBackStack.takeUnless { initialHandled })
        initialHandled = true
        if (request != null) {
            consumedLink = request
            currentOnConsumed()
        } else if (pendingDeepLink == null) {
            consumedLink = null
        }
        notices?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
}

/** These two lists keep their existing saveable owners; only intent arbitration lives here. */
internal class AppNavHost(
    val backStack: MutableList<NavKey>,
    val details: MutableList<NavKey>,
    val viewModel: AppNavViewModel,
    private val expanded: () -> Boolean,
    private val onExit: () -> Unit,
) {
    val isExpanded: Boolean get() = expanded()

    fun navigate(key: NavKey) {
        val status = viewModel.currentStatus()
        when (key) {
            is RequiresAuth if status == AuthStatus.UNKNOWN -> viewModel.deferredNavigation = key
            is RequiresAuth if status == AuthStatus.LOGGED_OUT -> {
                viewModel.openAuthEntry(redirect = key)
                if (backStack.lastOrNull() != LoginNavKey) backStack.add(LoginNavKey)
            }

            backStack.lastOrNull() -> Unit
            is AuthFlowNavKey -> {
                viewModel.openAuthEntry(keepRedirect = backStack.lastOrNull() is AuthFlowNavKey)
                backStack.add(key)
            }

            else -> place(key)
        }
    }

    fun navigateUp() {
        if (backStack.size <= 1) {
            onExit()
            return
        }
        if (backStack.removeLastOrNull() is AuthFlowNavKey) {
            viewModel.abandonAuthFlow()
            ensureAuthEntry()
        }
    }

    fun popBackStack(target: NavKey) {
        val index = backStack.indexOfLast { it::class == target::class }
        if (index < 0) return
        if (target == MainNavKey) details.clear()
        var poppedAuth = false
        repeat(backStack.size - index - 1) {
            if (backStack.removeLastOrNull() is AuthFlowNavKey) poppedAuth = true
        }
        if (poppedAuth) {
            viewModel.abandonAuthFlow()
            ensureAuthEntry()
        }
    }

    fun reconcile(hotLink: List<NavKey>?, coldLink: List<NavKey>?): Int? {
        val sessionEvent = viewModel.pendingSessionEvent.value
        if (sessionEvent == SessionNavEvent.Expired) {
            if (!viewModel.consumeSessionEvent(sessionEvent)) return null
            val alreadyOnLogin = backStack.lastOrNull() == LoginNavKey
            resetToMain()
            viewModel.handleCleanupGeneration()
            navigate(LoginNavKey)
            return R.string.session_expired_relogin.takeUnless { alreadyOnLogin }
        }
        val loginRequired = sessionEvent == SessionNavEvent.LoginRequired &&
            viewModel.consumeSessionEvent(sessionEvent)
        val blockedByCleanup = reconcileCleanup()
        if (hotLink != null) {
            resetToMain()
            hotLink.dropWhile { it == MainNavKey }.forEach(::navigate)
            return null
        }
        ensureAuthEntry()
        return when (reconcileCompletion()) {
            CompletionOutcome.Retry -> R.string.session_confirmation_retry
            CompletionOutcome.Handled -> null
            CompletionOutcome.None -> {
                reconcileRemainingIntents(coldLink, blockedByCleanup, loginRequired)
                null
            }
        }
    }

    private enum class CompletionOutcome { None, Handled, Retry }

    private fun reconcileCompletion(): CompletionOutcome {
        val pending = viewModel.completion ?: return CompletionOutcome.None
        return when {
            backStack.lastOrNull() !is AuthFlowNavKey -> {
                viewModel.abandonAuthFlow()
                CompletionOutcome.None
            }
            viewModel.authEntry?.owns(pending.attempt) != true -> {
                viewModel.discardCompletion(pending)
                CompletionOutcome.None
            }
            pending.timedOut -> {
                viewModel.discardCompletion(pending)
                CompletionOutcome.Retry
            }
            viewModel.confirmationReady(pending) -> {
                val target = viewModel.finishAuthFlow()
                viewModel.deferredNavigation = null
                // The new commit authorizes the new target, not protected entries behind this form.
                pruneLoggedOutRoutes()
                while (backStack.lastOrNull() is AuthFlowNavKey) backStack.removeLastOrNull()
                ensureMain()
                if (target != null) place(target) else popBackStack(MainNavKey)
                CompletionOutcome.Handled
            }
            else -> CompletionOutcome.Handled // An old LOGGED_OUT observation is not cancellation.
        }
    }

    private fun reconcileRemainingIntents(coldLink: List<NavKey>?, blockedByCleanup: Boolean, loginRequired: Boolean) {
        val status = viewModel.currentStatus()
        val deferred = viewModel.deferredNavigation
        val coldTargets = coldLink.orEmpty().filter { it is RequiresAuth || it is DetailPaneNavKey }
        val blockedVisible = (status == AuthStatus.LOGGED_OUT && pruneLoggedOutRoutes()) || blockedByCleanup
        when {
            deferred != null && status != AuthStatus.UNKNOWN -> {
                viewModel.deferredNavigation = null
                navigate(deferred)
            }
            deferred != null -> Unit
            coldTargets.isNotEmpty() -> coldTargets.forEach(::navigate)
            blockedVisible -> navigate(LoginNavKey) // Recovered keys are never reused as redirects.
            loginRequired && status != AuthStatus.LOGGED_IN && backStack.lastOrNull() !is AuthFlowNavKey -> {
                details.clear()
                navigate(LoginNavKey)
            }
        }
    }

    private fun reconcileCleanup(): Boolean {
        val vm = viewModel
        if (vm.invalidating.value || vm.handledCleanupGeneration == vm.sessionChange.value.cleanupGeneration) {
            return false
        }
        // Even if the status flow conflated clear -> sign-in, old protected routes must not be reused.
        val blockedVisible = pruneLoggedOutRoutes()
        if (backStack.lastOrNull() !is AuthFlowNavKey) vm.clearNavigationIntents()
        vm.handleCleanupGeneration()
        return blockedVisible
    }

    internal fun pruneLoggedOutRoutes(): Boolean {
        val top = backStack.lastOrNull()
        val blockedVisible = top is RequiresAuth ||
            (top == MainNavKey && isExpanded && details.lastOrNull() is RequiresAuth)
        backStack.removeAll { it is RequiresAuth }
        details.removeAll { it is RequiresAuth }
        ensureMain()
        return blockedVisible
    }

    private fun ensureAuthEntry() {
        if (backStack.lastOrNull() is AuthFlowNavKey && viewModel.authEntry == null) viewModel.openAuthEntry()
    }

    private fun resetToMain() {
        viewModel.clearNavigationIntents()
        details.clear()
        backStack.clear()
        backStack.add(MainNavKey)
    }

    private fun ensureMain() {
        if (backStack.isEmpty()) backStack.add(MainNavKey)
    }

    private fun place(key: NavKey) {
        if (isExpanded && key is DetailPaneNavKey) {
            details.clear()
            details.add(key)
        } else if (backStack.lastOrNull() != key) {
            backStack.add(key)
        }
    }
}

internal fun canRenderRoute(key: NavKey, status: AuthStatus): Boolean =
    key !is RequiresAuth || status == AuthStatus.LOGGED_IN
