package com.miaowmiaow.app.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.miaowmiaow.app.session.SessionExpiryCoordinator
import com.miaowmiaow.app.session.SessionNavEvent
import com.miaowmiaow.core.domain.state.AuthObservation
import com.miaowmiaow.core.domain.state.AuthSessionChange
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import com.miaowmiaow.core.navigation.contract.AuthAttemptToken
import com.miaowmiaow.core.navigation.contract.AuthEntryToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/** 认证 entry、请求与回跳意图属于宿主 VM：配置变更保留，进程死亡放弃。 */
@HiltViewModel
class AppNavViewModel @Inject constructor(
    private val authState: AuthState,
    private val sessionExpiryCoordinator: SessionExpiryCoordinator,
    authSessionCoordinator: AuthSessionCoordinator,
) : ViewModel() {
    internal val authStatus = authState.status
    internal val observation = authState.observation
    internal val sessionChange = authSessionCoordinator.sessionChange
    internal val pendingSessionEvent = sessionExpiryCoordinator.pending
    internal val invalidating = sessionExpiryCoordinator.invalidating

    internal fun consumeSessionEvent(event: SessionNavEvent): Boolean = sessionExpiryCoordinator.consume(event)

    internal var deferredNavigation by mutableStateOf<NavKey?>(null)
    internal var handledCleanupGeneration by mutableLongStateOf(sessionChange.value.cleanupGeneration)
        private set
    internal var authEntry by mutableStateOf<AuthEntryToken?>(null)
        private set
    private var pendingRedirect: NavKey? = null
    private var confirmationTimeout: Job? = null

    internal data class Completion(val attempt: AuthAttemptToken, val commitId: Long, val timedOut: Boolean = false)

    internal var completion by mutableStateOf<Completion?>(null)
        private set

    internal fun currentStatus(): AuthStatus = navigationAuthStatus(
        change = sessionChange.value,
        observation = observation?.value,
        observedStatus = authState.status.value,
        sessionBlocked = pendingSessionEvent.value == SessionNavEvent.Expired || invalidating.value ||
            handledCleanupGeneration != sessionChange.value.cleanupGeneration,
    )

    internal fun openAuthEntry(redirect: NavKey? = null, keepRedirect: Boolean = false) {
        clearCompletion()
        if (!keepRedirect) pendingRedirect = redirect
        authEntry = AuthEntryToken()
    }

    internal fun abandonAuthFlow() {
        clearCompletion()
        pendingRedirect = null
        authEntry = null
    }

    internal fun clearNavigationIntents() {
        abandonAuthFlow()
        deferredNavigation = null
    }

    internal fun expectCompletion(attempt: AuthAttemptToken, commitId: Long) {
        if (authEntry?.owns(attempt) != true || completion?.attempt === attempt) return
        clearCompletion()
        val pending = Completion(attempt, commitId)
        completion = pending
        confirmationTimeout = viewModelScope.launch {
            delay(AUTH_CONFIRMATION_TIMEOUT_MS.milliseconds)
            if (completion === pending) completion = pending.copy(timedOut = true)
        }
    }

    internal fun confirmationReady(pending: Completion): Boolean {
        val change = sessionChange.value as? AuthSessionChange.Committed ?: return false
        val observed = observation?.value
        return change.id == pending.commitId && observed?.change == change && currentStatus() == AuthStatus.LOGGED_IN
    }

    internal fun handleCleanupGeneration() {
        handledCleanupGeneration = sessionChange.value.cleanupGeneration
    }

    internal fun finishAuthFlow(): NavKey? = pendingRedirect.also { abandonAuthFlow() }

    internal fun discardCompletion(pending: Completion) {
        // Consume this attempt even after a timeout; the next explicit submit receives a new token.
        if (authEntry?.owns(pending.attempt) == true) authEntry?.beginAttempt()
        clearCompletion()
    }

    private fun clearCompletion() {
        confirmationTimeout?.cancel()
        confirmationTimeout = null
        completion = null
    }
}

internal const val AUTH_CONFIRMATION_TIMEOUT_MS = 5_000L

internal fun navigationAuthStatus(
    change: AuthSessionChange,
    observation: AuthObservation?,
    observedStatus: AuthStatus,
    sessionBlocked: Boolean,
): AuthStatus = when {
    sessionBlocked || change is AuthSessionChange.Cleaning -> AuthStatus.UNKNOWN
    change is AuthSessionChange.Cleared -> AuthStatus.LOGGED_OUT
    observation != null && observation.change == change -> observation.status
    change == AuthSessionChange.Restored && observation == null -> observedStatus
    else -> AuthStatus.UNKNOWN
}
