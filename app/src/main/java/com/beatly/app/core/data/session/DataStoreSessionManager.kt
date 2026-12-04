package com.beatly.app.core.data.session

import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn

class DataStoreSessionManager(
    private val userPreferences: UserPreferences,
    scope: CoroutineScope,
) : SessionManager {

    private val loggedIn = MutableStateFlow(false)
    private val ready = MutableStateFlow(false)

    // One collector sets both, in this order, so "ready" never shows a stale "logged out".
    init {
        scope.launch {
            userPreferences.isLoggedIn.collect { value ->
                loggedIn.value = value
                ready.value = true
            }
        }
    }

    override val isLoggedIn: StateFlow<Boolean> = loggedIn.asStateFlow()

    override val isReady: StateFlow<Boolean> = ready.asStateFlow()

    override val email: StateFlow<String?> =
        userPreferences.email.stateIn(scope, SharingStarted.Eagerly, null)

    override val displayName: StateFlow<String?> =
        userPreferences.displayName.stateIn(scope, SharingStarted.Eagerly, null)

    override val photoUrl: StateFlow<String?> =
        userPreferences.photoUrl.stateIn(scope, SharingStarted.Eagerly, null)

    override suspend fun logIn(email: String) {
        userPreferences.setSession(email)
    }

    override suspend fun logInWithGoogle(displayName: String, email: String, photoUrl: String?) {
        userPreferences.setGoogleSession(displayName, email, photoUrl)
    }

    override suspend fun logOut() {
        userPreferences.clearSession()
    }
}
