package com.beatly.app.core.data.session

import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class DataStoreSessionManager(
    private val userPreferences: UserPreferences,
    scope: CoroutineScope,
) : SessionManager {

    override val isLoggedIn: StateFlow<Boolean> =
        userPreferences.isLoggedIn.stateIn(scope, SharingStarted.Eagerly, false)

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
