package com.beatly.app.core.data.session

import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

class DataStoreSessionManager(
    userPreferences: UserPreferences,
    scope: CoroutineScope,
) : SessionManager {

    // Start locked on process start. Saved profile preferences do not grant access.
    private val unlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> = unlocked.asStateFlow()

    override val email: StateFlow<String?> =
        userPreferences.email.stateIn(scope, SharingStarted.Eagerly, null)

    override val displayName: StateFlow<String?> =
        userPreferences.displayName.stateIn(scope, SharingStarted.Eagerly, null)

    override val photoUrl: StateFlow<String?> =
        userPreferences.photoUrl.stateIn(scope, SharingStarted.Eagerly, null)

    override fun unlock() {
        unlocked.value = true
    }

    override fun lock() {
        unlocked.value = false
    }
}
