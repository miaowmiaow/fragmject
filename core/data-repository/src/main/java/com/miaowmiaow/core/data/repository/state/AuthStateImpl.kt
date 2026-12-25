package com.miaowmiaow.core.data.repository.state

import com.miaowmiaow.core.android.platform.app.AppCoroutineScope
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.state.AuthObservation
import com.miaowmiaow.core.domain.state.AuthSessionChange
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.AuthStatus
import com.miaowmiaow.core.domain.usecase.AuthSessionCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** 登录态由用户存储确认；一次新提交不能沿用上一次查询得到的 LOGGED_IN。 */
@Singleton
class AuthStateImpl internal constructor(
    userRepository: UserRepository,
    appScope: AppCoroutineScope,
    sessionChange: StateFlow<AuthSessionChange>,
) : AuthState {
    @Inject
    constructor(
        userRepository: UserRepository,
        appScope: AppCoroutineScope,
        session: AuthSessionCoordinator,
    ) : this(userRepository, appScope, session.sessionChange)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val observation: StateFlow<AuthObservation> = sessionChange
        .flatMapLatest { change ->
            when (change) {
                is AuthSessionChange.Cleaning -> flowOf(AuthObservation(change, AuthStatus.UNKNOWN))
                is AuthSessionChange.Cleared -> flowOf(AuthObservation(change, AuthStatus.LOGGED_OUT))
                else -> userRepository.observeCurrentUser()
                    .map { user ->
                        val matches = user != null && user.id > 0 &&
                            (change !is AuthSessionChange.Committed || user.id == change.userId)
                        AuthObservation(change, if (matches) AuthStatus.LOGGED_IN else AuthStatus.LOGGED_OUT)
                    }
                    .catch { emit(AuthObservation(change, AuthStatus.LOGGED_OUT)) }
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, AuthObservation(sessionChange.value, AuthStatus.UNKNOWN))

    override val status: StateFlow<AuthStatus> = observation
        .map { it.status }
        .stateIn(appScope, SharingStarted.Eagerly, AuthStatus.UNKNOWN)
}
